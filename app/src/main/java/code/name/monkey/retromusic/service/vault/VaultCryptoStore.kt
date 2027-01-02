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
import java.util.UUID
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
object VaultCryptoStore : VaultCipher {

    private val magic = byteArrayOf(0x52, 0x4D, 0x56, 0x4C, 0x54, 0x30, 0x30, 0x31)

    /**
     * F2 — formato v2: `RMVLT002` + largo del alias (1 byte) + alias UTF-8 + IV + AES-GCM.
     * El alias en el header permite rotar la clave sin perder archivos si la rotación se corta.
     * Los archivos v1 (`RMVLT001` + IV + texto cifrado) siguen usando la clave por defecto.
     */
    private val magicV2 = "RMVLT002".toByteArray(Charsets.US_ASCII)
    private const val IV_SIZE = 12
    private const val TAG_SIZE_BITS = 128
    private const val KEY_ALIAS = "retromusic.vault.aes"
    private const val KEY_ALIAS_PREFIX = "retromusic.vault.aes"
    private const val MAX_ALIAS_LENGTH = 96
    private const val MIGRATION_PREFS = "vault_crypto"
    private const val MIGRATION_COMPLETE = "legacy_files_encrypted"
    private const val ACTIVE_KEY_ALIAS = "active_key_alias"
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

