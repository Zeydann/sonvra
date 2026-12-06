package app.sonvra.core.data.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.ForegroundInfo
import app.sonvra.core.data.R
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The one notification a download run shows. It is `dataSync` foreground work,
 * so Android 14 needs the type declared and the matching permission, and
 * Android 15 counts every second against a 6 hour daily quota.
 *
 * The two actions are broadcasts rather than direct calls, because a
 * notification cannot hold a suspend function: [DownloadActionReceiver] turns
 * them into repository writes.
 */
@Singleton
class DownloadNotifications @Inject constructor(
    @ApplicationContext private val context: Context,
) {

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.download_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = context.getString(R.string.download_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun foreground(progress: BatchProgress): ForegroundInfo =
        ForegroundInfo(NOTIFICATION_ID, build(progress), FOREGROUND_TYPE)

    private fun build(progress: BatchProgress): Notification {
        val known = progress.total > 0
        val text = if (known) {
            context.getString(
                R.string.download_notification_progress,
                progress.finished,
                progress.total,
            )
        } else {
            context.getString(R.string.download_notification_preparing)
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download_notification)
            .setContentTitle(context.getString(R.string.download_notification_title))
            .setContentText(text)
            .setProgress(
                if (known) progress.total else 0,
                if (known) progress.finished else 0,
                !known,
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(
                0,
                context.getString(R.string.download_notification_pause),
                action(DownloadActionReceiver.ACTION_PAUSE, REQUEST_PAUSE),
            )
            .addAction(
                0,
                context.getString(R.string.download_notification_cancel),
                action(DownloadActionReceiver.ACTION_CANCEL, REQUEST_CANCEL),
            )

        openApp()?.let(builder::setContentIntent)
        return builder.build()
    }

    private fun action(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(context, DownloadActionReceiver::class.java).setAction(action)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** Tapping the notification opens the app; the Downloads tab is one tap on. */
    private fun openApp(): PendingIntent? = context.packageManager
        .getLaunchIntentForPackage(context.packageName)
        ?.let { intent ->
            PendingIntent.getActivity(
                context,
                REQUEST_OPEN,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

    private companion object {
        const val CHANNEL_ID = "downloads"
        const val NOTIFICATION_ID = 4101
        const val REQUEST_PAUSE = 20
        const val REQUEST_CANCEL = 21
        const val REQUEST_OPEN = 22

        /** `dataSync`, because these bytes are a background file transfer. */
        const val FOREGROUND_TYPE = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    }
}
