/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.util

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import code.name.monkey.retromusic.BuildConfig
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the user's optional NVIDIA API key encrypted with a non-exportable Keystore key. */
class NvidiaAiKeyProvider(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES,
        Context.MODE_PRIVATE
    )

    var apiKey: String
        get() = synchronized(lock) {
            if (preferences.getBoolean(KEY_DEFAULT_DISABLED, false)) return@synchronized ""
            val encrypted = preferences.getString(KEY_VALUE, null)
                ?: return@synchronized BuildConfig.NVIDIA_API_KEY_DEFAULT.trim()
            decrypt(encrypted)
        }
        set(value) {
            val trimmed = value.trim()
            require(trimmed.length <= MAX_KEY_LENGTH) { "API key is too long" }
            synchronized(lock) {
                if (trimmed.isEmpty()) {
                    clearStoredKey()
                } else {
                    val stored = encrypt(trimmed)
                    check(
                        preferences.edit()
                            .putString(KEY_VALUE, stored)
                            .remove(KEY_DEFAULT_DISABLED)
                            .commit()
                    ) {
                        "Could not save NVIDIA API key"
                    }
                }
            }
        }

    fun hasApiKey(): Boolean = synchronized(lock) {
        if (preferences.getBoolean(KEY_DEFAULT_DISABLED, false)) return@synchronized false
        if (!preferences.contains(KEY_VALUE)) {
            return@synchronized BuildConfig.NVIDIA_API_KEY_DEFAULT.isNotBlank()
        }
        KeyStore.getInstance(ANDROID_KEY_STORE)
            .apply { load(null) }
            .containsAlias(KEY_ALIAS)
    }

    /** Borra la clave guardada y desactiva la clave por defecto del build hasta que se cargue otra. */
    fun clear() = synchronized(lock) { clearStoredKey() }

    private fun clearStoredKey() {
        check(
            preferences.edit()
                .remove(KEY_VALUE)
                .putBoolean(KEY_DEFAULT_DISABLED, true)
                .commit()
        ) {
            "Could not remove NVIDIA API key"
        }
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val payload = cipher.iv + encrypted
        return Base64.encodeToString(payload, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > IV_SIZE) { "Saved NVIDIA API key is invalid" }
        val iv = payload.copyOfRange(0, IV_SIZE)
        val ciphertext = payload.copyOfRange(IV_SIZE, payload.size)
        val cipher = Cipher.getInstance(CIPHER)
        val key = getExistingKey()
            ?: throw IllegalStateException("The saved key is unavailable; configure it again.")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, iv))
        return cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }

    private fun getExistingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        return keyStore.getKey(KEY_ALIAS, null) as? SecretKey
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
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
        return generator.generateKey()
    }

    private companion object {
        const val PREFERENCES = "retro_nvidia_ai_key"
        const val KEY_VALUE = "encrypted_api_key"
        const val KEY_DEFAULT_DISABLED = "default_api_key_disabled"
        const val KEY_ALIAS = "retromusic.nvidia.metadata.aes"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_SIZE_BITS = 128
        const val MAX_KEY_LENGTH = 512
        val lock = Any()
    }
}
