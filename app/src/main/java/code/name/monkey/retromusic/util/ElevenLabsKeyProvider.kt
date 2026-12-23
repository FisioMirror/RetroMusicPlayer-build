/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.util

import android.content.Context

/**
 * DJ-V-C — Clave de API y Voice ID de ElevenLabs para la voz neuronal del DJ.
 *
 * Todo se guarda en SharedPreferences privadas (MODE_PRIVATE, solo esta app).
 * NUNCA se hardcodea la clave: el usuario la ingresa en Preferencias → DJ IA.
 * El APK se envía sin clave; [hasKey] es false hasta que el usuario la configure.
 *
 * Patrón idéntico a [ScrobbleKeyProvider] / [NvidiaAiKeyProvider]: getters y setters
 * sobre SharedPreferences, sin logging de valores.
 */
class ElevenLabsKeyProvider(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "retro_elevenlabs_key",
        Context.MODE_PRIVATE
    )

    /** API Key de ElevenLabs (sk_…). Default: vacío (sin clave configurada). */
    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    /** true si hay una API Key configurada (no solo espacios en blanco). */
    fun hasKey(): Boolean = apiKey.isNotBlank()

    /**
     * Voice ID de ElevenLabs para la síntesis.
     * Default: vacío → [DjVoiceElevenLabs] usa la voz premade por defecto.
     */
    var voiceId: String
        get() = prefs.getString(KEY_VOICE_ID, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_VOICE_ID, value.trim()).apply()

    /** Borra la API Key y el Voice ID (UI: "Desconfigurar ElevenLabs"). */
    fun clear() = prefs.edit().remove(KEY_API_KEY).remove(KEY_VOICE_ID).apply()

    private companion object {
        const val KEY_API_KEY = "elevenlabs_api_key"
        const val KEY_VOICE_ID = "elevenlabs_voice_id"
    }
}
