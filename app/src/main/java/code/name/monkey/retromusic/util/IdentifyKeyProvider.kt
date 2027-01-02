/*
 * Copyright (c) 2020 Hemanth Savarla.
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
 *
 */
package code.name.monkey.retromusic.util

import android.content.Context
import code.name.monkey.retromusic.BuildConfig

/**
 * C1 — Guarda el proveedor y las credenciales del usuario en SharedPreferences privadas.
 * AudD requiere token y consentimiento explícito antes de enviar audio; AcoustID queda
 * disponible como proveedor legado seleccionado manualmente o como fallback opt-in.
 *
 * Si el usuario nunca guardó un valor en la app, se usa el valor compilado desde los
 * secrets de CI ([BuildConfig]); en cuanto el usuario guarda algo (aunque sea vacío)
 * manda su valor. Así el APK de CI funciona sin pegar claves a mano y la UI sigue
 * permitiendo cambiarlas o borrarlas.
 */
class IdentifyKeyProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    var provider: IdentifyProvider
        get() = IdentifyProvider.fromValue(prefs.getString(KEY_PROVIDER, IdentifyProvider.AUDD.value))
        set(value) = prefs.edit().putString(KEY_PROVIDER, value.value).apply()

    var auddToken: String
        get() = storedOrDefault(KEY_AUDD_TOKEN, BuildConfig.AUDD_API_TOKEN_DEFAULT)
        set(value) = prefs.edit().putString(KEY_AUDD_TOKEN, value.trim()).apply()

    var auddAudioConsent: Boolean
        get() = prefs.getBoolean(KEY_AUDD_AUDIO_CONSENT, false)
        set(value) = prefs.edit().putBoolean(KEY_AUDD_AUDIO_CONSENT, value).apply()

    var fallbackEnabled: Boolean
        get() = prefs.getBoolean(KEY_FALLBACK_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_FALLBACK_ENABLED, value).apply()

    /** Credenciales legadas; solo se usan si el usuario elige expresamente AcoustID. */
    var appKey: String
        get() = storedOrDefault(KEY_APP, BuildConfig.ACOUSTID_APP_KEY_DEFAULT)
        set(value) = prefs.edit().putString(KEY_APP, value.trim()).apply()

    var userKey: String
        get() = storedOrDefault(KEY_USER, BuildConfig.ACOUSTID_USER_KEY_DEFAULT)
        set(value) = prefs.edit().putString(KEY_USER, value.trim()).apply()

    /** true si la key viene de la configuración guardada por el usuario. */
    fun hasStoredAuddToken(): Boolean = prefs.contains(KEY_AUDD_TOKEN)

    private fun storedOrDefault(key: String, default: String): String =
        if (prefs.contains(key)) prefs.getString(key, "").orEmpty() else default.trim()

    fun hasAppKey(): Boolean = appKey.isNotBlank()

    fun hasAuddToken(): Boolean = auddToken.isNotBlank()

    fun canIdentifyWithAudd(): Boolean =
        provider == IdentifyProvider.AUDD && hasAuddToken() && auddAudioConsent

    fun canIdentifyWithAcoustid(): Boolean =
        provider == IdentifyProvider.ACOUSTID && hasAppKey()

    fun canUploadAuddAudio(): Boolean = hasAuddToken() && auddAudioConsent

    fun canUseAuddAsFallback(): Boolean = fallbackEnabled && canUploadAuddAudio()

    fun canUseAcoustidAsFallback(): Boolean = fallbackEnabled && hasAppKey()

    fun canUploadAudioForIdentification(): Boolean =
        canIdentifyWithAudd() || canUseAuddAsFallback()

    fun hasIdentificationConfiguration(): Boolean = when (provider) {
        IdentifyProvider.AUDD -> canIdentifyWithAudd() || canUseAcoustidAsFallback()
        IdentifyProvider.ACOUSTID -> canIdentifyWithAcoustid() || canUseAuddAsFallback()
    }

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val PREFS_NAME = "retro_dj_identify_keys"
        const val KEY_PROVIDER = "identify_provider"
        const val KEY_AUDD_TOKEN = "audd_token"
        const val KEY_AUDD_AUDIO_CONSENT = "audd_audio_consent"
        const val KEY_FALLBACK_ENABLED = "identify_fallback_enabled"
        const val KEY_APP = "acoustid_app_key"
        const val KEY_USER = "acoustid_user_key"
    }
}

enum class IdentifyProvider(val value: String) {
    AUDD("audd"),
    ACOUSTID("acoustid");

    companion object {
        fun fromValue(value: String?): IdentifyProvider =
            entries.firstOrNull { it.value == value } ?: AUDD
    }
}
