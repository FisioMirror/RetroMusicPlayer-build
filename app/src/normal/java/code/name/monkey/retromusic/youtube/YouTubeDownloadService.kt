package code.name.monkey.retromusic.youtube

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.documentfile.provider.DocumentFile
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.service.tasks.TaskCenter
import code.name.monkey.retromusic.service.tasks.TaskHandle
import code.name.monkey.retromusic.service.tasks.TaskKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Servicio de descarga de YouTube con Foreground Service (tipo dataSync).
 *
 * N2/N4/Y1:
 * - Cola secuencial: varios pedidos se encolan y se procesan de a uno (no se cancela el anterior).
 * - Reintentos con backoff exponencial sólo para fallos transitorios (red, 429, 5xx);
 *   403/PoToken, extracción o falta de stream fallan rápido con un mensaje claro.
 * - Descarga a un `.part` que se publica recién al completarse y se borra si falla o se cancela.
 * - Al terminar publica el archivo en MediaStore (scanner) para que aparezca en la biblioteca.
 * - Cada descarga se registra en TaskCenter (N13) y se puede cancelar.
 *
 * Motor de descarga: NewPipe Extractor (stream de audio vía HTTP, sin API key).
 * yt-dlp se mantiene solo como opción protegida ([YtDlpExecutor]) si hubiera binarios.
 */
class YouTubeDownloadService : Service() {

    private data class DownloadRequest(
        val url: String,
        val quality: AudioQuality,
        val title: String?,
        val artist: String?,
        val thumbnailUrl: String?
    )

    private sealed class Outcome {
        data class Success(
            val file: File,
            val title: String,
            val artist: String,
            val album: String?,
            val durationMs: Long,
            val mimeType: String,
            val thumbnailUrl: String?
        ) : Outcome()

        data class Failure(val failure: YouTubeFailure) : Outcome()
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val queueLock = Any()
    private val queue = ArrayDeque<DownloadRequest>()
    private var workerJob: Job? = null
    private var currentDownloadJob: Job? = null
    private var activeRequest: DownloadRequest? = null
    private var activeTask: TaskHandle? = null

    private val notificationManager: NotificationManagerCompat by lazy {
        NotificationManagerCompat.from(this)
    }

    /** Canal de notificación para descargas de YouTube. */
    private val channelId = "youtube_download"

    /** ID propio de notificación (no usa el 1, que es del reproductor principal). */
    private val NOTIFICATION_ID = 2001

    /** Cliente HTTP para descargar el stream de audio (stream a archivo). */
    private val httpClient = HttpClientProvider.default.newBuilder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .withNetworkPolicy()
        .build()

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            cancelActiveAndQueue()
            return START_NOT_STICKY
        }

