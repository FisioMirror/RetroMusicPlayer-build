/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** I3 — VaultRepository contra DAO y cifrador falsos (copia, dedup, verificación y restore). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultRepositoryTest {

    private lateinit var context: Context
    private lateinit var dao: FakeVaultItemDao
    private lateinit var cipher: FakeVaultCipher
    private lateinit var repository: VaultRepository

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        dao = FakeVaultItemDao()
        cipher = FakeVaultCipher()
        repository = VaultRepository(context, dao, cipher)
    }

    @Test
    fun listAll_migraLegacyYDelegaAlDao() = runBlocking {
        dao.insert(entity(sha = "s1", addedAt = 100))
        val result = repository.listAll()
        assertEquals(listOf("s1"), result.map { it.sha256 })
        assertEquals(1, cipher.migrateCalls)
    }

    @Test
    fun listByIds_vacioNoLlamaAlDao() = runBlocking {
        dao.insert(entity(sha = "s1"))
        assertTrue(repository.listByIds(emptyList()).isEmpty())
        assertEquals(0, dao.listByIdsCalls)
        assertEquals(listOf("s1"), repository.listByIds(listOf(1L)).map { it.sha256 })
        assertEquals(1, dao.listByIdsCalls)
    }

    @Test
    fun findBySha256_yFindById_deleganAlDao() = runBlocking {
        dao.insert(entity(sha = "s1"))
        assertEquals("s1", repository.findBySha256("s1")?.sha256)
        assertNull(repository.findBySha256("otro"))
        assertNotNull(repository.findById(1L))
        assertNull(repository.findById(99L))
    }

    @Test
    fun updateMetadata_recortaValoresYVaciosQuedanNull() = runBlocking {
        dao.insert(entity(sha = "s1", title = "Viejo"))
        val updated = repository.updateMetadata(1L, "  Nuevo título  ", "   ", " Álbum ")
        assertEquals("Nuevo título", updated?.customTitle)
        assertNull(updated?.customArtist)
        assertEquals("Álbum", updated?.customAlbum)
        val cleared = repository.updateMetadata(1L, null, null, null)
        assertNull(cleared?.customTitle)
        assertNull(repository.updateMetadata(999L, "x", "y", "z"))
    }

    @Test
    fun deleteItem_borraBlobYFila() = runBlocking {
        VaultStore.ensureDir(context)
        val blob = File(VaultStore.vaultDir(context), "blob-1.vault")
        blob.writeBytes(byteArrayOf(1, 2, 3))
        dao.insert(entity(sha = "s1", blobPath = blob.absolutePath))

        val deleted = repository.deleteItem(1L)

        assertNotNull(deleted)
        assertFalse("El blob debe borrarse", blob.exists())
        assertNull(dao.findById(1L))
        assertNull(repository.deleteItem(1L))
    }

    @Test
    fun deleteItem_blobFueraDelBaul_fallaSinBorrarFila() = runBlocking {
        val outside = File(context.filesDir, "fuera.txt")
        outside.writeText("no tocar")
        dao.insert(entity(sha = "s1", blobPath = outside.absolutePath))

        assertThrows(IOException::class.java) {
            runBlocking { repository.deleteItem(1L) }
        }

        assertTrue("El archivo externo no debe borrarse", outside.exists())
        assertNotNull("La fila debe conservarse si el blob no se pudo borrar", dao.findById(1L))
    }

    @Test
    fun addToVault_cifraVerificaYGuardaEntidad() = runBlocking {
        val uri = Uri.parse("content://test/audio/uno")
        val bytes = "audio de prueba".toByteArray()
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))

        val item = repository.addToVault(uri, deleteOriginal = false)

        assertNotNull(item)
        assertEquals(VaultStore.sha256Of(bytes.inputStream()), item?.sha256)
        assertEquals(bytes.size.toLong(), item?.sizeBytes)
        assertEquals(uri.toString(), item?.uri)
        assertEquals("audio", item?.customTitle)
        assertEquals("audio/*", item?.mimeType)
        assertFalse(item?.originalDeleted == true)
        assertTrue(File(item!!.blobPath).isFile)
        assertTrue(File(item.blobPath).canonicalPath.startsWith(VaultStore.vaultDir(context).canonicalPath))
        assertEquals(1, dao.listAll().size)
        assertEquals(1, cipher.migrateCalls)
        assertEquals(1, cipher.encryptCalls)
        assertTrue(shadowOf(context.contentResolver).deletedUris.isEmpty())
    }

    @Test
    fun addToVault_duplicado_noDuplicaFilaNiBlob() = runBlocking {
        val bytes = "mismo contenido".toByteArray()
        val firstUri = Uri.parse("content://test/audio/uno")
        val secondUri = Uri.parse("content://test/audio/dos")
        shadowOf(context.contentResolver).registerInputStreamSupplier(firstUri) { ByteArrayInputStream(bytes) }
        shadowOf(context.contentResolver).registerInputStreamSupplier(secondUri) { ByteArrayInputStream(bytes) }

        val first = repository.addToVault(firstUri, deleteOriginal = false)
        val second = repository.addToVault(secondUri, deleteOriginal = false)

        assertNotNull(first)
        assertNotNull(second)
        assertEquals(first?.id, second?.id)
        assertEquals(1, dao.listAll().size)
        val blobs = VaultStore.vaultDir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".vault") }
        assertEquals("El blob temporal del duplicado debe descartarse", 1, blobs?.size)
    }

    @Test
    fun addToVault_reutilizaMetadataYRechazaContenidoCambiado() = runBlocking {
        val bytes = "audio precalculado".toByteArray()
        val uri = Uri.parse("content://test/audio/precalculado")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(bytes))
        val metadata = VaultImportMetadata(
            sha256 = VaultStore.sha256Of(bytes.inputStream()),
            sizeBytes = bytes.size.toLong(),
            durationMs = 1_234L,
            mimeType = "audio/custom",
            displayName = "Canción.mp3"
        )

        val item = repository.addToVault(uri, deleteOriginal = false, metadata = metadata)!!

        assertEquals(1_234L, item.durationMs)
        assertEquals("audio/custom", item.mimeType)
        assertEquals("Canción", item.customTitle)
        assertEquals(1, cipher.decryptCalls)

        val changedUri = Uri.parse("content://test/audio/cambiado")
        shadowOf(context.contentResolver).registerInputStream(
            changedUri,
            ByteArrayInputStream("contenido distinto".toByteArray())
        )
        assertThrows(IOException::class.java) {
            runBlocking {
                repository.addToVault(
                    changedUri,
                    deleteOriginal = false,
                    metadata = metadata.copy(sha256 = "0".repeat(64))
                )
            }
        }
        assertEquals(1, dao.listAll().size)
    }

    @Test
    fun addToVault_duplicadoMoverNoDescifraDeNuevoElBlobExistente() = runBlocking {
        val bytes = "mismo audio para mover".toByteArray()
        val firstUri = Uri.parse("content://test/audio/duplicado-uno")
        val secondUri = Uri.parse("content://test/audio/duplicado-dos")
        shadowOf(context.contentResolver).registerInputStreamSupplier(firstUri) {
            ByteArrayInputStream(bytes)
        }
        shadowOf(context.contentResolver).registerInputStreamSupplier(secondUri) {
            ByteArrayInputStream(bytes)
        }
        repository.addToVault(firstUri, deleteOriginal = false)
        val callsBeforeDuplicate = cipher.decryptCalls

        val result = repository.addToVault(secondUri, deleteOriginal = true)

        assertTrue(result?.originalDeleted == true)
        assertEquals(callsBeforeDuplicate + 1, cipher.decryptCalls)
    }

    @Test
    fun addToVault_deleteOriginal_borraSoloTrasVerificarYMarcaBandera() = runBlocking {
        val uri = Uri.parse("content://test/audio/mover")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream("mover".toByteArray()))

        val item = repository.addToVault(uri, deleteOriginal = true)

        assertNotNull(item)
        assertTrue("El borrado del original debe reflejarse en la entidad", item?.originalDeleted == true)
        assertTrue("La fila debe quedar marcada", dao.findById(item!!.id)?.originalDeleted == true)
        assertEquals(uri, shadowOf(context.contentResolver).deletedUris.single())
    }

    @Test
    fun addToVault_verificacionFallida_lanzaYEliminaBlob() = runBlocking {
        val uri = Uri.parse("content://test/audio/corrupto")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream("corrupto".toByteArray()))
        cipher.corruptVerification = true

        assertThrows(IOException::class.java) {
            runBlocking { repository.addToVault(uri, deleteOriginal = false) }
        }

        assertTrue(dao.listAll().isEmpty())
        val blobs = VaultStore.vaultDir(context).listFiles()?.filter { it.isFile && it.name.endsWith(".vault") }
        assertTrue("El blob no verificado debe limpiarse", blobs.isNullOrEmpty())
    }

    @Test
    fun restoreToOriginal_escribeContenidoDescifradoYBorraCopiaTemporal() = runBlocking {
        val bytes = "audio restaurado".toByteArray()
        val sourceUri = Uri.parse("content://test/audio/origen")
        shadowOf(context.contentResolver).registerInputStream(sourceUri, ByteArrayInputStream(bytes))
        val item = repository.addToVault(sourceUri, deleteOriginal = false)!!
        val itemDao = dao.findById(item.id)!!

        val targetUri = Uri.parse("content://test/audio/destino")
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(targetUri, output)
        val withTarget = itemDao.copy(uri = targetUri.toString())

        val restored = repository.restoreToOriginal(withTarget)

        assertTrue(restored)
        assertArrayEquals(bytes, output.toByteArray())
        assertFalse("La copia descifrada temporal debe borrarse", cipher.lastPlaybackCopy?.exists() == true)
    }

    @Test
    fun restoreToOriginal_sinUriDevuelveFalse() = runBlocking {
        VaultStore.ensureDir(context)
        val blob = File(VaultStore.vaultDir(context), "blob.vault")
        blob.writeBytes(byteArrayOf(9, 8, 7))
        val item = entity(sha = "s1", blobPath = blob.absolutePath).copy(uri = null)

        assertFalse(repository.restoreToOriginal(item))
        assertNull("Sin URI no se debe crear copia temporal", cipher.lastPlaybackCopy)
    }

    @Test
    fun restoreToOriginal_documentoEliminadoCreaCopiaEnCarpetaElegida() = runBlocking {
        val bytes = "audio restaurado en carpeta".toByteArray()
        val sourceUri = Uri.parse("content://test/audio/origen-eliminado")
        shadowOf(context.contentResolver).registerInputStream(sourceUri, ByteArrayInputStream(bytes))
        val item = repository.addToVault(sourceUri, deleteOriginal = false)!!
        val deletedUri = Uri.parse("content://test/audio/documento-eliminado")
        val itemWithDeletedUri = dao.findById(item.id)!!.copy(
            uri = deletedUri.toString(),
            mimeType = "audio/mpeg"
        )
        val treeUri = Uri.parse("content://test/tree/restore")
        val restoredUri = Uri.parse("content://test/tree/restore/nuevo.mp3")
        val output = ByteArrayOutputStream()
        shadowOf(context.contentResolver).registerOutputStream(restoredUri, output)
        var createdName: String? = null
        val fallbackRepository = VaultRepository(
            context,
            dao,
            cipher,
            documentCreator = { _, tree, mime, name ->
                assertEquals(treeUri, tree)
                assertEquals("audio/mpeg", mime)
                createdName = name
                restoredUri
            }
        )

        val result = fallbackRepository.restoreToOriginal(itemWithDeletedUri, treeUri)

        assertTrue(result.restored)
        assertTrue(result.usedFallback)
        assertArrayEquals(bytes, output.toByteArray())
        assertTrue(createdName.orEmpty().endsWith(".mp3"))
        assertFalse("La copia descifrada temporal debe borrarse", cipher.lastPlaybackCopy?.exists() == true)
    }

    @Test
    fun markOriginalRestored_actualizaLaBanderaEnDao() = runBlocking {
        dao.insert(entity(sha = "s1", originalDeleted = true))
        repository.markOriginalRestored(1L)
        assertFalse(dao.findById(1L)?.originalDeleted == true)
    }

    private fun entity(
        sha: String,
        blobPath: String = "/tmp/$sha.vault",
        addedAt: Long = 1_000L,
        title: String? = null,
        originalDeleted: Boolean = false
    ) = VaultItemEntity(
        sha256 = sha,
        blobPath = blobPath,
        sizeBytes = 10L,
        durationMs = 2_000L,
        addedAt = addedAt,
        originalDeleted = originalDeleted,
        customTitle = title,
        mimeType = "audio/mpeg"
    )

    private class FakeVaultCipher : VaultCipher {
        var migrateCalls = 0
        var encryptCalls = 0
        var decryptCalls = 0
        var corruptVerification = false
        var lastPlaybackCopy: File? = null

        override fun migrateLegacyFiles(context: Context) {
            migrateCalls++
        }

        override fun encrypt(
            input: InputStream,
            destination: File,
            context: Context
        ): VaultCryptoStore.DigestResult {
            encryptCalls++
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
            decryptCalls++
            val bytes = encryptedFile.readBytes()
            output.write(bytes)
            digest?.update(bytes)
            return VaultCryptoStore.DigestResult(
                bytes.size.toLong(),
                if (corruptVerification) "corrupto" else sha256(bytes)
            )
        }

        override fun createPlaybackCopy(context: Context, encryptedFile: File): File {
            val copy = File.createTempFile("vault-playback-", ".tmp", context.cacheDir)
            copy.writeBytes(encryptedFile.readBytes())
            lastPlaybackCopy = copy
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
        var listByIdsCalls = 0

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

        override suspend fun listByIds(ids: List<Long>): List<VaultItemEntity> {
            listByIdsCalls++
            return ids.mapNotNull { rows[it] }
        }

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
