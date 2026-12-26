package code.name.monkey.retromusic.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHandle
import code.name.monkey.retromusic.service.tasks.TaskKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * Servicio de descarga de YouTube con Foreground Service (tipo dataSync).
 *
 * Mantiene la descarga activa incluso si la app pasa a segundo plano.
 * Notificación de progreso con su propio ID (no colisiona con el ID 1 del reproductor).
 * Motor de descarga: NewPipe Extractor (stream de audio vía HTTP, sin API key).
 * yt-dlp se mantiene solo como opción protegida ([YtDlpExecutor]) si hubiera binarios.
 */
class YouTubeDownloadService : Service() {

    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private var currentJob: kotlinx.coroutines.Job? = null
    private var currentTask: TaskHandle? = null

    private val notificationManager: NotificationManagerCompat by lazy {
        NotificationManagerCompat.from(this)
    }

    /** Canal de notificación para descargas de YouTube. */
    private val channelId = "youtube_download"

    /** ID propio de notificación (no usa el 1, que es del reproductor principal). */
    private val NOTIFICATION_ID = 2001

    /** Cliente HTTP para descargar el stream de audio (stream a archivo). */
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val url = intent.getStringExtra("url") ?: return START_NOT_STICKY
        val qualityName = intent.getStringExtra("quality") ?: AudioQuality.MEDIUM.name
        val quality = AudioQuality.values().firstOrNull { it.name == qualityName } ?: AudioQuality.MEDIUM
        val title = intent.getStringExtra("title")
        val artist = intent.getStringExtra("artist")

