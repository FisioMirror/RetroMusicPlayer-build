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

/**
 * Interfaz del motor de síntesis de voz (TTS).
 *
 * Permite cambiar entre implementaciones sin tocar el resto del código:
 *  - [AndroidTtsEngine]: usa TextToSpeech del sistema (siempre disponible).
 *  - [PiperTtsManager]: usa sherpa-onnx + modelos Piper 100% offline (requiere .aar y modelos).
 */
interface TtsEngine {

    /** Si el motor está listo para hablar. */
    val isReady: Boolean

    /** Idioma configurado (ej: "es-ES", "es-MX"). */
    val language: String?

    /**
     * Último error no fatal del motor (p. ej. fallo al copiar assets de Piper). `null` si
     * todo va bien. Sirve para diagnóstico/UI sin romper el contrato de [speak].
     */
    val lastError: String?
        get() = null

    /**
     * Habla [text]. Nunca lanza excepciones: errores internos se capturan y se silencia.
     */
    fun speak(text: String)

    /** Detiene cualquier reproducción en curso. */
    fun stop()

    /** Libera recursos. Llamar desde onDestroy. */
    fun shutdown()
}
