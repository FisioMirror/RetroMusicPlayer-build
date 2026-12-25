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
package code.name.monkey.retromusic.service.vault

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.CipherInputStream
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts vault blobs with a non-exportable Android Keystore key.
 *
 * The encrypted format is MAGIC || 12-byte IV || AES-GCM ciphertext and tag. Playback uses a
 * private cache file because both supported player engines require seekable, plaintext input.
 */
object VaultCryptoStore {

    private val magic = byteArrayOf(0x52, 0x4D, 0x56, 0x4C, 0x54, 0x30, 0x30, 0x31)
    private const val IV_SIZE = 12
    private const val TAG_SIZE_BITS = 128
    private const val KEY_ALIAS = "retromusic.vault.aes"
    private const val MIGRATION_PREFS = "vault_crypto"
    private const val MIGRATION_COMPLETE = "legacy_files_encrypted"
    private val fileLocks = ConcurrentHashMap<String, Any>()
    private val keyLock = Any()
    private val playbackCacheCleanupLock = Any()
    @Volatile
    private var playbackCacheCleaned = false

    data class DigestResult(val bytes: Long, val sha256: String)

    fun isVaultFile(context: Context, file: File): Boolean {
        if (!file.isFile) return false
        return isInsideVault(context, file)
    }

    private fun isInsideVault(context: Context, file: File): Boolean {
        val root = vaultDirectory(context).canonicalFile
        val candidate = file.canonicalFile
        return candidate.path.startsWith(root.path + File.separator)
    }

    fun ensureEncrypted(context: Context, file: File) {
        requireVaultFile(context, file)
        val key = file.canonicalPath
        synchronized(fileLocks.getOrPut(key) { Any() }) {
            if (!isEncrypted(file)) encryptFileInPlace(file)
        }
    }

    /**
     * Encrypts pre-existing plaintext files once. A failed migration is not marked complete,
     * so it can be retried without modifying files that were already migrated.
     */
    fun migrateLegacyFiles(context: Context) {
        val appContext = context.applicationContext
        val preferences = appContext.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        if (preferences.getBoolean(MIGRATION_COMPLETE, false)) return

        val directory = vaultDirectory(appContext)
        if ((!directory.exists() && !directory.mkdirs()) || !directory.isDirectory) {
            throw IOException("Could not create the vault directory")
        }
        val legacyFiles = directory.listFiles()
            ?: throw IOException("Could not inspect the private vault directory")
        legacyFiles
            .filter { it.isFile && !it.name.startsWith(".") }
            .forEach { ensureEncrypted(appContext, it) }

        if (!preferences.edit().putBoolean(MIGRATION_COMPLETE, true).commit()) {
            throw IOException("Could not persist the vault migration state")
        }
    }