        // Permiso de notificaciones en tiempo de ejecución (API 33+).
        // startForeground exige una notificación; si no hay permiso, no podemos continuar.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                return START_NOT_STICKY
            }
        }

        startForeground(
            NOTIFICATION_ID,
            buildNotification(getString(R.string.yt_notif_starting), 0f).build()
        )

        // N13: la descarga se muestra en el centro de tareas y se puede cancelar desde ahí.
        currentTask?.fail(getString(R.string.task_interrupted))
        val task = TaskCenter.start(
            kind = TaskKind.DOWNLOAD,
            title = title?.takeIf { it.isNotBlank() }
                ?: getString(R.string.task_download_yt_title),
            detail = getString(R.string.task_state_running),
            canPause = false
        ) {
            currentJob?.cancel()
        }
        currentTask = task
        currentJob?.cancel()
        currentJob = scope.launch {
            var outputFile: File? = null
            try {
                // Motor NewPipe (solo peticiones pequeñas de red).
                ensureNewPipeInitialized()

                val outputDir = getOutputDir()
                val result = downloadViaNewPipe(url, quality, outputDir, task)
                outputFile = result.outputFile

                if (result.success) {
                    YouTubePostProcessor.process(
                        outputFile ?: return@launch,
                        this@YouTubeDownloadService,
                        result.title ?: title ?: getString(R.string.yt_notif_title),
                        result.artist ?: artist ?: "",
                        result.album,
                        null, // year
                        null  // genre
                    )
                    task.complete()
                    updateNotification(getString(R.string.yt_notif_complete), 1f)
                } else {
                    val message = result.errorMessage
                        ?: getString(R.string.yt_error_download_failed)
                    task.fail(message)
                    updateNotification(
                        getString(R.string.yt_notif_error, message),
                        0f
                    )
                }
            } catch (e: CancellationException) {
                // Cancelada desde el centro de tareas (el estado final ya lo guardó TaskCenter).
                throw e
            } catch (e: Exception) {
                val message = e.message ?: getString(R.string.yt_error_download_failed)
                task.fail(message)
                updateNotification(
                    getString(R.string.yt_notif_error, message),
                    0f
                )
            } finally {
                if (task.isActive) task.fail(getString(R.string.task_interrupted))
                // Limpieza: si la descarga no tuvo éxito, descartar archivo parcial.
                outputFile?.takeIf { !it.exists() }?.delete()
                if (currentTask === task) currentTask = null
                stopForeground(true)
                stopSelf()
            }
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder? = null

    override fun onDestroy() {
        currentTask?.takeIf { it.isActive }?.fail(getString(R.string.task_interrupted))
        currentTask = null
        currentJob?.cancel()
        super.onDestroy()
    }

    /** Directorio de destino: externalMediaDirs (API 29+) con fallback filesDir (API < 29). */
    private fun getOutputDir(): File {
        val folder = YouTubeDownloadPrefs.youtubeDownloadFolder
        val base = if (folder.isNullOrBlank()) {
            val external = externalMediaDirs.firstOrNull()
            if (external != null) external else filesDir
        } else {
            File(folder)
        }
        return File(base, "youtube_downloads").apply { mkdirs() }
    }

    /**
     * Descarga el stream de audio de YouTube vía NewPipe + HTTP directo.
     *
     * 1. Resuelve [StreamInfo] con NewPipe (título, artista, duración, streams).
     * 2. Selecciona el mejor [AudioStream] según [quality] (prefiere PROGRESSIVE_HTTP).
     * 3. Descarga el stream por HTTP directamente al archivo de destino.
     */
    private suspend fun downloadViaNewPipe(
        url: String,
        quality: AudioQuality,
        outputDir: File,
        task: TaskHandle? = null
    ): YouTubeDownloadResult {
        return withContext(Dispatchers.IO) {
            val service = ServiceList.YouTube
            val info = StreamInfo.getInfo(service, url)

            val title = info.name
            val artist = info.uploaderName
            val durationMs = info.duration

            // Preferimos streams progresivos (descarga directa de archivo).
            val progressive = info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            val candidates = if (progressive.isNotEmpty()) progressive else info.audioStreams
            val stream = selectAudioStream(candidates, quality)
                ?: candidates.firstOrNull()
                ?: return@withContext failure(null, title, artist, null,
                    "No se encontró stream de audio para este video")

            val streamUrl = stream.url
            if (streamUrl.isNullOrBlank()) {
                return@withContext failure(null, title, artist, null,
                    "El stream de audio no tiene URL descargable")
            }

            // Nombre de archivo: título + sufijo del formato (m4a, webm, opus…)
            val suffix = stream.format?.suffix?.takeIf { it.isNotBlank() } ?: "m4a"
            val safeTitle = title.takeIf { it.isNotBlank() } ?: "youtube_download"
            val outputFile = File(outputDir, "${safeTitle.sanitizeFileName()}.$suffix")

            try {
                val request = okhttp3.Request.Builder().url(streamUrl).build()
                val response = httpClient.newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    return@withContext failure(null, title, artist, null,
                        "Servidor de YouTube respondió ${response.code}")
                }
                response.use { resp ->
                    val body = resp.body ?: return@withContext failure(
                        null, title, artist, null,
                        "No se pudo leer el stream de audio"
                    )
                    val declaredBytes = body.contentLength()
                    var downloaded = 0L
                    var lastPercent = -1
                    body.byteStream().use { input ->
                        outputFile.outputStream().use { output ->
                            val buffer = ByteArray(16 * 1024)
                            while (true) {
                                currentCoroutineContext().ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                if (read == 0) continue
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (declaredBytes > 0) {
                                    val fraction =
                                        (downloaded.toFloat() / declaredBytes).coerceIn(0f, 1f)
                                    val percent = (fraction * 100).toInt()
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        val detail = getString(
                                            R.string.yt_notif_downloading, percent
                                        )
                                        task?.updateProgress(fraction, detail)
                                        updateNotification(detail, fraction)
                                    }
                                }
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                return@withContext failure(null, title, artist, null,
                    "Error descargando el stream: ${e.message ?: "Error desconocido"}")
            }

            YouTubeDownloadResult(
                success = true,
                outputFile = outputFile,
                title = title,
                artist = artist,
                album = null,
                errorMessage = null,
                durationMs = durationMs
            )
        }
    }

    /**
     * Selecciona el [AudioStream] más adecuado según la calidad pedida.
     * - BEST: el de mayor bitrate promedio.
     - HIGH: bitrate >= 256 kbps.
     - MEDIUM: bitrate >= 128 kbps.
     - LOW: bitrate <= 128 kbps.
     - OPUS: formato Opus nativo.
     */
    private fun selectAudioStream(streams: List<AudioStream>, quality: AudioQuality): AudioStream? {
        return when (quality) {
            AudioQuality.BEST -> streams.maxByOrNull { it.averageBitrate }
            AudioQuality.HIGH -> streams.firstOrNull { it.averageBitrate >= 256_000 }
                ?: streams.maxByOrNull { it.averageBitrate }
            AudioQuality.MEDIUM -> streams.firstOrNull { it.averageBitrate >= 128_000 }
                ?: streams.maxByOrNull { it.averageBitrate }
            AudioQuality.LOW -> streams.firstOrNull { it.averageBitrate > 0 && it.averageBitrate <= 128_000 }
                ?: streams.minByOrNull { it.averageBitrate }
            AudioQuality.OPUS -> streams.firstOrNull { it.format == MediaFormat.OPUS }
                ?: streams.firstOrNull { it.format == MediaFormat.WEBMA_OPUS }
                ?: streams.maxByOrNull { it.averageBitrate }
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

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                getString(R.string.yt_notif_channel),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.yt_notif_channel_desc)
            }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(text: String, progress: Float): NotificationCompat.Builder {
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.yt_notif_title))
            .setContentText(text)
            .setProgress(100, (progress * 100).toInt(), false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
    }

    private fun updateNotification(text: String, progress: Float) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(text, progress).build())
    }

    /** Sanea un nombre de archivo para evitar caracteres problemáticos. */
    private fun String.sanitizeFileName(): String =
        replace(Regex("[\\\\/:*?\"<>|]"), "_").take(120)
}
