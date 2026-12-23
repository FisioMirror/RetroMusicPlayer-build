package code.name.monkey.retromusic.youtube

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream

/**
 * Ejecutor de descargas con yt-dlp (Opción C principal).
 *
 * El binario yt-dlp se embalsa en `assets/yt-dlp/` y se descompila a `filesDir/` al arranque.
 * Se requiere ffmpeg para conversión de audio (--extract-audio --audio-format mp3).
 *
 * Para usar en producción real, agregar los binarios precompilados de yt-dlp y ffmpeg
 * para Android (arm64-v8a, armeabi-v7a) a `src/main/assets/yt-dlp/`.
 */
class YtDlpExecutor(private val context: Context) {

    private val ytDlpBinary: File by lazy {
        extractAsset("yt-dlp/yt-dlp", "yt-dlp")
    }

    private val ffmpegBinary: File by lazy {
        extractAsset("yt-dlp/ffmpeg", "ffmpeg")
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
        outputDir: File
    ): YouTubeDownloadResult {
        outputDir.mkdirs()

        if (!ytDlpBinary.exists()) {
            return YouTubeDownloadResult(
                success = false,
                outputFile = null,
                title = null,
                artist = null,
                album = null,
                errorMessage = "yt-dlp binario no encontrado. Agregar assets/yt-dlp/yt-dlp para arm64-v8a/armeabi-v7a"
            )
        }

        val outputTemplate = File(outputDir, "%(title)s.%(ext)s").absolutePath

        val command = buildList {
            add(ytDlpBinary.absolutePath)
            add("--no-warnings")
            add("-f")
            add(quality.format)
            add("--extract-audio")
            add("--audio-format")
            add("mp3")
            add("--audio-quality")
            add("0")
            add("--ffmpeg-location")
            add(ffmpegBinary.absolutePath)
            add("-o")
            add(outputTemplate)
            add("--")
            add(url)
        }

        return try {
            withContext(Dispatchers.IO) {
                val process = ProcessBuilder(command)
                    .directory(outputDir)
                    .redirectErrorStream(true)
                    .start()

                val output = readFully(process.inputStream)
                val exitCode = process.waitFor()

                if (exitCode == 0) {
                    // Encontrar el archivo MP3 generado
                    val mp3File = findMp3(outputDir)
                    YouTubeDownloadResult(
                        success = true,
                        outputFile = mp3File,
                        title = null,
                        artist = null,
                        album = null,
                        errorMessage = null,
                        durationMs = 0
                    )
                } else {
                    YouTubeDownloadResult(
                        success = false,
                        outputFile = null,
                        title = null,
                        artist = null,
                        album = null,
                        errorMessage = "yt-dlp falló (exit $exitCode): $output",
                        durationMs = 0
                    )
                }
            }
        } catch (e: Exception) {
            YouTubeDownloadResult(
                success = false,
                outputFile = null,
                title = null,
                artist = null,
                album = null,
                errorMessage = "Error ejecutando yt-dlp: ${e.message ?: "Error desconocido"}",
                durationMs = 0
            )
        }
    }

    private fun extractAsset(assetName: String, outName: String): File {
        val outFile = File(context.filesDir, outName)
        if (outFile.exists()) return outFile

        context.assets.open(assetName).use { input ->
            outFile.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        outFile.setExecutable(true, false)
        return outFile
    }

    private fun readFully(input: InputStream): String {
        val buffer = ByteArray(8192)
        val builder = StringBuilder()
        var read: Int
        read = input.read(buffer)
        while (read >= 0) {
            builder.append(String(buffer, 0, read))
            read = input.read(buffer)
        }
        return builder.toString()
    }

    private fun findMp3(dir: File): File? {
        return dir.listFiles { f -> f.extension?.equals("mp3", ignoreCase = true) == true }
            ?.maxByOrNull { it.lastModified() }
    }
}
