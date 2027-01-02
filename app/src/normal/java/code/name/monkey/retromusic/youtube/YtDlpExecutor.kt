package code.name.monkey.retromusic.youtube

import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.DisposableHandle
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Ejecutor de descargas con yt-dlp (Opción C).
 *
 * yt-dlp es una **opción protegida**: solo se usa si existen binarios reales
 * en `assets/yt-dlp/` (arm64-v8a / armeabi-v7a + ffmpeg). Hoy ese directorio solo
 * tiene un README, así que [hasBinaries] devuelve false y [download] informa que
 * los binarios faltan. El motor real de descarga es NewPipe ([YouTubeDownloadService]).
 *
 * Responsabilidades que sí asume:
 * - Validar que la URL sea de YouTube ([isYouTubeUrl]).
 * - Detectar si faltan los binarios y fallar limpio ([hasBinaries]).
 * - Ejecución con timeout y destrucción del proceso ante cancelación.
 */
class YtDlpExecutor(private val context: Context) {

    /** Directorio donde se desempaquetarían los binarios (cache privado de la app). */
    private val binDir: File = File(context.cacheDir, "yt-dlp-bin")

    /** Binario yt-dlp (desempaquetado bajo demanda). */
    private val ytDlpBinary: File by lazy { extractAsset("yt-dlp/yt-dlp", "yt-dlp") }

    /** Binario ffmpeg (desempaquetado bajo demanda). */
    private val ffmpegBinary: File by lazy { extractAsset("yt-dlp/ffmpeg", "ffmpeg") }

    /** Tiempo máximo de espera para una descarga de yt-dlp (5 minutos). */
    private val DOWNLOAD_TIMEOUT_MS = 300_000L

    /**
     * Indica si hay binarios reales de yt-dlp y ffmpeg embebidos.
     * Si falta alguno, [download] devuelve un [YouTubeDownloadResult] con error en vez de lanzar.
     */
    fun hasBinaries(): Boolean = assetExists("yt-dlp/yt-dlp") && assetExists("yt-dlp/ffmpeg")

    /**
     * Valida que [url] sea una dirección de YouTube (watch?v=, youtu.be, shorts, embed).
     */
    fun isYouTubeUrl(url: String): Boolean = YouTubeInputParser.extractVideoId(url) != null

    /**
     * Descarga audio de un video de YouTube con yt-dlp.
     *
     * Solo avanza si [hasBinaries] y la URL es válida. Usa [withTimeout] y destruye el
     * proceso si la corrutina se cancela.
     */
    suspend fun download(
        url: String,
        quality: AudioQuality,
        outputDir: File
    ): YouTubeDownloadResult {
        outputDir.mkdirs()
        if (!isYouTubeUrl(url)) {
            return failure(null, null, null, null, "La URL no es una dirección de YouTube válida")
        }
        if (!hasBinaries()) {
            return failure(
                null, null, null, null,
                "yt-dlp no disponible: faltan binarios en assets/yt-dlp/ (solo hay README)."
            )
        }

        return try {
            withContext(Dispatchers.IO) {
                var process: Process? = null
                var disposeHandle: DisposableHandle? = null
                try {
                    withTimeout(DOWNLOAD_TIMEOUT_MS) {
                        val outputTemplate = File(outputDir, "%(title)s.%(ext)s").absolutePath
                        val command = buildList {
                            add(ytDlpBinary.absolutePath)
                            add("--no-warnings")
                            add("-f")
                            add(quality.format)
                            add("--extract-audio")
                            add("--audio-format")
                            add(quality.outputFormat)
                            add("--audio-quality")
                            add("0")
                            add("--ffmpeg-location")
                            add(ffmpegBinary.absolutePath)
                            add("-o")
                            add(outputTemplate)
                            add("--")
                            add(url)
                        }
                        process = ProcessBuilder(command)
                            .directory(outputDir)
                            .redirectErrorStream(true)
                            .start()

                        // Ante cancelación de la corrutina, matamos el proceso.
                        val job = kotlinx.coroutines.currentCoroutineContext()[Job]
                        disposeHandle = job?.invokeOnCompletion { cause ->
                            if (cause != null) destroyProcess(process)
                        }

                        val output = readFully(process.inputStream)
                        val exitCode = process.waitFor()
                        disposeHandle?.dispose()

                        if (exitCode == 0) {
                            val outputFile = findAudio(outputDir, quality.outputFormat)
                            if (outputFile != null) {
                                YouTubeDownloadResult(
                                    success = true,
                                    outputFile = outputFile,
                                    title = null,
                                    artist = null,
                                    album = null,
                                    errorMessage = null,
                                    durationMs = 0
                                )
                            } else {
                                failure(
                                    null, null, null, null,
                                    "yt-dlp terminó sin generar el formato ${quality.outputFormat}"
                                )
                            }
                        } else {
                            failure(null, null, null, null,
                                "yt-dlp falló (exit $exitCode): $output")
                        }
                    }
                } catch (e: CancellationException) {
                    destroyProcess(process)
                    throw e
                } finally {
                    disposeHandle?.dispose()
                }
            }
        } catch (e: Exception) {
            failure(null, null, null, null,
                "Error ejecutando yt-dlp: ${e.message ?: "Error desconocido"}")
        }
    }

    private fun destroyProcess(process: Process?) {
        if (process == null) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            process.destroyForcibly()
        } else {
            process.destroy()
        }
    }

    private fun failure(
        outputFile: File?, title: String?, artist: String?, album: String?,
        errorMessage: String
    ): YouTubeDownloadResult =
        YouTubeDownloadResult(
            success = false,
            outputFile = outputFile,
            title = title,
            artist = artist,
            album = album,
            errorMessage = errorMessage,
            durationMs = 0
        )

    /**
     * Devuelve true si el asset existe (sin lanzar si falta).
     */
    private fun assetExists(name: String): Boolean {
        return try {
            context.assets.open(name).use { return true }
        } catch (e: IOException) {
            false
        }
    }

    private fun extractAsset(assetName: String, outName: String): File {
        val outFile = File(binDir, outName)
        if (outFile.exists()) return outFile
        binDir.mkdirs()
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

    private fun findAudio(dir: File, extension: String): File? {
        return dir.listFiles { f -> f.extension.equals(extension, ignoreCase = true) }
            ?.maxByOrNull { it.lastModified() }
    }
}