        // Opt-in apagado (defensa extra además de la UI): no se descarga nada.
        if (!YouTubeDownloadPrefs.isEnabled(this)) {
            startForegroundWithType(
                buildNotification(getString(R.string.yt_error_disabled), 0f).build()
            )
            stopForegroundCompat(removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        val requests = parseRequests(intent)
        if (requests.isEmpty()) {
            startForegroundWithType(
                buildNotification(getString(R.string.yt_error_invalid_url), 0f).build()
            )
            stopForegroundCompat(removeNotification = true)
            stopSelf()
            return START_NOT_STICKY
        }

        synchronized(queueLock) { queue.addAll(requests) }
        // Cada llamada a startForegroundService exige startForeground en pocos segundos.
        val waiting = synchronized(queueLock) { queue.size }
        val text = if (activeRequest != null) {
            getString(R.string.yt_notif_queued, waiting)
        } else {
            getString(R.string.yt_notif_starting)
        }
        startForegroundWithType(buildNotification(text, 0f).build())
        ensureWorker()
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        activeTask?.takeIf { it.isActive }?.fail(getString(R.string.task_interrupted))
        activeTask = null
        currentDownloadJob?.cancel()
        workerJob?.cancel()
        synchronized(queueLock) { queue.clear() }
        serviceScope.cancel()
        super.onDestroy()
    }

    // ---------------------------------------------------------------- cola

    private fun ensureWorker() {
        synchronized(queueLock) {
            if (workerJob?.isActive == true) return
            workerJob = serviceScope.launch { processQueue() }
        }
    }

    private suspend fun processQueue() {
        while (true) {
            val next = synchronized(queueLock) { queue.removeFirstOrNull() } ?: break
            activeRequest = next
            processRequest(next)
            activeRequest = null
        }
        synchronized(queueLock) {
            workerJob = null
            if (queue.isEmpty()) {
                stopForegroundCompat()
                stopSelf()
                return
            }
            // Llegó un pedido justo mientras terminábamos: seguimos con otro worker.
            workerJob = serviceScope.launch { processQueue() }
        }
    }

    private suspend fun processRequest(request: DownloadRequest) {
        // N13: la descarga se muestra en el centro de tareas y se puede cancelar desde ahí.
        val task = TaskCenter.start(
            kind = TaskKind.DOWNLOAD,
            title = request.title?.takeIf { it.isNotBlank() }
                ?: getString(R.string.task_download_yt_title),
            detail = getString(R.string.task_state_running),
            canPause = false,
            onCancel = { currentDownloadJob?.cancel() }
        )
        activeTask = task
        val job = serviceScope.launch { runDownload(request, task) }
        currentDownloadJob = job
        job.join()
        if (currentDownloadJob === job) currentDownloadJob = null
        if (activeTask === task) activeTask = null
    }

    private suspend fun runDownload(request: DownloadRequest, task: TaskHandle) {
        try {
            val outputDir = getOutputDir()
            updateNotification(getString(R.string.yt_notif_starting), 0f)
            when (val outcome = downloadWithRetries(request, outputDir, task)) {
                is Outcome.Success -> {
                    val file = outcome.file
                    task.updateProgress(null, getString(R.string.yt_status_processing))
                    updateNotification(getString(R.string.yt_notif_processing), 1f)
                    processMetadataBestEffort(file, outcome)
                    val destination = YouTubeDownloadDestination.classify(
                        YouTubeDownloadPrefs.youtubeDownloadFolder
                    )
                    val hasCustomFolder = destination != YouTubeDownloadDestination.Kind.MEDIA_STORE
                    val keepOriginal = YouTubePublicationPolicy.keepOriginal(
                        Build.VERSION.SDK_INT,
                        hasCustomFolder
                    )
                    val indexed = when (destination) {
                        YouTubeDownloadDestination.Kind.SAF_TREE -> saveToSaf(
                            YouTubeDownloadPrefs.safDownloadFolder,
                            file,
                            outcome.mimeType
                        )
                        else -> scanBestEffort(file, outcome.mimeType, keepOriginal)
                    }
                    val publication = if (
                        destination == YouTubeDownloadDestination.Kind.SAF_TREE && !indexed
                    ) {
                        YouTubePublicationPolicy.Outcome(
                            completed = false,
                            savedToLibrary = false
                        )
                    } else {
                        YouTubePublicationPolicy.evaluate(
                            Build.VERSION.SDK_INT,
                            hasCustomFolder,
                            indexed
                        )
                    }
                    if (!publication.completed) {
                        failTaskAndNotify(
                            task,
                            YouTubeFailure(YouTubeFailureKind.STORAGE)
                        )
                    } else {
                        val doneText = getString(
                            if (publication.savedToLibrary) R.string.yt_notif_saved
                            else R.string.yt_notif_complete
                        )
                        task.complete(doneText)
                        updateNotification(doneText, 1f, ongoing = false)
                    }
                }
                is Outcome.Failure -> failTaskAndNotify(task, outcome.failure)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failTaskAndNotify(task, YouTubeRetryPolicy.classifyThrowable(e))
        } finally {
            if (task.isActive) task.fail(getString(R.string.task_interrupted))
        }
    }

    private suspend fun processMetadataBestEffort(file: File, outcome: Outcome.Success) {
        try {
            // Etiquetas/portada/letra son best-effort: si fallan, el audio descargado sirve igual.
            YouTubePostProcessor.process(
                file,
                this,
                outcome.title,
                outcome.artist,
                outcome.album,
                null,
                null,
                thumbnailUrl = outcome.thumbnailUrl
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }
    }

    private suspend fun scanBestEffort(
        file: File,
        mimeType: String,
        keepOriginal: Boolean
    ): Boolean {
        return try {
            // Si el usuario eligió una carpeta propia, el archivo se conserva y se escanea.
            // En Android 10+ con carpeta por defecto, se publica en MediaStore y se borra el temporal.
            YouTubeLibraryScanner.publish(this, file, mimeType, keepOriginal)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun saveToSaf(
        folderUri: Uri?,
        file: File,
        mimeType: String
    ): Boolean = withContext(Dispatchers.IO) {
        if (folderUri == null) return@withContext false
        val tree = DocumentFile.fromTreeUri(this@YouTubeDownloadService, folderUri)
            ?: return@withContext false
        val directory = tree.findFile("youtube_downloads")
            ?: tree.createDirectory("youtube_downloads")
            ?: return@withContext false
        val target = directory.findFile(file.name)
            ?: directory.createFile(mimeType, file.name)
            ?: return@withContext false
        val copied = contentResolver.openOutputStream(target.uri, "wt")?.use { output ->
            file.inputStream().use { input -> input.copyTo(output) }
            true
        } ?: false
        if (copied) {
            file.delete()
            true
        } else {
            runCatching { contentResolver.delete(target.uri, null, null) }
            false
        }
    }

    private fun failTaskAndNotify(task: TaskHandle, failure: YouTubeFailure) {
        val message = YouTubeErrorMessages.message(this, failure)
        task.fail(message)
        updateNotification(getString(R.string.yt_notif_error, message), 0f, ongoing = false)
    }

    private fun cancelActiveAndQueue() {
        synchronized(queueLock) { queue.clear() }
        activeTask?.takeIf { it.isActive }?.let { TaskCenter.cancel(it.id) }
        currentDownloadJob?.cancel()
        stopForegroundCompat(removeNotification = true)
        stopSelf()
    }

    // ------------------------------------------------------------ descarga

    private suspend fun downloadWithRetries(
        request: DownloadRequest,
        outputDir: File,
        task: TaskHandle
    ): Outcome {
        var attempt = 1
        while (true) {
            val outcome = try {
                downloadOnce(request, outputDir, task)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Outcome.Failure(YouTubeRetryPolicy.classifyThrowable(e))
            }
            if (outcome is Outcome.Success) return outcome
            val failure = (outcome as Outcome.Failure).failure
            if (!YouTubeRetryPolicy.shouldRetry(failure, attempt)) return outcome
            val retryText = getString(
                R.string.yt_status_retrying,
                attempt,
                YouTubeRetryPolicy.MAX_ATTEMPTS - 1
            )
            task.updateProgress(null, retryText)
            updateNotification(retryText, 0f)
            delay(YouTubeRetryPolicy.delayMillisForAttempt(attempt))
            attempt++
        }
    }

    /**
     * Descarga el stream de audio de YouTube vía NewPipe + HTTP directo, a un archivo `.part`
     * que sólo se publica cuando la descarga terminó completa.
     */
    private suspend fun downloadOnce(
        request: DownloadRequest,
        outputDir: File,
        task: TaskHandle
    ): Outcome = withContext(Dispatchers.IO) {
        ensureNewPipeInitialized()
        val info = StreamInfo.getInfo(ServiceList.YouTube, request.url)

        val title = info.name?.takeIf { it.isNotBlank() }
            ?: request.title?.takeIf { it.isNotBlank() }
            ?: getString(R.string.yt_unknown_title)
        val artist = info.uploaderName?.takeIf { it.isNotBlank() } ?: request.artist.orEmpty()
        val thumbnailUrl = info.thumbnails.firstOrNull()?.url
            ?.takeIf { it.isNotBlank() } ?: request.thumbnailUrl
        val durationMs = info.duration

        // Preferimos streams progresivos (descarga directa de archivo).
        val progressive =
            info.audioStreams.filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val candidates = if (progressive.isNotEmpty()) progressive else info.audioStreams
        val stream = selectAudioStream(candidates, request.quality)
            ?: candidates.firstOrNull()
            ?: return@withContext Outcome.Failure(YouTubeFailure(YouTubeFailureKind.NO_STREAM))

        val streamUrl = stream.url
        if (streamUrl.isNullOrBlank()) {
            return@withContext Outcome.Failure(YouTubeFailure(YouTubeFailureKind.NO_STREAM))
        }

        val suffix = stream.format?.suffix?.takeIf { it.isNotBlank() } ?: "m4a"
        outputDir.mkdirs()
        val target = YouTubeFileNames.uniqueFile(
            outputDir,
            YouTubeFileNames.sanitize(title),
            suffix
        )
        val part = YouTubeFileNames.partFile(target)
        if (part.exists()) part.delete()

        try {
            val response = httpClient
                .newCall(Request.Builder().url(streamUrl).build())
                .execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    val kind = YouTubeRetryPolicy.classifyHttp(resp.code)
                    return@withContext Outcome.Failure(
                        YouTubeFailure(kind, httpCode = resp.code)
                    )
                }
                val body = resp.body ?: return@withContext Outcome.Failure(
                    YouTubeFailure(YouTubeFailureKind.NETWORK, "Respuesta sin cuerpo")
                )
                val declaredBytes = body.contentLength()
                var downloaded = 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    FileOutputStream(part).use { output ->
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
                                        R.string.yt_notif_downloading,
                                        percent
                                    )
                                    task.updateProgress(fraction, detail)
                                    updateNotification(detail, fraction)
                                }
                            }
                        }
                    }
                }
                if (downloaded <= 0L) {
                    part.delete()
                    return@withContext Outcome.Failure(
                        YouTubeFailure(YouTubeFailureKind.NETWORK, "Descarga vacía")
                    )
                }
                if (declaredBytes > 0 && downloaded < declaredBytes) {
                    part.delete()
                    return@withContext Outcome.Failure(
                        YouTubeFailure(YouTubeFailureKind.NETWORK, "Descarga incompleta")
                    )
                }
            }
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            Outcome.Success(
                file = target,
                title = title,
                artist = artist,
                album = null,
                durationMs = durationMs,
                mimeType = YouTubeFileNames.mimeTypeForSuffix(suffix),
                thumbnailUrl = thumbnailUrl
            )
        } catch (e: CancellationException) {
            part.delete()
            throw e
        } catch (e: IOException) {
            part.delete()
            target.delete()
            Outcome.Failure(YouTubeRetryPolicy.classifyThrowable(e))
        } catch (e: Exception) {
            part.delete()
            target.delete()
            throw e
        }
    }

    /**
     * Selecciona el [AudioStream] más adecuado según la calidad pedida.
     * - BEST: el de mayor bitrate promedio.
     * - HIGH: bitrate >= 256 kbps.
     * - MEDIUM: bitrate >= 128 kbps.
     * - LOW: bitrate <= 128 kbps.
     * - OPUS: formato Opus nativo.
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

    private fun parseRequests(intent: Intent?): List<DownloadRequest> {
        val qualityName = intent?.getStringExtra(EXTRA_QUALITY) ?: AudioQuality.MEDIUM.name
        val quality = AudioQuality.values().firstOrNull { it.name == qualityName }
            ?: AudioQuality.MEDIUM
        val urls = intent?.getStringArrayExtra(EXTRA_URLS).orEmpty()
        if (urls.isNotEmpty()) {
            val titles = intent?.getStringArrayExtra(EXTRA_TITLES).orEmpty()
            val artists = intent?.getStringArrayExtra(EXTRA_ARTISTS).orEmpty()
            val thumbnails = intent?.getStringArrayExtra(EXTRA_THUMBNAILS).orEmpty()
            return urls.mapIndexedNotNull { index, rawUrl ->
                val videoId = YouTubeInputParser.extractVideoId(rawUrl) ?: return@mapIndexedNotNull null
                DownloadRequest(
                    url = YouTubeInputParser.watchUrl(videoId),
                    quality = quality,
                    title = titles.getOrNull(index),
                    artist = artists.getOrNull(index),
                    thumbnailUrl = thumbnails.getOrNull(index)?.takeIf { it.isNotBlank() }
                )
            }
        }
        val url = intent?.getStringExtra(EXTRA_URL)?.trim().orEmpty()
        val videoId = YouTubeInputParser.extractVideoId(url) ?: return emptyList()
        return listOf(
            DownloadRequest(
                url = YouTubeInputParser.watchUrl(videoId),
                quality = quality,
                title = intent?.getStringExtra(EXTRA_TITLE),
                artist = intent?.getStringExtra(EXTRA_ARTIST),
                thumbnailUrl = intent?.getStringExtra(EXTRA_THUMBNAIL)
            )
        )
    }

    /**
     * Directorio de destino:
     * - carpeta configurada por el usuario, si existe;
     * - Android 10+ por defecto: caché privada (luego se publica en MediaStore y se borra);
     * - API < 29: externalMediaDirs o filesDir.
     */
    private fun getOutputDir(): File {
        val folder = YouTubeDownloadPrefs.youtubeDownloadFolder
        return when (YouTubeDownloadDestination.classify(folder)) {
            YouTubeDownloadDestination.Kind.SAF_TREE ->
                File(cacheDir, "youtube_downloads").apply { mkdirs() }
            YouTubeDownloadDestination.Kind.LEGACY_PATH ->
                File(requireNotNull(folder), "youtube_downloads").apply { mkdirs() }
            YouTubeDownloadDestination.Kind.MEDIA_STORE -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    File(cacheDir, "youtube_downloads").apply { mkdirs() }
                } else {
                    val external = externalMediaDirs.firstOrNull()
                    val base = external ?: filesDir
                    File(base, "youtube_downloads").apply { mkdirs() }
                }
            }
        }
    }

    // ------------------------------------------------------- notificaciones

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

    private fun buildNotification(
        text: String,
        progress: Float,
        ongoing: Boolean = true
    ): NotificationCompat.Builder {
        val cancelIntent = Intent(this, YouTubeDownloadService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPendingIntent = PendingIntent.getService(
            this,
            0,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            1,
            YouTubeDownloadActivity.intent(this),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.yt_notif_title))
            .setContentText(text)
            .setContentIntent(contentPendingIntent)
            .setProgress(100, (progress * 100).toInt().coerceIn(0, 100), false)
            .setOngoing(ongoing)
            .setOnlyAlertOnce(true)
        if (ongoing) {
            builder.addAction(0, getString(R.string.yt_notif_cancel), cancelPendingIntent)
        }
        return builder
    }

    private fun updateNotification(text: String, progress: Float, ongoing: Boolean = true) {
        if (!notificationManager.areNotificationsEnabled()) return
        try {
            notificationManager.notify(
                NOTIFICATION_ID,
                buildNotification(text, progress, ongoing).build()
            )
        } catch (_: SecurityException) {
        }
    }

    private fun startForegroundWithType(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat(removeNotification: Boolean = false) {
        ServiceCompat.stopForeground(
            this,
            if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE
            else ServiceCompat.STOP_FOREGROUND_DETACH
        )
    }

    companion object {
        const val ACTION_ENQUEUE = "code.name.monkey.retromusic.youtube.action.ENQUEUE"
        const val ACTION_CANCEL = "code.name.monkey.retromusic.youtube.action.CANCEL"
        const val EXTRA_URL = "url"
        const val EXTRA_URLS = "urls"
        const val EXTRA_QUALITY = "quality"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TITLES = "titles"
        const val EXTRA_ARTIST = "artist"
        const val EXTRA_ARTISTS = "artists"
        const val EXTRA_THUMBNAIL = "thumbnail"
        const val EXTRA_THUMBNAILS = "thumbnails"
    }
}
