package code.name.monkey.retromusic.youtube

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import code.name.monkey.retromusic.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Servicio de descarga de YouTube con Foreground Service.
 *
 * Mantiene la descarga activa incluso si la app pasa a segundo plano.
 * Notificación de progreso para que el usuario vea el estado.
 */
class YouTubeDownloadService : Service() {

    private val scope = CoroutineScope(Job() + Dispatchers.Default)
    private var currentJob: kotlinx.coroutines.Job? = null

    private val notificationManager: NotificationManagerCompat by lazy {
        NotificationManagerCompat.from(this)
    }

    private val channelId = "youtube_download"

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "Descargas de YouTube",
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = "Progreso de descargas de YouTube" }
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
    }

    override fun onStartCommand(intent: Intent, flags: Int, startId: Int): Int {
        val url = intent.getStringExtra("url") ?: return START_NOT_STICKY
        val qualityName = intent.getStringExtra("quality") ?: "MEDIUM"
        val quality = AudioQuality.values().firstOrNull { it.name == qualityName } ?: AudioQuality.MEDIUM

        startForeground(1, buildNotification("Iniciando…", 0f).build())

        currentJob?.cancel()
        currentJob = scope.launch {
            try {
                val outputDir = getOutputDir()
                val executor = YtDlpExecutor(this@YouTubeDownloadService)
                val result = executor.download(url, quality, outputDir)

                if (result.success) {
                    updateNotification("Descarga completa", 1f)
                    YouTubePostProcessor.process(
                        result.outputFile ?: return@launch,
                        this@YouTubeDownloadService,
                        result.title ?: "Descarga de YouTube",
                        result.artist ?: "",
                        result.album,
                        null, // year
                        null  // genre
                    )
                } else {
                    updateNotification("Error: ${result.errorMessage ?: "Error desconocido"}", 0f)
                }
            } catch (e: Exception) {
                updateNotification("Error: ${e.message ?: "Error desconocido"}", 0f)
            }
            stopForeground(true)
            stopSelf()
        }

        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent): IBinder? = null

    private fun getOutputDir(): java.io.File {
        val folder = YouTubeDownloadPrefs.youtubeDownloadFolder
        return if (folder.isNullOrBlank()) {
            java.io.File(externalMediaDirs.firstOrNull() ?: filesDir, "youtube_downloads")
        } else {
            java.io.File(folder)
        }.apply { mkdirs() }
    }

    private fun buildNotification(text: String, progress: Float): NotificationCompat.Builder {
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Descarga de YouTube")
            .setContentText(text)
            .setProgress(100, (progress * 100).toInt(), false)
            .setOngoing(true)
    }

    private fun updateNotification(text: String, progress: Float) {
        notificationManager.notify(1, buildNotification(text, progress).build())
    }

    override fun onDestroy() {
        currentJob?.cancel()
        super.onDestroy()
    }
}
