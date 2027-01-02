/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 */
package code.name.monkey.retromusic.fragments.stats

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.db.VaultItemDao
import code.name.monkey.retromusic.db.VaultItemEntity
import code.name.monkey.retromusic.service.vault.VaultCipher
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.security.NoSuchAlgorithmException
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.CipherOutputStream
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Portable vault backups: ZIP payload encrypted as a whole with a password-derived AES-GCM key.
 * The manifest intentionally excludes original SAF URIs and device-local blob paths.
 */
class VaultBackupRepository(
    context: Context,
    private val vaultItemDao: VaultItemDao,
    private val crypto: VaultCipher = VaultCryptoStore
) {

    private val appContext = context.applicationContext

    suspend fun export(uri: Uri, password: CharArray): Int = withContext(Dispatchers.IO) {
        requirePassword(password)
        crypto.migrateLegacyFiles(appContext)
        val items = vaultItemDao.listAll()
        if (items.size > MAX_ITEMS) throw IOException("The vault has too many tracks to back up")
        val manifest = createManifest(items)
        val salt = ByteArray(SALT_SIZE).also(SecureRandom()::nextBytes)
        val iv = ByteArray(IV_SIZE).also(SecureRandom()::nextBytes)
        val (kdfId, key) = deriveExportKey(password, salt)
        val header = createHeader(kdfId, salt, iv)
        val cipher = createCipher(Cipher.ENCRYPT_MODE, key, iv, header)
        val output = appContext.contentResolver.openOutputStream(uri, "wt")
            ?: throw IOException("Could not open the selected backup destination")

        output.use { rawOutput ->
            rawOutput.write(header)
            ZipOutputStream(BufferedOutputStream(CipherOutputStream(rawOutput, cipher))).use { zip ->
                zip.setLevel(Deflater.BEST_SPEED)
                writeZipEntry(zip, MANIFEST_ENTRY, manifest)
                items.forEachIndexed { index, item ->
                    val entryName = audioEntry(index)
                    zip.putNextEntry(ZipEntry(entryName).apply { time = 0L })
                    val digest = MessageDigest.getInstance("SHA-256")
                    val copied = crypto.copyDecrypted(
                        appContext,
                        java.io.File(item.blobPath),
                        zip,
                        digest
                    )
                    zip.closeEntry()
                    if (copied.bytes != item.sizeBytes || copied.sha256 != item.sha256) {
                        throw IOException("A vault track failed backup integrity verification")
                    }
                }
            }
        }
        items.size
    }

    /**
     * Imports and merges a backup. Existing content hashes are skipped; source URIs are not
     * restored because they are device-specific and may no longer be valid.
     *
     * @return the number of new tracks imported.
     */
    suspend fun restore(uri: Uri, password: CharArray): Int = withContext(Dispatchers.IO) {
        requirePassword(password)
        crypto.migrateLegacyFiles(appContext)
        VaultStore.ensureDir(appContext)
        val input = appContext.contentResolver.openInputStream(uri)
            ?: throw IOException("Could not open the selected backup")
        val staged = mutableListOf<StagedItem>()
        val createdFiles = mutableListOf<java.io.File>()
        var committed = false
        try {
            val decryptedZip = decryptBackup(input, password)
            try {
                ZipInputStream(
                    BufferedInputStream(java.io.FileInputStream(decryptedZip))
                ).use { zip ->
                    val manifestEntry = zip.getNextEntry()
                    if (manifestEntry == null || manifestEntry.name != MANIFEST_ENTRY ||
                        manifestEntry.isDirectory
                    ) {
                        throw IOException("The backup manifest is missing or invalid")
                    }
                    val manifest = readLimited(zip, MAX_MANIFEST_BYTES)
                    zip.closeEntry()
                    val backupItems = parseManifest(manifest)

                    backupItems.forEachIndexed { index, backupItem ->
                        val entry = zip.getNextEntry()
                            ?: throw IOException("The backup is missing an audio entry")
                        if (entry.isDirectory || entry.name != audioEntry(index)) {
                            throw IOException("The backup contains an unexpected audio entry")
                        }
                        val stagedFile = java.io.File(
                            VaultStore.vaultDir(appContext),
                            "${UUID.randomUUID()}.vault"
                        )
                        createdFiles += stagedFile
                        val encrypted = crypto.encrypt(zip, stagedFile, appContext)
                        zip.closeEntry()
                        if (encrypted.bytes != backupItem.sizeBytes ||
                            encrypted.sha256 != backupItem.sha256
                        ) {
                            throw IOException("A backup track failed integrity verification")
                        }
                        val verifiedDigest = MessageDigest.getInstance("SHA-256")
                        val verified = crypto.copyDecrypted(
                            appContext,
                            stagedFile,
                            DISCARD_OUTPUT,
                            verifiedDigest
                        )
                        if (verified.bytes != encrypted.bytes || verified.sha256 != encrypted.sha256) {
                            throw IOException("An imported track failed encrypted-file verification")
                        }
                        staged += StagedItem(backupItem.toEntity(stagedFile), stagedFile)
                    }

                    if (zip.getNextEntry() != null) {
                        throw IOException("The backup contains unexpected extra entries")
                    }
                }
            } finally {
                if (decryptedZip.exists() && !decryptedZip.delete()) {
                    throw IOException("Could not remove the temporary decrypted backup")
                }
            }

            val candidates = staged.filter { item ->
                vaultItemDao.findBySha256(item.entity.sha256) == null
            }
            staged.filterNot(candidates::contains).forEach { discard(it.file) }
            if (candidates.isEmpty()) {
                committed = true
                return@withContext 0
            }

            val insertedIds = vaultItemDao.insertAll(candidates.map { it.entity })
            if (insertedIds.size != candidates.size) {
                throw IOException("The vault database returned an incomplete import result")
            }
            committed = true
            var imported = 0
            candidates.forEachIndexed { index, item ->
                if (insertedIds[index] >= 0L) {
                    imported++
                } else {
                    discard(item.file)
                }
            }
            imported
        } finally {
            try {
                if (!committed) createdFiles.forEach(::discard)
            } finally {
                input.close()
            }
        }
    }

    private fun decryptBackup(input: java.io.InputStream, password: CharArray): java.io.File {
        val bufferedInput = BufferedInputStream(input)
        val header = ByteArray(HEADER_SIZE)
        DataInputStream(bufferedInput).readFully(header)
        val headerData = DataInputStream(ByteArrayInputStream(header))
        val foundMagic = ByteArray(BACKUP_MAGIC.size)
        headerData.readFully(foundMagic)
        if (!foundMagic.contentEquals(BACKUP_MAGIC)) {
            throw IOException("The selected file is not a RetroMusic vault backup")
        }
        val kdfId = headerData.readUnsignedByte()
        val iterations = headerData.readInt()
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) {
            throw IOException("The backup uses unsupported password protection settings")
        }
        val salt = ByteArray(SALT_SIZE)
        val iv = ByteArray(IV_SIZE)
        headerData.readFully(salt)
        headerData.readFully(iv)
        val key = deriveImportKey(password, salt, iterations, kdfId)
        val cipher = createCipher(Cipher.DECRYPT_MODE, key, iv, header)
        val decrypted = java.io.File.createTempFile(
            "vault-backup-",
            ".zip",
            appContext.cacheDir
        )
        try {
            java.io.FileOutputStream(decrypted).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val count = bufferedInput.read(buffer)
                    if (count < 0) break
                    if (count == 0) continue
                    cipher.update(buffer, 0, count)?.let { output.write(it) }
                }
                cipher.doFinal()?.let { output.write(it) }
            }
            return decrypted
        } catch (e: Exception) {
            decrypted.delete()
            if (e is IOException) throw e
            throw IOException("Could not authenticate the vault backup", e)
        }
    }

    private fun createManifest(items: List<VaultItemEntity>): ByteArray {
        val manifestItems = JSONArray()
        items.forEachIndexed { index, item ->
            if (item.sizeBytes < 0L || item.durationMs < -1L || item.addedAt < 0L) {
                throw IOException("Vault metadata is invalid for portable backup")
            }
            manifestItems.put(
                JSONObject()
                    .put("entry", audioEntry(index))
                    .put("sha256", item.sha256)
                    .put("sizeBytes", item.sizeBytes)
                    .put("durationMs", item.durationMs)
                    .put("addedAt", item.addedAt)
                    .put("customTitle", optionalMetadata(item.customTitle))
                    .put("customArtist", optionalMetadata(item.customArtist))
                    .put("customAlbum", optionalMetadata(item.customAlbum))
                    .put("mimeType", optionalMetadata(item.mimeType))
            )
        }
        val result = JSONObject()
            .put("version", FORMAT_VERSION)
            .put("items", manifestItems)
            .toString()
            .toByteArray(Charsets.UTF_8)
        if (result.size > MAX_MANIFEST_BYTES) {
            throw IOException("Vault metadata is too large for a portable backup")
        }
        return result
    }

    private fun parseManifest(bytes: ByteArray): List<BackupItem> {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        if (root.getInt("version") != FORMAT_VERSION) {
            throw IOException("The backup format version is not supported")
        }
        val jsonItems = root.getJSONArray("items")
        if (jsonItems.length() > MAX_ITEMS) throw IOException("The backup has too many tracks")
        return List(jsonItems.length()) { index ->
            val item = jsonItems.getJSONObject(index)
            val sha256 = item.getString("sha256")
            if (!SHA256_PATTERN.matches(sha256)) {
                throw IOException("The backup manifest contains an invalid audio checksum")
            }
            val sizeBytes = item.getLong("sizeBytes")
            val durationMs = item.getLong("durationMs")
            val addedAt = item.getLong("addedAt")
            if (sizeBytes < 0L || durationMs < -1L || addedAt < 0L) {
                throw IOException("The backup manifest contains invalid track metadata")
            }
            val expectedEntry = audioEntry(index)
            if (item.getString("entry") != expectedEntry) {
                throw IOException("The backup manifest contains an unexpected audio path")
            }
            BackupItem(
                entry = expectedEntry,
                sha256 = sha256,
                sizeBytes = sizeBytes,
                durationMs = durationMs,
                addedAt = addedAt,
                customTitle = item.optionalString("customTitle"),
                customArtist = item.optionalString("customArtist"),
                customAlbum = item.optionalString("customAlbum"),
                mimeType = item.optionalString("mimeType")
            )
        }
    }

    private fun JSONObject.optionalString(key: String): String? =
        if (isNull(key)) null else getString(key).takeIf { it.length <= MAX_METADATA_LENGTH }
            ?: throw IOException("The backup manifest contains oversized metadata")

    private fun optionalMetadata(value: String?): Any {
        if (value == null) return JSONObject.NULL
        if (value.length > MAX_METADATA_LENGTH) {
            throw IOException("Vault metadata is too large for portable backup")
        }
        return value
    }

    private fun writeZipEntry(zip: ZipOutputStream, name: String, data: ByteArray) {
        zip.putNextEntry(ZipEntry(name).apply { time = 0L })
        zip.write(data)
        zip.closeEntry()
    }

    private fun readLimited(input: ZipInputStream, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > maxBytes) throw IOException("The backup manifest is too large")
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }

    private fun deriveExportKey(password: CharArray, salt: ByteArray): Pair<Int, SecretKey> {
        return KDF_SHA1 to deriveKey(password, salt, ITERATIONS, KDF_SHA1)
    }

    private fun deriveImportKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        kdfId: Int
    ): SecretKey = try {
        deriveKey(password, salt, iterations, kdfId)
    } catch (e: NoSuchAlgorithmException) {
        throw IOException("This device cannot open the backup's password protection format", e)
    }

    private fun deriveKey(
        password: CharArray,
        salt: ByteArray,
        iterations: Int,
        kdfId: Int
    ): SecretKey {
        val algorithm = when (kdfId) {
            KDF_SHA256 -> "PBKDF2WithHmacSHA256"
            KDF_SHA1 -> "PBKDF2WithHmacSHA1"
            else -> throw IOException("The backup uses an unknown password protection format")
        }
        val spec = PBEKeySpec(password, salt, iterations, AES_KEY_SIZE_BITS)
        return try {
            val encoded = SecretKeyFactory.getInstance(algorithm).generateSecret(spec).encoded
            try {
                SecretKeySpec(encoded, "AES")
            } finally {
                encoded.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }

    private fun createHeader(kdfId: Int, salt: ByteArray, iv: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream(HEADER_SIZE)
        DataOutputStream(bytes).use { output ->
            output.write(BACKUP_MAGIC)
            output.writeByte(kdfId)
            output.writeInt(ITERATIONS)
            output.write(salt)
            output.write(iv)
        }
        return bytes.toByteArray()
    }

    private fun createCipher(
        mode: Int,
        key: SecretKey,
        iv: ByteArray,
        header: ByteArray
    ): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, key, GCMParameterSpec(GCM_TAG_SIZE_BITS, iv))
        updateAAD(header)
    }

    private fun requirePassword(password: CharArray) {
        if (password.size < MIN_PASSWORD_LENGTH) {
            throw IllegalArgumentException("The backup password must contain at least 8 characters")
        }
    }

    private fun discard(file: java.io.File) {
        if (file.exists() && !VaultStore.deleteVaultFile(appContext, file.absolutePath)) {
            throw IOException("Could not remove a staged backup file")
        }
    }

    private data class StagedItem(val entity: VaultItemEntity, val file: java.io.File)

    private data class BackupItem(
        val entry: String,
        val sha256: String,
        val sizeBytes: Long,
        val durationMs: Long,
        val addedAt: Long,
        val customTitle: String?,
        val customArtist: String?,
        val customAlbum: String?,
        val mimeType: String?
    ) {
        fun toEntity(file: java.io.File) = VaultItemEntity(
            sha256 = sha256,
            blobPath = file.absolutePath,
            uri = null,
            sizeBytes = sizeBytes,
            durationMs = durationMs,
            addedAt = addedAt,
            originalDeleted = false,
            customTitle = customTitle,
            customArtist = customArtist,
            customAlbum = customAlbum,
            mimeType = mimeType
        )
    }

    private companion object {
        private val BACKUP_MAGIC = byteArrayOf(0x52, 0x4D, 0x56, 0x42, 0x41, 0x4B, 0x30, 0x31)
        private val SHA256_PATTERN = Regex("[0-9a-f]{64}")
        private const val FORMAT_VERSION = 1
        private const val MANIFEST_ENTRY = "manifest.json"
        private const val HEADER_SIZE = 8 + 1 + 4 + 16 + 12
        private const val SALT_SIZE = 16
        private const val IV_SIZE = 12
        private const val AES_KEY_SIZE_BITS = 256
        private const val GCM_TAG_SIZE_BITS = 128
        private const val ITERATIONS = 310_000
        private const val MIN_ITERATIONS = 200_000
        private const val MAX_ITERATIONS = 1_000_000
        private const val KDF_SHA256 = 1
        private const val KDF_SHA1 = 2
        private const val MIN_PASSWORD_LENGTH = 8
        private const val MAX_ITEMS = 10_000
        private const val MAX_MANIFEST_BYTES = 4 * 1024 * 1024
        private const val MAX_METADATA_LENGTH = 4_096
        private val DISCARD_OUTPUT = object : java.io.OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(buffer: ByteArray, offset: Int, length: Int) = Unit
        }

        fun audioEntry(index: Int): String = "audio/$index"
    }
}
