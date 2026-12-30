/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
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
import code.name.monkey.retromusic.activities.DuplicateScanActivity
import code.name.monkey.retromusic.repository.DuplicateScanRepository
import code.name.monkey.retromusic.service.identify.FingerprintDecoder
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext

class DuplicateScanTaskManager(
    private val context: Context,
    private val repository: DuplicateScanRepository,
    private val taskCenter: TaskCenter
) {
    private val appContext = context.applicationContext
    private val running = AtomicBoolean(false)
    private val notifications = NotificationManagerCompat.from(appContext)

    fun start(
        threshold: Float = FingerprintDecoder.DEFAULT_HAMMING_THRESHOLD
    ): TaskHandle? {
        if (!running.compareAndSet(false, true)) return null
        return try {
            createNotificationChannel()
            showProgress(0, appContext.getString(R.string.duplicate_scan_background_started))
            val handle = taskCenter.start(
                kind = TaskKind.ANALYSIS,
                title = appContext.getString(R.string.duplicate_scan_background_title),
                detail = appContext.getString(R.string.duplicate_scan_background_started),
                canCancel = true,
                block = { task -> runScan(task, threshold) }
            )
            handle
        } catch (e: Exception) {
            running.set(false)
            throw e
        }
    }

    private suspend fun runScan(handle: TaskHandle, threshold: Float) {
        try {
            val result = repository.scan(
                threshold = threshold,
                progress = { processed, total ->
                    val fraction = if (total <= 0) 0f else processed.toFloat() / total.toFloat()
                    val detail = appContext.getString(
                        R.string.duplicate_scan_background_progress,
                        processed,
                        total
                    )
                    handle.updateProgress(fraction, detail)
                    showProgress((fraction * 100).toInt(), detail)
                },
                job = currentCoroutineContext()[kotlinx.coroutines.Job]
            )
            if (result.cancelled) throw CancellationException("Duplicate scan cancelled")
            val detail = appContext.getString(
                R.string.duplicate_scan_background_completed,
                result.groupsWithDuplicates
            )
            handle.complete(detail)
            showResult(detail, false)
        } catch (e: CancellationException) {
            showResult(appContext.getString(R.string.duplicate_scan_background_cancelled), false)
            throw e
        } catch (e: Exception) {
            val message = appContext.getString(R.string.duplicate_scan_background_error)
            handle.fail(message)
            showResult(message, false)
        } finally {
            running.set(false)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(R.string.duplicate_scan_background_title),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = appContext.getString(R.string.duplicate_scan_background_channel)
            setShowBadge(false)
        }
        appContext.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun showProgress(progress: Int, detail: String) {
        notify(
            appContext.getString(R.string.duplicate_scan_background_title),
            detail,
            progress,
            true
        )
    }

    private fun showResult(detail: String, ongoing: Boolean) {
        notify(appContext.getString(R.string.duplicate_scan_background_title), detail, null, ongoing)
    }

    private fun notify(title: String, detail: String, progress: Int?, ongoing: Boolean) {
        val openIntent = PendingIntent.getActivity(
            appContext,
            0,
            Intent(appContext, DuplicateScanActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setContentIntent(openIntent)
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (progress != null) builder.setProgress(100, progress, false)
        try {
            notifications.notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
        }
    }

    private companion object {
        const val CHANNEL_ID = "duplicate_scan_background"
        const val NOTIFICATION_ID = 4202
    }
}
