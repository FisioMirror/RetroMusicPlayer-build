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
import code.name.monkey.retromusic.service.vault.VaultSessionPreferences

enum class VaultNotificationMode(val value: String) {
    DISCREET("discreet"),
    BALANCED("balanced"),
    COMPLETE("complete");

    companion object {
        fun from(value: String?): VaultNotificationMode =
            entries.firstOrNull { it.value == value } ?: DISCREET
    }
}

/**
 * E2/E3 — Guarda las credenciales y preferencias de scrobbling del usuario en SharedPreferences
 * privadas (modo privado, solo accesible por esta app). NUNCA se escriben en el código fuente:
 * el fork es público. Mismo patrón que [IdentifyKeyProvider].
 *
 * La UI (Preferencias → Scrobbling) setea estos valores; [code.name.monkey.retromusic.repository.ScrobbleDispatcher]
 * los lee en el momento del envío. Los getters NUNCA se loguean.
 *
 * Qué pide cada servicio (verificado el 21-dic-2026):
 * - ListenBrainz: solo el user token (listenbrainz.org/settings). Header `Authorization: Token <token>`.
 * - Last.fm: api_key + api_secret de una app registrada en last.fm/api/account/create (gratis)
 *   y la session key (sk) obtenida con auth.getMobileSession. El scrobbling es gratuito;
 *   el resto de la API de Last.fm requiere cuenta Pro (no se usa acá).
 */
class ScrobbleKeyProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "retro_scrobble_keys",
        Context.MODE_PRIVATE
    )

    /** Contexto para consultas de PackageManager (ej. detectar Pano Scrobbler instalado). */
    val context: Context = context.applicationContext

    // ---- ListenBrainz ----

    /** User token de ListenBrainz (listenbrainz.org/settings). Se envía como `Authorization: Token <token>`. */
    var listenBrainzToken: String
        get() = prefs.getString(KEY_LB_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LB_TOKEN, value.trim()).apply()

    /** Interruptor maestro de ListenBrainz (la UI lo expone como checkbox "Activar ListenBrainz"). */
    var listenBrainzEnabled: Boolean
        get() = prefs.getBoolean(KEY_LB_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_LB_ENABLED, value).apply()

    /** true si ListenBrainz está activado Y hay token configurado. */
    fun hasListenBrainz(): Boolean = listenBrainzEnabled && listenBrainzToken.isNotBlank()

    /** Username de ListenBrainz (listenbrainz.org). No es secreto: sirve para consultar su historial público. */
    var listenBrainzUsername: String
        get() = prefs.getString(KEY_LB_USERNAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LB_USERNAME, value.trim()).apply()

    /** true si hay username de ListenBrainz configurado. */
    fun hasListenBrainzUsername(): Boolean = listenBrainzUsername.isNotBlank()

    // ---- Last.fm ----

    /** API key de la app de Last.fm del usuario (last.fm/api/account/create). 32 caracteres. */
    var lastFmApiKey: String
        get() = prefs.getString(KEY_LFM_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LFM_API_KEY, value.trim()).apply()

    /** API secret de esa app. Se usa SOLO para firmar localmente (api_sig); nunca sale en claro. */
    var lastFmApiSecret: String
        get() = prefs.getString(KEY_LFM_API_SECRET, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LFM_API_SECRET, value.trim()).apply()

    /** Session key (sk) de Last.fm. Se obtiene con auth.getMobileSession (la password no se guarda). */
    var lastFmSessionKey: String
        get() = prefs.getString(KEY_LFM_SESSION_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LFM_SESSION_KEY, value.trim()).apply()

    /** Usuario de Last.fm (no es secreto; sirve para mostrar "Conectado como X" en la UI). */
    var lastFmUsername: String
        get() = prefs.getString(KEY_LFM_USERNAME, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_LFM_USERNAME, value.trim()).apply()

    /** Interruptor maestro de Last.fm. */
    var lastFmEnabled: Boolean
        get() = prefs.getBoolean(KEY_LFM_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_LFM_ENABLED, value).apply()

    /** true si Last.fm está activado Y hay key+secret+session configurados. */
    fun hasLastFm(): Boolean =
        lastFmEnabled &&
            lastFmApiKey.isNotBlank() &&
            lastFmApiSecret.isNotBlank() &&
            lastFmSessionKey.isNotBlank()

    // ---- Privacidad / baúl ----

    /** Compatibilidad con el interruptor global anterior; los destinos nuevos son independientes. */
    var vaultScrobbleOptIn: Boolean
        get() = vaultListenBrainzScrobbleOptIn || vaultLastFmScrobbleOptIn
        set(value) {
            vaultListenBrainzScrobbleOptIn = value
            vaultLastFmScrobbleOptIn = value
        }

    var vaultListenBrainzScrobbleOptIn: Boolean
        get() = prefs.getBoolean(KEY_VAULT_LB_OPT_IN, legacyVaultScrobbleOptIn)
        set(value) = prefs.edit().putBoolean(KEY_VAULT_LB_OPT_IN, value).apply()

    var vaultLastFmScrobbleOptIn: Boolean
        get() = prefs.getBoolean(KEY_VAULT_LFM_OPT_IN, legacyVaultScrobbleOptIn)
        set(value) = prefs.edit().putBoolean(KEY_VAULT_LFM_OPT_IN, value).apply()

    /** Pano receives the real active-session metadata only after this explicit opt-in. */
    var vaultPanoScrobbleOptIn: Boolean
        get() = prefs.getBoolean(KEY_VAULT_PANO_OPT_IN, false)
        set(value) = prefs.edit().putBoolean(KEY_VAULT_PANO_OPT_IN, value).apply()

    /**
     * E1 — Si está activado, el usuario ha sido advertido del riesgo de doble scrobble
     * (Pano instalado + scrobbling nativo activo) y ha optado por continuar de todas formas.
     * Default: false.
     */
    var avoidDoubleScrobble: Boolean
        get() = prefs.getBoolean(KEY_AVOID_DOUBLE_SCROBBLE, false)
        set(value) = prefs.edit().putBoolean(KEY_AVOID_DOUBLE_SCROBBLE, value).apply()

    var vaultNotificationMode: VaultNotificationMode
        get() {
            val options = VaultSessionPreferences(context).options
            return when {
                !options.showInNotifications ||
                    (!options.showTitle && !options.showArtist && !options.showAlbum && !options.showArtwork) ->
                    VaultNotificationMode.DISCREET
                options.showArtwork -> VaultNotificationMode.COMPLETE
                else -> VaultNotificationMode.BALANCED
            }
        }
        set(value) {
            prefs.edit().putString(KEY_VAULT_NOTIFICATION_MODE, value.value).apply()
            VaultSessionPreferences(context).options = VaultSessionPreferences.optionsForMode(value)
        }

    // ---- E1: scrobble de reproducciones de otras apps (MediaSessionManager) ----

    /**
     * Opt-in para scrobblear lo que reproducen otras apps (Spotify, YouTube Music, etc.)
     * leyendo su MediaSession. Requiere además «Acceso a notificaciones» en el sistema.
     * Default: false.
     */
    var otherAppsScrobbleEnabled: Boolean
        get() = prefs.getBoolean(KEY_OTHER_APPS_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_OTHER_APPS_ENABLED, value).apply()

    /** Paquetes de otras apps que el usuario decidió ignorar (por defecto ninguno). */
    var blockedOtherAppsPackages: Set<String>
        get() = prefs.getStringSet(KEY_OTHER_APPS_BLOCKED, emptySet()).orEmpty().toSet()
        set(value) = prefs.edit().putStringSet(KEY_OTHER_APPS_BLOCKED, value).apply()

    /** true si el scrobble de otras apps está activo y hay algún destino configurado. */
    fun hasOtherAppsScrobble(): Boolean = otherAppsScrobbleEnabled && hasAnyDestination()

    private val legacyVaultScrobbleOptIn: Boolean
        get() = prefs.getBoolean(KEY_VAULT_OPT_IN, false)

    /** true si al menos un destino de scrobbling está listo para enviar. */
    fun hasAnyDestination(): Boolean = hasListenBrainz() || hasLastFm()

    // ---- E2/E3: «sonando ahora» y favoritos (opt-in, nunca para el baúl) ----

    var nowPlayingEnabled: Boolean
        get() = prefs.getBoolean(KEY_NOW_PLAYING, false)
        set(value) = prefs.edit().putBoolean(KEY_NOW_PLAYING, value).apply()

    var loveSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_LOVE_SYNC, false)
        set(value) = prefs.edit().putBoolean(KEY_LOVE_SYNC, value).apply()

    // ---- J6: credenciales guardadas aunque el servicio esté pausado ----

    /** Hay token aunque el switch esté apagado (pausa): la cola de ese servicio se conserva. */
    fun hasListenBrainzCredentials(): Boolean = listenBrainzToken.isNotBlank()

    fun hasLastFmCredentials(): Boolean =
        lastFmApiKey.isNotBlank() && lastFmApiSecret.isNotBlank() && lastFmSessionKey.isNotBlank()

    /** J6 — revoca un servicio: borra sus credenciales y lo apaga, sin tocar la cola del otro. */
    fun revokeListenBrainz() {
        prefs.edit().remove(KEY_LB_TOKEN).putBoolean(KEY_LB_ENABLED, false).apply()
    }

    fun revokeLastFm() {
        prefs.edit()
            .remove(KEY_LFM_SESSION_KEY)
            .remove(KEY_LFM_USERNAME)
            .putBoolean(KEY_LFM_ENABLED, false)
            .apply()
    }

    /**
     * E1 — true si hay riesgo de doble scrobble: Pano Scrobbler está instalado
     * Y el scrobbling nativo (ListenBrainz o Last.fm) está activo.
     * Si [avoidDoubleScrobble] ya está activado, el usuario fue advertido y eligió continuar.
     */
    fun hasDoubleScrobbleRisk(): Boolean {
        if (avoidDoubleScrobble) return false
        return PanoScrobblerDetector.isInstalled(context) && hasAnyDestination()
    }

    /** Borra TODAS las credenciales y preferencias (la UI lo expone como "Desconfigurar scrobbling"). */
    fun clear() {
        prefs.edit().clear().apply()
        VaultSessionPreferences(context).resetNotificationOptions()
    }

    private companion object {
        const val KEY_LB_TOKEN = "listenbrainz_token"
        const val KEY_LB_USERNAME = "listenbrainz_username"
        const val KEY_LB_ENABLED = "listenbrainz_enabled"
        const val KEY_LFM_API_KEY = "lastfm_api_key"
        const val KEY_LFM_API_SECRET = "lastfm_api_secret"
        const val KEY_LFM_SESSION_KEY = "lastfm_session_key"
        const val KEY_LFM_USERNAME = "lastfm_username"
        const val KEY_LFM_ENABLED = "lastfm_enabled"
        const val KEY_VAULT_OPT_IN = "vault_scrobble_opt_in"
        const val KEY_VAULT_LB_OPT_IN = "vault_scrobble_listenbrainz_opt_in"
        const val KEY_VAULT_LFM_OPT_IN = "vault_scrobble_lastfm_opt_in"
        const val KEY_VAULT_PANO_OPT_IN = "vault_scrobble_pano_opt_in"
        const val KEY_VAULT_NOTIFICATION_MODE = "vault_notification_mode"

        /** E1: usuario fue advertido del riesgo de doble scrobble y eligió continuar. */
        const val KEY_AVOID_DOUBLE_SCROBBLE = "avoid_double_scrobble"
        const val KEY_NOW_PLAYING = "scrobble_now_playing"
        const val KEY_LOVE_SYNC = "scrobble_love_sync"
        const val KEY_OTHER_APPS_ENABLED = "scrobble_other_apps_enabled"
        const val KEY_OTHER_APPS_BLOCKED = "scrobble_other_apps_blocked"
    }
}