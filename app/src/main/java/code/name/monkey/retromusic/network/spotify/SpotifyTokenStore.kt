package code.name.monkey.retromusic.network.spotify

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SpotifyTokenStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val lock = Any()

    fun readTokens(): SpotifyTokens? = synchronized(lock) {
        val encryptedAccess = preferences.getString(KEY_ACCESS, null) ?: return@synchronized null
        val encryptedRefresh = preferences.getString(KEY_REFRESH, null)
        val encryptedScope = preferences.getString(KEY_SCOPE, null)
        SpotifyTokens(
            accessToken = decrypt(encryptedAccess),
            refreshToken = encryptedRefresh?.let(::decrypt),
            expiresAtEpochSeconds = preferences.getLong(KEY_EXPIRES, 0L),
            scope = encryptedScope?.let(::decrypt)
        )
    }

    fun saveTokens(tokens: SpotifyTokens?) {
        if (tokens == null) {
            clear()
            return
        }
        synchronized(lock) {
            check(
                preferences.edit()
                    .putString(KEY_ACCESS, encrypt(tokens.accessToken))
                    .putString(KEY_REFRESH, tokens.refreshToken?.let(::encrypt))
                    .putLong(KEY_EXPIRES, tokens.expiresAtEpochSeconds)
                    .putString(KEY_SCOPE, tokens.scope?.let(::encrypt))
                    .commit()
            ) { "Could not save Spotify tokens" }
        }
    }

    fun readPending(): SpotifyPendingAuthorization? = synchronized(lock) {
        val verifier = preferences.getString(KEY_VERIFIER, null) ?: return@synchronized null
        val state = preferences.getString(KEY_STATE, null) ?: return@synchronized null
        SpotifyPendingAuthorization(verifier = decrypt(verifier), state = decrypt(state))
    }

    fun savePending(pending: SpotifyPendingAuthorization) {
        synchronized(lock) {
            check(
                preferences.edit()
                    .putString(KEY_VERIFIER, encrypt(pending.verifier))
                    .putString(KEY_STATE, encrypt(pending.state))
                    .commit()
            ) { "Could not save Spotify authorization state" }
        }
    }

    fun clearPending() {
        synchronized(lock) {
            preferences.edit()
                .remove(KEY_VERIFIER)
                .remove(KEY_STATE)
                .commit()
        }
    }

    fun clear() {
        synchronized(lock) {
            preferences.edit().clear().commit()
            val keyStore = keyStore()
            if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return Base64.encodeToString(cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > IV_SIZE) { "Saved Spotify value is invalid" }
        val iv = payload.copyOfRange(0, IV_SIZE)
        val ciphertext = payload.copyOfRange(IV_SIZE, payload.size)
        val key = getExistingKey() ?: throw IllegalStateException("Spotify secure storage is unavailable")
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, iv))
        return cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }

    private fun getExistingKey(): SecretKey? = keyStore().getKey(KEY_ALIAS, null) as? SecretKey

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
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

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private companion object {
        const val PREFERENCES = "retro_spotify_oauth"
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_SCOPE = "scope"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "oauth_state"
        const val KEY_ALIAS = "retromusic.spotify.oauth.aes"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_SIZE_BITS = 128
    }
}
