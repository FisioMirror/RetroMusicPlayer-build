/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.tts

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeech.OnInitListener
import java.util.*
import kotlin.concurrent.thread

/**
 * Implementación de [TtsEngine] usando TextToSpeech del sistema Android.
 *
 * Siempre disponible en cualquier dispositivo con servicios de Google o TTS del fabricante.
 * No requiere binarios nativos ni modelos adicionales. Usada como fallback cuando Piper
 * no está disponible o como motor principal si el usuario prefiere el TTS del sistema.
 */
class AndroidTtsEngine(private val context: Context) : TtsEngine, TextToSpeech.OnInitListener {

    private val tts = TextToSpeech(context.applicationContext, this)
    private var initialized = false
    private var availableLanguage: String? = null

    override val isReady: Boolean
        get() = initialized && availableLanguage != null

    override val language: String?
        get() = availableLanguage

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            initialized = true
            // Intentar español primero, luego el default del sistema.
            availableLanguage = when {
                tts.isLanguageAvailable(Locale("es", "ES")) == TextToSpeech.LANG_AVAILABLE ||
                tts.isLanguageAvailable(Locale("es", "ES")) == TextToSpeech.LANG_COUNTRY_AVAILABLE ->
                    "es-ES"
                tts.isLanguageAvailable(Locale("es", "MX")) == TextToSpeech.LANG_AVAILABLE ||
                tts.isLanguageAvailable(Locale("es", "MX")) == TextToSpeech.LANG_COUNTRY_AVAILABLE ->
                    "es-MX"
                else -> {
                    val default = tts.defaultLanguage
                    if (default != null) default.toString() else null
                }
            }
        }
    }

    override fun speak(text: String) {
        if (!isReady || text.isBlank()) return
        thread(isDaemon = true, start = true) {
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "RetroMusicPlayerTts")
        }
    }

    override fun stop() {
        tts.stop()
    }

    override fun shutdown() {
        tts.shutdown()
    }
}
