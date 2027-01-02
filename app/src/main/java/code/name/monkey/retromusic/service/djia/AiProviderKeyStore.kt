package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AiProviderKeyStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val lock = Any()

    fun get(provider: AiProviderId): String? = synchronized(lock) {
        val encoded = preferences.getString(preferenceKey(provider), null) ?: return@synchronized null
        runCatching { decrypt(encoded) }.getOrNull()?.takeIf(String::isNotBlank)
    }

    fun set(provider: AiProviderId, value: String) {
        val trimmed = value.trim()
        require(trimmed.length <= MAX_KEY_LENGTH) { "API key is too long" }
        synchronized(lock) {
            if (trimmed.isEmpty()) {
                preferences.edit().remove(preferenceKey(provider)).commit()
            } else {
                val encoded = encrypt(trimmed)
                check(preferences.edit().putString(preferenceKey(provider), encoded).commit()) {
                    "Could not save provider API key"
                }
            }
        }
    }

    fun clear(provider: AiProviderId) = synchronized(lock) {
        preferences.edit().remove(preferenceKey(provider)).commit()
    }

    fun has(provider: AiProviderId): Boolean = get(provider) != null

    private fun preferenceKey(provider: AiProviderId): String = "key_${provider.id}"

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv + encrypted, Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > IV_SIZE) { "Saved provider API key is invalid" }
        val iv = payload.copyOfRange(0, IV_SIZE)
        val ciphertext = payload.copyOfRange(IV_SIZE, payload.size)
        val key = getExistingKey() ?: throw IllegalStateException("The provider key is unavailable")
        val cipher = Cipher.getInstance(CIPHER)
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
        const val PREFERENCES = "cloud_ai_credentials"
        const val KEY_ALIAS = "retromusic.cloud_ai.aes"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_SIZE_BITS = 128
        const val MAX_KEY_LENGTH = 512
    }
}
