package code.name.monkey.retromusic.service.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.LibraryHealthActivity
import code.name.monkey.retromusic.repository.SongRepository
import code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class LibraryHealthTaskManager(
    context: Context,
    private val songRepository: SongRepository,
    private val taskCenter: TaskCenter
) {
    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)
    private val notifications = NotificationManagerCompat.from(appContext)
    private val _report = MutableStateFlow<LibraryHealthAnalyzer.HealthReport?>(null)
    private val _error = MutableStateFlow<String?>(null)
    private val _interrupted = MutableStateFlow(false)
    val report: StateFlow<LibraryHealthAnalyzer.HealthReport?> = _report.asStateFlow()
    val error: StateFlow<String?> = _error.asStateFlow()
    val interrupted: StateFlow<Boolean> = _interrupted.asStateFlow()

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    init {
        scope.launch {
            taskCenter.taskFlow.collect {
                _interrupted.value = taskCenter.hasInterrupted(TaskKind.LIBRARY_HEALTH)
            }
        }
    }

    private val stateLock = Any()
    private var activeHandle: TaskHandle? = null
    private var generation = 0L

    fun start(): TaskHandle? = synchronized(stateLock) {
        if (!running.compareAndSet(false, true)) return@synchronized null
        val taskGeneration = ++generation
        try {
            _report.value = null
            _error.value = null
            _interrupted.value = false
            createNotificationChannel()
            val detail = appContext.getString(R.string.library_health_background_started)
            showProgress(detail)
            val handle = taskCenter.start(
                kind = TaskKind.LIBRARY_HEALTH,
                title = appContext.getString(R.string.library_health_background_title),
                detail = detail,
                canCancel = true,
                onCancel = {
                    synchronized(stateLock) {
                        if (generation == taskGeneration) {
                            generation++
                            running.set(false)
                            activeHandle = null
                            val detail = appContext.getString(R.string.library_health_background_cancelled)
                            _error.value = detail
                            showResult(detail)
                        }
                    }
                },
                block = { task -> runScan(task, taskGeneration) }
            )
            activeHandle = handle
            handle
        } catch (e: Exception) {
            if (generation == taskGeneration) {
                running.set(false)
                activeHandle = null
            }
            throw e
        }
    }

    fun cancel() {
        val handle = synchronized(stateLock) { activeHandle }
        handle?.cancel()
    }

    private suspend fun runScan(handle: TaskHandle, taskGeneration: Long) {
        try {
            val songs = withContext(Dispatchers.IO) { songRepository.songs() }
            if (!isCurrent(taskGeneration)) return
            val result = LibraryHealthAnalyzer.analyzeLibrary(
                context = appContext,
                songs = songs
            ) { done, total ->
                if (!isCurrent(taskGeneration)) return@analyzeLibrary
                val fraction = if (total <= 0) 0f else done.toFloat() / total.toFloat()
                val detail = appContext.getString(
                    R.string.library_health_background_progress,
                    done,
                    total
                )
                handle.updateProgress(fraction, detail)
                showProgress(detail, (fraction * 100).toInt())
            }
            if (!isCurrent(taskGeneration)) return
            _report.value = result
            val detail = appContext.getString(
                R.string.library_health_background_completed,
                result.totalSongs,
                result.issues.size
            )
            handle.complete(detail)
            showResult(detail)
        } catch (e: CancellationException) {
            if (isCurrent(taskGeneration)) {
                val detail = appContext.getString(R.string.library_health_background_cancelled)
                _error.value = detail
                showResult(detail)
            }
            throw e
        } catch (e: Exception) {
            if (isCurrent(taskGeneration)) {
                val detail = appContext.getString(R.string.library_health_analysis_error)
                _error.value = detail
                handle.fail(detail)
                showResult(detail)
            }
        } finally {
            synchronized(stateLock) {
                if (generation == taskGeneration) {
                    running.set(false)
                    if (activeHandle?.id == handle.id) activeHandle = null
                }
            }
        }
    }

    private fun isCurrent(taskGeneration: Long): Boolean = synchronized(stateLock) {
        generation == taskGeneration
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.library_health_background_title),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = appContext.getString(R.string.library_health_background_channel)
            setShowBadge(false)
        }
        appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun showProgress(detail: String, progress: Int? = null) {
        notify(detail, progress, true)
    }

    private fun showResult(detail: String) {
        notify(detail, null, false)
    }

    private fun notify(detail: String, progress: Int?, ongoing: Boolean) {
        val openIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, LibraryHealthActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(
            appContext,
            CHANNEL_ID
        )
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(appContext.getString(R.string.library_health_background_title))
            .setContentText(detail)
            .setContentIntent(openIntent)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (ongoing) {
            if (progress == null) builder.setProgress(0, 0, true)
            else builder.setProgress(100, progress, false)
        }
        try {
            notifications.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val CHANNEL_ID = "library_health_background"
        const val NOTIFICATION_ID = 4203
    }
}
