/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import java.io.File

/** Nombres de archivo y MIME type de las descargas de YouTube (helpers puros). */
object YouTubeFileNames {

    private val INVALID_CHARS = Regex("[\\\\/:*?\"<>|\\p{Cntrl}]")
    private const val MAX_LENGTH = 120

    /** Sanea el título para usarlo como nombre de archivo (sin rutas ni caracteres prohibidos). */
    fun sanitize(title: String, fallback: String = "youtube_download"): String {
        val cleaned = title
            .replace(INVALID_CHARS, "_")
            .trim()
            .trim('.')
            .take(MAX_LENGTH)
            .trim()
            .trim('.')
        return cleaned.ifBlank { fallback }
    }

    /** Devuelve un archivo libre en [dir]: `<base>.<suffix>`, `<base> (2).<suffix>`, etc. */
    fun uniqueFile(dir: File, baseName: String, suffix: String): File {
        val cleanSuffix = suffix.trim().trim('.').ifBlank { "m4a" }
        var candidate = File(dir, "$baseName.$cleanSuffix")
        var index = 2
        while (candidate.exists()) {
            candidate = File(dir, "$baseName ($index).$cleanSuffix")
            index++
        }
        return candidate
    }

    /** Archivo temporal `.part` donde se escribe la descarga antes de publicarla. */
    fun partFile(target: File): File = File(target.parentFile, "${target.name}.part")

    /** MIME type aproximado según la extensión del stream de audio. */
    fun mimeTypeForSuffix(suffix: String): String = when (suffix.lowercase()) {
        "mp3" -> "audio/mpeg"
        "m4a", "mp4" -> "audio/mp4"
        "webm" -> "audio/webm"
        "opus", "ogg", "oga" -> "audio/ogg"
        "aac" -> "audio/aac"
        "flac" -> "audio/flac"
        "wav" -> "audio/x-wav"
        else -> "audio/mpeg"
    }
}

/** N4: versión del extractor que se muestra como estado en la pantalla de YouTube. */
object YouTubeExtractorInfo {
    const val ENGINE_NAME = "NewPipe Extractor"
    const val VERSION = "0.27.1"

    fun label(): String = "$ENGINE_NAME v$VERSION"
}
