/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.util

import android.content.Context

/**
 * Claves de API para fuentes de imágenes de artista (fondos, logos, portadas HD).
 * Las claves las ingresa el usuario en Preferencias; NUNCA se escriben en el código fuente:
 * el fork es público. La default de TheAudioDB ("123") es la clave pública genérica de la API,
 * configurable por el usuario.
 *
 * La UI (Preferencias → Imágenes) setea estos valores; [ArtistImageResolver] los lee al
 * resolver la imagen. Los getters NUNCA se loguean.
 */
class ArtistImageKeyProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "retro_artist_image_keys",
        Context.MODE_PRIVATE
    )

    /** API key de Fanart.tv (personal, la carga el usuario). Default vacío. */
    var fanartTvApiKey: String
        get() = prefs.getString(KEY_FANARTTV, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_FANARTTV, value.trim()).apply()

    /** API key de TheAudioDB. Default "123" (clave pública genérica). */
    var audioDbApiKey: String
        get() = prefs.getString(KEY_AUDIODB, "123").orEmpty()
        set(value) = prefs.edit().putString(KEY_AUDIODB, value.trim()).apply()

    /** true si hay una key de Fanart.tv configurada. */
    fun hasFanartTv(): Boolean = fanartTvApiKey.isNotBlank()

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val KEY_FANARTTV = "fanarttv_api_key"
        const val KEY_AUDIODB = "audiodb_api_key"
    }
}
