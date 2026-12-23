package ir.pixelstudio.app.render

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import ir.pixelstudio.app.PixelStudioApp
import ir.pixelstudio.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Foreground service that keeps an export alive while the app is in the background.
 * Shows progress in a notification with a Cancel action. All work stays in [ExportManager];
 * this service only owns the foreground notification and the cancel action.
 */
class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            (application as? PixelStudioApp)?.exportManager?.cancel()
            return START_NOT_STICKY
        }
        val notification = buildNotification("در حال آماده‌سازی خروجی…", indeterminate = true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        observeJob?.cancel()
        observeJob = scope.launch {
            val manager = (application as? PixelStudioApp)?.exportManager ?: return@launch
            manager.state.collectLatest { state ->
                when (state) {
                    is ExportState.Idle, is ExportState.Done, is ExportState.Failed, is ExportState.Cancelled -> {
                        stopForegroundCompat()
                        stopSelf()
                    }
                    is ExportState.Preparing -> updateNotification(state.message, indeterminate = true)
                    is ExportState.Running -> updateNotification("ساخت ویدیو… ${state.percent}٪ (${state.frame} از ${state.total})", indeterminate = false, percent = state.percent)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        observeJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "ساخت ویدیو",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "پیشرفت ساخت ویدیو در پس‌زمینه"
                    setShowBadge(false)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    private fun buildNotification(text: String, indeterminate: Boolean, percent: Int = 0): Notification {
        val cancelIntent = Intent(this, ExportService::class.java).setAction(ACTION_CANCEL)
        val cancelPending = PendingIntent.getService(
            this,
            1,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        builder
            .setSmallIcon(R.drawable.ic_export_notification)
            .setContentTitle("Pixel Studio")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(
                android.R.drawable.ic_menu_close_clear_cancel,
                "لغو",
                cancelPending,
            )
        if (indeterminate) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, percent.coerceIn(0, 100), false)
        }
        return builder.build()
    }

    private fun updateNotification(text: String, indeterminate: Boolean, percent: Int = 0) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        try {
            manager.notify(NOTIFICATION_ID, buildNotification(text, indeterminate, percent))
        } catch (_: SecurityException) {
            // Notification permission can be denied on Android 13+; the export still runs.
        }
    }

    private fun stopForegroundCompat() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
    }

    companion object {
        const val ACTION_CANCEL = "ir.pixelstudio.app.action.CANCEL_EXPORT"
        private const val CHANNEL_ID = "pixel_studio_export"
        private const val NOTIFICATION_ID = 4101

        fun start(context: Context) {
            val intent = Intent(context, ExportService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, ExportService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
