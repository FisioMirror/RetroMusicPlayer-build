/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class ConnectorTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAtEpochSeconds: Long = 0L,
    val scope: String? = null
)

data class ConnectorPendingAuth(
    val verifier: String,
    val state: String
)

/**
 * Almacenamiento cifrado (Android Keystore AES/GCM) de tokens OAuth y estado PKCE por
 * conector. Cada conector usa su propio SharedPreferences y alias de clave.
 */
class ConnectorTokenStore(context: Context, connectorName: String) {
    private val safeName = connectorName.lowercase().replace(Regex("[^a-z0-9_]"), "_")
    private val preferences = context.applicationContext
        .getSharedPreferences("retro_connector_${safeName}_oauth", Context.MODE_PRIVATE)
    private val alias = "retromusic.connector.$safeName.oauth.aes"
    private val lock = Any()

    fun readTokens(): ConnectorTokens? = synchronized(lock) {
        val encryptedAccess = preferences.getString(KEY_ACCESS, null) ?: return@synchronized null
        val encryptedRefresh = preferences.getString(KEY_REFRESH, null)
        val encryptedScope = preferences.getString(KEY_SCOPE, null)
        ConnectorTokens(
            accessToken = decrypt(encryptedAccess),
            refreshToken = encryptedRefresh?.let(::decrypt),
            expiresAtEpochSeconds = preferences.getLong(KEY_EXPIRES, 0L),
            scope = encryptedScope?.let(::decrypt)
        )
    }

    fun saveTokens(tokens: ConnectorTokens?) {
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
            ) { "No se pudieron guardar los tokens del conector" }
        }
    }

    fun readPending(): ConnectorPendingAuth? = synchronized(lock) {
        val verifier = preferences.getString(KEY_VERIFIER, null) ?: return@synchronized null
        val state = preferences.getString(KEY_STATE, null) ?: return@synchronized null
        ConnectorPendingAuth(verifier = decrypt(verifier), state = decrypt(state))
    }

    fun savePending(pending: ConnectorPendingAuth) {
        synchronized(lock) {
            check(
                preferences.edit()
                    .putString(KEY_VERIFIER, encrypt(pending.verifier))
                    .putString(KEY_STATE, encrypt(pending.state))
                    .commit()
            ) { "No se pudo guardar el estado OAuth del conector" }
        }
    }

    fun clearPending() {
        synchronized(lock) {
            preferences.edit().remove(KEY_VERIFIER).remove(KEY_STATE).commit()
        }
    }

    fun clear() {
        synchronized(lock) {
            preferences.edit().clear().commit()
            val keyStore = keyStore()
            if (keyStore.containsAlias(alias)) keyStore.deleteEntry(alias)
        }
    }

    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        return Base64.encodeToString(
            cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8)),
            Base64.NO_WRAP
        )
    }

    private fun decrypt(value: String): String {
        val payload = Base64.decode(value, Base64.NO_WRAP)
        require(payload.size > IV_SIZE) { "Valor cifrado del conector inválido" }
        val iv = payload.copyOfRange(0, IV_SIZE)
        val ciphertext = payload.copyOfRange(IV_SIZE, payload.size)
        val key = getExistingKey() ?: throw IllegalStateException("Almacén seguro no disponible")
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, iv))
        return cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }

    private fun getExistingKey(): SecretKey? = keyStore().getKey(alias, null) as? SecretKey

    private fun getOrCreateKey(): SecretKey {
        getExistingKey()?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE)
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
        return generator.generateKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEY_STORE).apply { load(null) }

    private companion object {
        const val KEY_ACCESS = "access_token"
        const val KEY_REFRESH = "refresh_token"
        const val KEY_EXPIRES = "expires_at"
        const val KEY_SCOPE = "scope"
        const val KEY_VERIFIER = "pkce_verifier"
        const val KEY_STATE = "oauth_state"
        const val ANDROID_KEY_STORE = "AndroidKeyStore"
        const val CIPHER = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val TAG_SIZE_BITS = 128
    }
}
