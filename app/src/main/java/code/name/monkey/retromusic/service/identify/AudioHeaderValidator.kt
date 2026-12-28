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
package code.name.monkey.retromusic.service.identify

import java.io.File
import java.io.FileInputStream
import java.io.IOException

/**
 * K1-K3 — Validador de cabecera de archivos de audio.
 *
 * Detecta el formato de un archivo de audio leyendo sus "magic bytes" (cabecera)
 * sin confiar en la extensión del archivo. 100% puro JVM: sin imports de Android,
 * sin red, sin efectos secundarios.
 *
 * Uso típico: validar que un archivo importado realmente es audio antes de pasarlo
 * al decodificador o al identificador, evitando errores crípticos y posibles exploits
 * por traversal de rutas o archivos con extensiones falsas.
 */
object AudioHeaderValidator {

    /** Cabecera leída del archivo (máximo 32 bytes). */
    private data class Header private constructor(
        val bytes: ByteArray,
        val length: Int
    ) {
        companion object {
            fun fromFile(file: File): Header? {
                if (!file.exists() || !file.isFile) return null
                return try {
                    FileInputStream(file).use { input ->
                        val buffer = ByteArray(32)
                        val read = input.read(buffer)
                        if (read <= 0) null else Header(buffer.copyOf(read), read)
                    }
                } catch (_: IOException) {
                    null
                }
            }
        }
    }

    /** Formato de audio detectado. */
    sealed class AudioFormat {
        abstract val mimeType: String
        abstract val extension: String

        object MP3 : AudioFormat() {
            override val mimeType = "audio/mpeg"
            override val extension = ".mp3"
        }
        object FLAC : AudioFormat() {
            override val mimeType = "audio/flac"
            override val extension = ".flac"
        }
        object OGG : AudioFormat() {
            override val mimeType = "audio/ogg"
            override val extension = ".ogg"
        }
        object M4A : AudioFormat() {
            override val mimeType = "audio/mp4"
            override val extension = ".m4a"
        }
        object WAV : AudioFormat() {
            override val mimeType = "audio/wav"
            override val extension = ".wav"
        }
        object AAC : AudioFormat() {
            override val mimeType = "audio/aac"
            override val extension = ".aac"
        }
        object UNKNOWN : AudioFormat() {
            override val mimeType = "application/octet-stream"
            override val extension = ""
        }
    }

    private val MP3_ID3 = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte())
        private val FLAC = byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte())
        private val OGG = byteArrayOf('O'.code.toByte(), 'g'.code.toByte(), 'g'.code.toByte(), 'S'.code.toByte())
        private val RIFF = byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte())
        private val WAVE = byteArrayOf('W'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), 'E'.code.toByte())

        private fun startsWith(header: Header, prefix: ByteArray): Boolean {
            if (header.length < prefix.size) return false
            for (i in prefix.indices) {
                if (header.bytes[i] != prefix[i]) return false
            }
            return true
        }

        private fun containsWord(header: Header, offset: Int, word: ByteArray): Boolean {
            if (header.length < offset + word.size) return false
            for (i in word.indices) {
                if (header.bytes[offset + i] != word[i]) return false
            }
            return true
        }

        /** Detecta el formato a partir de los primeros bytes del archivo. */
        private fun detectHeader(header: Header): AudioFormat {
            if (header.length < 4) return AudioFormat.UNKNOWN

            val b = header.bytes

            // ID3v2 tag: "ID3"
            if (header.length >= 3 && b[0] == 0x49.toByte() && b[1] == 0x44.toByte() && b[2] == 0x33.toByte()) {
                return AudioFormat.MP3
            }

            // AAC ADTS: 0xFF followed by 0xF0/0xF1/0xF8/0xF9 (syncword 0xFFF, layer=00).
            // Debe chequearse ANTES que MP3 porque 0xF1 también matchea el patrón MP3 0xFx.
            val first = b[0].toInt() and 0xFF
            val second = b[1].toInt() and 0xFF
            if (first == 0xFF && (second == 0xF0 || second == 0xF1 || second == 0xF8 || second == 0xF9)) {
                return AudioFormat.AAC
            }

            // MPEG audio frame sync: 0xFF 0xFx (x = E..F for MPEG-1 Layer III / Layer II / Layer I)
            if (first == 0xFF && (second and 0xF0) == 0xF0) {
                return AudioFormat.MP3
            }

            // FLAC: "fLaC"
            if (startsWith(header, FLAC)) return AudioFormat.FLAC

            // OGG: "OggS"
            if (startsWith(header, OGG)) return AudioFormat.OGG

            // RIFF + WAVE
            if (startsWith(header, RIFF)) {
                if (header.length >= 12 &&
                    b[8] == 'W'.code.toByte() && b[9] == 'A'.code.toByte() &&
                    b[10] == 'V'.code.toByte() && b[11] == 'E'.code.toByte()) {
                    return AudioFormat.WAV
                }
            }

            // M4A / MP4: ftyp box
            if (header.length >= 12) {
                // ftyp box: size (4 bytes) + "ftyp" (4 bytes) at offset 4
                if (b[4] == 'f'.code.toByte() && b[5] == 't'.code.toByte() &&
                    b[6] == 'y'.code.toByte() && b[7] == 'p'.code.toByte()) {
                    return AudioFormat.M4A
                }
            }

            return AudioFormat.UNKNOWN
        }

        /** Lee la cabecera de un archivo y detecta su formato. */
        private fun detectFile(file: File): AudioFormat {
            return Header.fromFile(file)?.let { detectHeader(it) } ?: AudioFormat.UNKNOWN
        }

    /**
     * Detecta el formato de audio de [file] leyendo sus magic bytes.
     * Devuelve [AudioFormat.UNKNOWN] si no se reconoce o si hay un error de E/S.
     */
    fun detectFormat(file: File): AudioFormat = detectFile(file)

    /**
     * Devuelve true si [file] parece ser un archivo de audio válido según su cabecera.
     * Nunca lanza excepciones.
     */
    fun isValidAudioFile(file: File): Boolean {
        if (!file.exists() || !file.isFile) return false
        return detectFile(file) !is AudioFormat.UNKNOWN
    }

    /**
     * Devuelve el MIME type del archivo, o "application/octet-stream" si no se reconoce.
     */
    fun mimeTypeOf(file: File): String = detectFile(file).mimeType

    /**
     * Devuelve la extensión esperada para el archivo, o vacía si no se reconoce.
     */
    fun expectedExtension(file: File): String = detectFile(file).extension
}