    /**
     * Produces a seekable plaintext copy in the app-private playback cache.
     * The caller owns the returned file and must delete it when playback releases it.
     */
    fun createPlaybackCopy(context: Context, encryptedFile: File): File {
        ensureEncrypted(context, encryptedFile)
        val directory = File(context.applicationContext.cacheDir, "vault-playback")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Could not create the vault playback cache")
        }
        synchronized(playbackCacheCleanupLock) {
            if (!playbackCacheCleaned) {
                val staleFiles = directory.listFiles()
                    ?: throw IOException("Could not inspect the vault playback cache")
                staleFiles.forEach {
                    if (!it.delete()) throw IOException("Could not remove a stale playback cache")
                }
                playbackCacheCleaned = true
            }
        }
        val copy = File.createTempFile("vault-", ".playback", directory)
        try {
            FileOutputStream(copy).use { output ->
                copyDecrypted(context, encryptedFile, output)
                output.fd.sync()
            }
            return copy
        } catch (e: Exception) {
            if (copy.exists() && !copy.delete()) {
                e.addSuppressed(IOException("Could not remove a partial private playback cache"))
            }
            throw e
        }
    }

    /**
     * Borra todas las copias temporales de reproducción del baúl en
     * cacheDir/vault-playback. Llamar cuando se termina la reproducción del baúl para no dejar
     * copias de texto plano residuales en la caché privada de la app.
     */
    fun clearPlaybackCache(context: Context) {
        synchronized(playbackCacheCleanupLock) {
            val directory = File(context.applicationContext.cacheDir, "vault-playback")
            if (directory.exists() && directory.isDirectory) {
                directory.listFiles()?.forEach { file ->
                    if (!file.delete()) {
                        // Se ignora el fallo individual; se reintenta en la próxima limpieza.
                    }
                }
            }
            playbackCacheCleaned = false
        }
    }

    /** Copies authenticated plaintext to [output] and returns its size and SHA-256 digest. */
    fun copyDecrypted(
        context: Context,
        encryptedFile: File,
        output: OutputStream,
        digest: MessageDigest? = null
    ): DigestResult {
        requireVaultFile(context, encryptedFile)
        val bytes = openDecryptedStream(context, encryptedFile).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                output.write(buffer, 0, count)
                digest?.update(buffer, 0, count)
                total += count
            }
            total
        }
        return DigestResult(bytes, digest?.digest()?.toHex() ?: "")
    }

    /**
     * Copies [input] into an encrypted file while hashing the original plaintext.
     * The destination is created or replaced only after the encrypted output is complete.
     */
    fun encrypt(
        input: InputStream,
        destination: File,
        context: Context
    ): DigestResult {
        if (!isInsideVault(context, destination)) {
            throw IOException("Refusing to write a file outside the private vault")
        }
        if (destination.exists()) throw IOException("Vault destination already exists")
        val temporary = File.createTempFile(".vault-encrypt-", ".tmp", destination.parentFile)
        try {
            val result = encryptToFile(input, temporary)
            if (!temporary.renameTo(destination)) {
                throw IOException("Could not atomically install the encrypted vault file")
            }
            return result
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
    }

    private fun encryptFileInPlace(file: File) {
        val temporary = File.createTempFile(".vault-migrate-", ".tmp", file.parentFile)
        try {
            FileInputStream(file).use { input -> encryptToFile(input, temporary) }
            if (!temporary.renameTo(file)) {
                throw IOException("Could not atomically migrate a legacy vault file")
            }
        } finally {
            temporary.delete()
        }
    }

    private fun encryptToFile(input: InputStream, destination: File): DigestResult {
        // La clave de AndroidKeyStore exige cifrado aleatorio (setRandomizedEncryptionRequired):
        // pasarle un GCMParameterSpec con IV propio en ENCRYPT_MODE lanza
        // InvalidAlgorithmParameterException en Android real. El keystore genera el IV y lo
        // exponemos en cipher.iv; lo guardamos en el header junto al MAGIC.
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        if (iv == null || iv.size != IV_SIZE) {
            throw IOException("Unexpected vault IV size: ${iv?.size}")
        }
        cipher.updateAAD(magic)
        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        FileOutputStream(destination).use { fileOutput ->
            fileOutput.write(magic)
            fileOutput.write(iv)
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                if (count == 0) continue
                digest.update(buffer, 0, count)
                total += count
                cipher.update(buffer, 0, count)?.let { fileOutput.write(it) }
            }
            cipher.doFinal()?.let { fileOutput.write(it) }
            fileOutput.flush()
            fileOutput.fd.sync()
        }
        return DigestResult(total, digest.digest().toHex())
    }

    private fun openDecryptedStream(context: Context, file: File): InputStream {
        requireVaultFile(context, file)
        val input = FileInputStream(file)
        try {
            val header = ByteArray(magic.size + IV_SIZE)
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                if (count < 0) throw IOException("Truncated encrypted vault file")
                offset += count
            }
            if (!header.copyOfRange(0, magic.size).contentEquals(magic)) {
                throw IOException("Vault file is not encrypted")
            }
            val iv = header.copyOfRange(magic.size, header.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_SIZE_BITS, iv))
            cipher.updateAAD(magic)
            return CipherInputStream(input, cipher)
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }

    private fun isEncrypted(file: File): Boolean {
        if (file.length() < magic.size) return false
        val hasMagic = FileInputStream(file).use { input ->
            val header = ByteArray(magic.size)
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                if (count < 0) return@use false
                offset += count
            }
            header.contentEquals(magic)
        }
        if (hasMagic && file.length() < magic.size + IV_SIZE + TAG_SIZE_BITS / 8) {
            throw IOException("Encrypted vault file is truncated")
        }
        return hasMagic
    }

    private fun requireVaultFile(context: Context, file: File) {
        if (!isVaultFile(context, file)) {
            throw IOException("Refusing to access a file outside the private vault")
        }
    }

    private fun vaultDirectory(context: Context): File =
        File(context.applicationContext.filesDir, "vault")

    private fun getOrCreateKey(): SecretKey = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return@synchronized it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        generator.generateKey()
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
