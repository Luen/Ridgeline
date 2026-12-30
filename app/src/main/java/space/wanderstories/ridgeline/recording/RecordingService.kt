package space.wanderstories.ridgeline.recording

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import space.wanderstories.ridgeline.R

/**
 * Keeps GPS available while a track is being recorded and Ridgeline is off screen.
 *
 * The track itself lives in RidgelineViewModel. Without this service, Android stops sending
 * locations as soon as the app leaves the screen.
 */
class RecordingService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val isPaused = intent?.getBooleanExtra(EXTRA_PAUSED, false) ?: false
        try {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(isPaused),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            )
        } catch (e: RuntimeException) {
            // For example, location permission was removed.
            Log.w(TAG, "Could not start recording service: ${e.javaClass.simpleName}")
            stopSelf()
        }
        // The track is held in memory, so there is nothing to resume if Android ends the process.
        return START_NOT_STICKY
    }

    private fun buildNotification(isPaused: Boolean): Notification {
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(getString(R.string.recording_channel_name))
                .build()
        )
        val openApp = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_recording)
            .setContentTitle(
                getString(if (isPaused) R.string.recording_paused_title else R.string.recording_title)
            )
            .setContentText(getString(R.string.recording_text))
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        private const val TAG = "RecordingService"
        private const val CHANNEL_ID = "track_recording"
        private const val NOTIFICATION_ID = 1
        private const val EXTRA_PAUSED = "paused"

        /** Starts the service, or updates its notification. Call only while the app is on screen. */
        fun start(context: Context, isPaused: Boolean) {
            ContextCompat.startForegroundService(
                context,
                Intent(context, RecordingService::class.java).putExtra(EXTRA_PAUSED, isPaused)
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, RecordingService::class.java))
        }
    }
}