    /** Detecta rutas del baúl aunque el archivo ya no exista, para purgar cachés y bloquear lecturas. */
    fun isVaultPath(context: Context, path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return try {
            isInsideVault(context, File(path))
        } catch (e: Exception) {
            false
        }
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
            if (!isEncrypted(file)) encryptFileInPlace(context, file, activeKeyAlias(context))
        }
    }

    /**
     * Encrypts pre-existing plaintext files once. A failed migration is not marked complete,
     * so it can be retried without modifying files that were already migrated.
     */
    override fun migrateLegacyFiles(context: Context) {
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
    override fun createPlaybackCopy(context: Context, encryptedFile: File): File {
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
    override fun copyDecrypted(
        context: Context,
        encryptedFile: File,
        output: OutputStream,
        digest: MessageDigest?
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
    override fun encrypt(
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
            val result = encryptToFile(input, temporary, activeKeyAlias(context))
            if (!temporary.renameTo(destination)) {
                throw IOException("Could not atomically install the encrypted vault file")
            }
            return result
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
    }

    private fun encryptFileInPlace(context: Context, file: File, alias: String) {
        val temporary = File.createTempFile(".vault-migrate-", ".tmp", file.parentFile)
        try {
            FileInputStream(file).use { input -> encryptToFile(input, temporary, alias) }
            if (!temporary.renameTo(file)) {
                throw IOException("Could not atomically migrate a legacy vault file")
            }
        } finally {
            temporary.delete()
        }
    }

    private fun encryptToFile(input: InputStream, destination: File, alias: String): DigestResult {
        // La clave de AndroidKeyStore exige cifrado aleatorio (setRandomizedEncryptionRequired):
        // pasarle un GCMParameterSpec con IV propio en ENCRYPT_MODE lanza
        // InvalidAlgorithmParameterException en Android real. El keystore genera el IV y lo
        // exponemos en cipher.iv; lo guardamos en el header junto al MAGIC.
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey(alias))
        val iv = cipher.iv
        if (iv == null || iv.size != IV_SIZE) {
            throw IOException("Unexpected vault IV size: ${iv?.size}")
        }
        val aliasBytes = alias.toByteArray(Charsets.UTF_8)
        if (aliasBytes.isEmpty() || aliasBytes.size > MAX_ALIAS_LENGTH) {
            throw IOException("Invalid vault key alias")
        }
        val header = ByteArray(magicV2.size + 1 + aliasBytes.size)
        System.arraycopy(magicV2, 0, header, 0, magicV2.size)
        header[magicV2.size] = aliasBytes.size.toByte()
        System.arraycopy(aliasBytes, 0, header, magicV2.size + 1, aliasBytes.size)
        cipher.updateAAD(header)

        val digest = MessageDigest.getInstance("SHA-256")
        var total = 0L
        FileOutputStream(destination).use { fileOutput ->
            fileOutput.write(header)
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

    private class VaultHeader(val alias: String?, val iv: ByteArray, val aad: ByteArray)

    private fun readFully(input: InputStream, target: ByteArray) {
        var offset = 0
        while (offset < target.size) {
            val count = input.read(target, offset, target.size - offset)
            if (count < 0) throw IOException("Truncated encrypted vault file")
            offset += count
        }
    }

    private fun readHeader(input: InputStream): VaultHeader {
        val prefix = ByteArray(magic.size)
        readFully(input, prefix)
        return when {
            prefix.contentEquals(magic) -> {
                val iv = ByteArray(IV_SIZE)
                readFully(input, iv)
                VaultHeader(alias = null, iv = iv, aad = magic.copyOf())
            }
            prefix.contentEquals(magicV2) -> {
                val length = input.read()
                if (length <= 0 || length > MAX_ALIAS_LENGTH) {
                    throw IOException("Invalid vault key alias length")
                }
                val aliasBytes = ByteArray(length)
                readFully(input, aliasBytes)
                val iv = ByteArray(IV_SIZE)
                readFully(input, iv)
                val aad = ByteArray(magicV2.size + 1 + length)
                System.arraycopy(magicV2, 0, aad, 0, magicV2.size)
                aad[magicV2.size] = length.toByte()
                System.arraycopy(aliasBytes, 0, aad, magicV2.size + 1, length)
                VaultHeader(String(aliasBytes, Charsets.UTF_8), iv, aad)
            }
            else -> throw IOException("Vault file is not encrypted")
        }
    }

    private fun openDecryptedStream(context: Context, file: File): InputStream {
        requireVaultFile(context, file)
        val input = FileInputStream(file)
        try {
            val header = readHeader(input)
            val key = getExistingKey(header.alias ?: KEY_ALIAS)
                ?: throw IOException("Vault key is not available")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, header.iv))
            cipher.updateAAD(header.aad)
            return CipherInputStream(input, cipher)
        } catch (e: Exception) {
            input.close()
            throw e
        }
    }

    private fun isEncrypted(file: File): Boolean {
        if (file.length() < magic.size) return false
        val header = ByteArray(magic.size)
        FileInputStream(file).use { input ->
            var offset = 0
            while (offset < header.size) {
                val count = input.read(header, offset, header.size - offset)
                if (count < 0) return false
                offset += count
            }
        }
        val hasMagic = header.contentEquals(magic) || header.contentEquals(magicV2)
        if (hasMagic && file.length() < magic.size + IV_SIZE + TAG_SIZE_BITS / 8) {
            throw IOException("Encrypted vault file is truncated")
        }
        return hasMagic
    }

    // ── F2: rotación de clave y borrado criptográfico ───────────────────────

    private fun activeKeyAlias(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        return prefs.getString(ACTIVE_KEY_ALIAS, null)?.takeIf { it.isNotBlank() } ?: KEY_ALIAS
    }

    /**
     * F2 — rota la clave AES del baúl:
     * 1. Genera una clave nueva en AndroidKeyStore y la marca como activa.
     * 2. Recifra cada archivo con su clave actual (la del header) hacia la clave nueva,
     *    con reemplazo atómico y verificación GCM completa del contenido anterior.
     * 3. Solo al terminar borra las claves que ya no referencia ningún archivo.
     * Un corte a mitad de camino deja todos los archivos legibles (cada uno dice su alias).
     *
     * @return cantidad de archivos recifrados.
     */
    fun rotateKey(context: Context): Int {
        val appContext = context.applicationContext
        val directory = vaultDirectory(appContext)
        if (!directory.exists()) return 0
        val prefs = appContext.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE)
        val newAlias = "$KEY_ALIAS_PREFIX.${UUID.randomUUID().toString().replace("-", "").take(8)}"
        synchronized(keyLock) {
            getOrCreateKey(newAlias)
            if (!prefs.edit().putString(ACTIVE_KEY_ALIAS, newAlias).commit()) {
                deleteKey(newAlias)
                throw IOException("Could not persist the new vault key alias")
            }
        }

        var rotated = 0
        val files = directory.listFiles()?.filter { it.isFile && !it.name.startsWith(".") }.orEmpty()
        for (file in files) {
            val lock = synchronized(fileLocks) {
                fileLocks.getOrPut(file.canonicalPath) { Any() }
            }
            synchronized(lock) {
                if (!isEncrypted(file)) {
                    encryptFileInPlace(appContext, file, newAlias)
                    rotated++
                    return@synchronized
                }
                val currentAlias = readAliasOf(file)
                if (currentAlias == newAlias) return@synchronized
                reencryptFile(file, currentAlias, newAlias)
                rotated++
            }
        }

        cleanupUnusedKeys(referencedAliases(appContext, directory) + newAlias)
        clearPlaybackCache(appContext)
        return rotated
    }

    private fun readAliasOf(file: File): String {
        return FileInputStream(file).use { input ->
            val header = readHeader(input)
            header.alias ?: KEY_ALIAS
        }
    }

    private fun reencryptFile(file: File, oldAlias: String, newAlias: String) {
        val temporary = File.createTempFile(".vault-rotate-", ".tmp", file.parentFile)
        try {
            val source = FileInputStream(file)
            val plainStream: InputStream = try {
                val header = readHeader(source)
                val actualAlias = header.alias ?: KEY_ALIAS
                if (actualAlias != oldAlias) {
                    throw IOException("Vault key alias changed during rotation")
                }
                val key = getExistingKey(actualAlias)
                    ?: throw IOException("Vault key is not available")
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, header.iv))
                cipher.updateAAD(header.aad)
                CipherInputStream(source, cipher)
            } catch (e: Exception) {
                source.close()
                throw e
            }
            // Leer hasta el final verifica el tag GCM del archivo viejo antes de reemplazarlo.
            plainStream.use { input -> encryptToFile(input, temporary, newAlias) }
            if (!temporary.renameTo(file)) {
                throw IOException("Could not atomically install the rotated vault file")
            }
        } catch (e: Exception) {
            temporary.delete()
            throw e
        }
    }

    private fun referencedAliases(context: Context, directory: File): Set<String> {
        val aliases = mutableSetOf<String>()
        directory.listFiles()?.forEach { file ->
            if (!file.isFile || file.name.startsWith(".")) return@forEach
            try {
                if (!isEncrypted(file)) {
                    aliases += activeKeyAlias(context)
                } else {
                    aliases += readAliasOf(file)
                }
            } catch (e: Exception) {
                // Archivo ilegible: conservar la clave activa por precaución.
                aliases += activeKeyAlias(context)
            }
        }
        return aliases
    }

    /**
     * F2 — borrado criptográfico irreversible del baúl:
     * destruye todas las claves AES del baúl en AndroidKeyStore (los blobs dejan de ser
     * descifrables aunque queden restos), borra los archivos cifrados, la caché de
     * reproducción en texto plano y reinicia el estado de cifrado.
     *
     * @return cantidad de archivos del baúl eliminados.
     */
    fun cryptoErase(context: Context): Int {
        val appContext = context.applicationContext
        synchronized(keyLock) {
            try {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                keyStore.aliases().toList().forEach { alias ->
                    if (alias.startsWith(KEY_ALIAS_PREFIX)) {
                        try {
                            keyStore.deleteEntry(alias)
                        } catch (_: Exception) {
                            // Se continúa: el objetivo es invalidar todo lo posible.
                        }
                    }
                }
            } catch (_: Exception) {
                // Si el Keystore no está disponible la clave no se puede usar de todos modos.
            }
            appContext.getSharedPreferences(MIGRATION_PREFS, Context.MODE_PRIVATE).edit()
                .remove(ACTIVE_KEY_ALIAS)
                .putBoolean(MIGRATION_COMPLETE, true)
                .commit()
        }
        clearPlaybackCache(appContext)
        val directory = vaultDirectory(appContext)
        var deleted = 0
        if (directory.exists()) {
            directory.listFiles()?.forEach { entry ->
                if (entry.isFile) {
                    if (entry.delete()) deleted++
                } else if (entry.isDirectory) {
                    entry.deleteRecursively()
                }
            }
        }
        return deleted
    }

    private fun requireVaultFile(context: Context, file: File) {
        if (!isVaultFile(context, file)) {
            throw IOException("Refusing to access a file outside the private vault")
        }
    }

    private fun vaultDirectory(context: Context): File =
        File(context.applicationContext.filesDir, "vault")

    private fun getExistingKey(alias: String): SecretKey? = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        keyStore.getKey(alias, null) as? SecretKey
    }

    private fun getOrCreateKey(alias: String = KEY_ALIAS): SecretKey = synchronized(keyLock) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(alias, null) as? SecretKey)?.let { return@synchronized it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        generator.generateKey()
    }

    private fun deleteKey(alias: String) {
        synchronized(keyLock) {
            try {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
            } catch (_: Exception) {
                // La limpieza de claves es best-effort.
            }
        }
    }

    private fun cleanupUnusedKeys(keep: Set<String>) {
        synchronized(keyLock) {
            try {
                val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
                keyStore.aliases().toList().forEach { alias ->
                    if (alias.startsWith(KEY_ALIAS_PREFIX) && alias !in keep) {
                        try {
                            keyStore.deleteEntry(alias)
                        } catch (_: Exception) {
                            // Best-effort.
                        }
                    }
                }
            } catch (_: Exception) {
                // Best-effort.
            }
        }
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
