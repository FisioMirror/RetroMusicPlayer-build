/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 */
package code.name.monkey.retromusic.fragments.stats

import android.app.Application
import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.db.VaultItemEntity
import code.name.monkey.retromusic.service.vault.VaultCipher
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultBackupRepositoryTest {

    private lateinit var context: Context
    private lateinit var dao: FakeVaultItemDao
    private lateinit var repository: VaultBackupRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        VaultStore.ensureDir(context)
        VaultStore.vaultDir(context).listFiles().orEmpty().forEach { it.delete() }
        dao = FakeVaultItemDao()
        repository = VaultBackupRepository(context, dao, FakeVaultCipher())
    }

    @Test
    fun exportRestore_roundTripYOmiteDuplicados() = runBlocking {
        val payload = "audio del baúl".toByteArray()
        addItem(payload)
        val backupUri = Uri.parse("content://test/backup/round-trip")
        val backupBytes = export(backupUri)

        dao.clearAll()
        shadowOf(context.contentResolver).registerInputStreamSupplier(backupUri) {
            ByteArrayInputStream(backupBytes)
        }

        assertEquals(1, repository.restore(backupUri, PASSWORD))
        val restored = dao.listAll().single()
        assertEquals(VaultStore.sha256Of(payload.inputStream()), restored.sha256)
        assertEquals(null, restored.uri)
        assertArrayEquals(payload, File(restored.blobPath).readBytes())

        assertEquals(0, repository.restore(backupUri, PASSWORD))
        assertEquals(1, dao.listAll().size)
        assertEquals(2, vaultFiles().size)
        assertNoDecryptedBackups()
    }

    @Test
    fun restore_contraseñaIncorrectaNoImportaNiDejaBlobs() = runBlocking {
        addItem("audio-original".toByteArray())
        val backupUri = Uri.parse("content://test/backup/wrong-password")
        val backupBytes = export(backupUri)
        val before = vaultFiles().map { it.absolutePath }.toSet()
        dao.clearAll()
        shadowOf(context.contentResolver).registerInputStreamSupplier(backupUri) {
            ByteArrayInputStream(backupBytes)
        }

        assertThrows(IOException::class.java) {
            runBlocking { repository.restore(backupUri, "wrong-password".toCharArray()) }
        }

        assertTrue(dao.listAll().isEmpty())
        assertEquals(before, vaultFiles().map { it.absolutePath }.toSet())
        assertNoDecryptedBackups()
    }

    private fun assertNoDecryptedBackups() {
        assertTrue(
            context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("vault-backup-") }
        )
    }

    private suspend fun export(uri: Uri): ByteArray {
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(uri, output)
        assertEquals(1, repository.export(uri, PASSWORD))
        return output.toByteArray()
    }

    private fun addItem(payload: ByteArray): VaultItemEntity {
        val file = File(VaultStore.vaultDir(context), "original.vault")
        file.writeBytes(payload)
        val entity = VaultItemEntity(
            sha256 = VaultStore.sha256Of(payload.inputStream()),
            blobPath = file.absolutePath,
            uri = "content://test/original",
            sizeBytes = payload.size.toLong(),
            durationMs = 1_000L,
            addedAt = 1L,
            originalDeleted = false,
            customTitle = "Canción",
            mimeType = "audio/mpeg"
        )
        val id = runBlocking { dao.insert(entity) }
        return entity.copy(id = id)
    }

    private fun vaultFiles(): List<File> =
        VaultStore.vaultDir(context).listFiles().orEmpty().filter { it.isFile }

    private companion object {
        val PASSWORD = "correct-password".toCharArray()
    }

    private class FakeVaultCipher : VaultCipher {
        override fun migrateLegacyFiles(context: Context) = Unit

        override fun encrypt(
            input: InputStream,
            destination: File,
            context: Context
        ): VaultCryptoStore.DigestResult {
            val bytes = input.readBytes()
            destination.writeBytes(bytes)
            return VaultCryptoStore.DigestResult(bytes.size.toLong(), sha256(bytes))
        }

        override fun copyDecrypted(
            context: Context,
            encryptedFile: File,
            output: OutputStream,
            digest: MessageDigest?
        ): VaultCryptoStore.DigestResult {
            val bytes = encryptedFile.readBytes()
            output.write(bytes)
            digest?.update(bytes)
            return VaultCryptoStore.DigestResult(bytes.size.toLong(), sha256(bytes))
        }

        override fun createPlaybackCopy(context: Context, encryptedFile: File): File {
            val copy = File.createTempFile("vault-backup-test-", ".tmp", context.cacheDir)
            copy.writeBytes(encryptedFile.readBytes())
            return copy
        }

        private fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256")
                .digest(bytes)
                .joinToString("") { "%02x".format(it) }
    }

    private class FakeVaultItemDao : VaultItemDao {
        private val rows = LinkedHashMap<Long, VaultItemEntity>()
        private var nextId = 1L

        override suspend fun insert(item: VaultItemEntity): Long {
            if (rows.values.any { it.sha256 == item.sha256 }) return -1L
            val id = nextId++
            rows[id] = item.copy(id = id)
            return id
        }

        override suspend fun insertAll(items: List<VaultItemEntity>): List<Long> =
            items.map { insert(it) }

        override suspend fun listAll(): List<VaultItemEntity> =
            rows.values.sortedByDescending { it.addedAt }

        override suspend fun findBySha256(sha256: String): VaultItemEntity? =
            rows.values.firstOrNull { it.sha256 == sha256 }

        override suspend fun findById(id: Long): VaultItemEntity? = rows[id]

        override suspend fun listByIds(ids: List<Long>): List<VaultItemEntity> =
            ids.mapNotNull { rows[it] }

        override suspend fun deleteById(id: Long) {
            rows.remove(id)
        }

        override suspend fun setOriginalDeleted(id: Long, deleted: Boolean) {
            rows[id]?.let { rows[id] = it.copy(originalDeleted = deleted) }
        }

        override suspend fun updateCustomMetadata(
            id: Long,
            title: String?,
            artist: String?,
            album: String?
        ) {
            rows[id]?.let {
                rows[id] = it.copy(customTitle = title, customArtist = artist, customAlbum = album)
            }
        }

        override suspend fun clearAll() {
            rows.clear()
        }
    }
}
