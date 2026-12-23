package code.name.monkey.retromusic.youtube

/**
 * Resultado de una descarga de YouTube.
 */
data class YouTubeDownloadResult(
    val success: Boolean,
    val outputFile: java.io.File?,
    val errorMessage: String?,
    val durationMs: Long = 0
)

/**
 * Ejecutor de descargas con yt-dlp (Opción C principal).
 *
 * El binario yt-dlp se embalsa en `assets/` y se descompila a `filesDir/` al arranque.
 * Se requiere ffmpeg para conversión de audio (--extract-audio --audio-format mp3).
 *
 * TODO: agregar binarios yt-dlp + ffmpeg para Android (arm64-v8a, armeabi-v7a) a assets/.
 */
class YtDlpExecutor(private val context: android.content.Context) {

    private val ytDlpBinary: java.io.File by lazy {
        java.io.File(context.filesDir, "yt-dlp")
    }

    private val ffmpegBinary: java.io.File by lazy {
        java.io.File(context.filesDir, "ffmpeg")
    }

    /**
     * Descarga audio de un video de YouTube.
     *
     * @param url URL de YouTube (watch?v=...)
     * @param quality calidad de audio seleccionada
     * @param outputDir directorio de destino
     * @return [YouTubeDownloadResult]
     */
    suspend fun download(
        url: String,
        quality: AudioQuality,
        outputDir: java.io.File
    ): YouTubeDownloadResult {
        // TODO: verificar que yt-dlp y ffmpeg existen en filesDir
        // TODO: ejecutar: yt-dlp -f ${quality.format} --extract-audio --audio-format mp3 -o <output> <url>
        return YouTubeDownloadResult(
            success = false,
            outputFile = null,
            errorMessage = "yt-dlp no implementado aún — agregar binarios a assets/"
        )
    }
}

/**
 * Extractor de audio tipo NewPipe (Opción A, fallback).
 *
 * Extrae la URL directa del stream de audio parseando la API interna "innertube" de YouTube.
 * Se usa cuando yt-dlp falla (firma rota, etc.).
 *
 * TODO: implementar parseo de innertube o usar NewPipe Extractor vía JitPack.
 */
class YouTubeExtractor(private val context: android.content.Context) {

    suspend fun extractAudioUrl(videoUrl: String): String? {
        // TODO: implementar extracción de stream de audio desde innertube
        return null
    }
}
