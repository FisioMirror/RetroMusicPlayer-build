package code.name.monkey.retromusic.service.tasks

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class TaskNotificationManager(context: Context) {
    private val appContext = context.applicationContext
    private val notifications = NotificationManagerCompat.from(appContext)

    init {
        createChannel()
    }

    fun showProgress(taskId: String, title: String, detail: String, progress: Int? = null, openClass: Class<*>? = null) {
        notify(taskId, title, detail, progress, true, openClass)
    }

    fun showResult(taskId: String, title: String, detail: String, openClass: Class<*>? = null) {
        notify(taskId, title, detail, null, false, openClass)
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            appContext.getString(code.name.monkey.retromusic.R.string.task_notification_channel),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = appContext.getString(code.name.monkey.retromusic.R.string.task_notification_channel_description)
            setShowBadge(false)
        }
        appContext.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    private fun notify(
        taskId: String,
        title: String,
        detail: String,
        progress: Int?,
        ongoing: Boolean,
        openClass: Class<*>?
    ) {
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(code.name.monkey.retromusic.R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(detail)
            .setStyle(NotificationCompat.BigTextStyle().bigText(detail))
            .setOngoing(ongoing)
            .setAutoCancel(!ongoing)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (openClass != null) {
            val intent = Intent(appContext, openClass)
            val pendingIntent = PendingIntent.getActivity(
                appContext,
                taskId.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setContentIntent(pendingIntent)
        }
        if (ongoing) {
            if (progress == null) builder.setProgress(0, 0, true)
            else builder.setProgress(100, progress.coerceIn(0, 100), false)
        }
        try {
            notifications.notify(notificationId(taskId), builder.build())
        } catch (_: SecurityException) {
        }
    }

    private fun notificationId(taskId: String): Int = NOTIFICATION_ID_BASE + (taskId.hashCode() and 0xFFFF)

    private companion object {
        const val CHANNEL_ID = "app_background_tasks"
        const val NOTIFICATION_ID_BASE = 4_300
    }
}
