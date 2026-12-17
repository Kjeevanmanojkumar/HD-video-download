package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.example.R

class DownloadForegroundService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val activeCount = intent?.getIntExtra(EXTRA_ACTIVE_COUNT, 1) ?: 1
        val speedText = intent?.getStringExtra(EXTRA_SPEED_TEXT) ?: "Downloading media..."
        if (intent?.action == ACTION_STOP) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification(this, activeCount, speedText))
        return START_NOT_STICKY
    }

    companion object {
        const val CHANNEL_ID = "uhd_downloads_channel"
        const val NOTIFICATION_ID = 4102
        const val EXTRA_ACTIVE_COUNT = "active_count"
        const val EXTRA_SPEED_TEXT = "speed_text"
        const val ACTION_STOP = "com.example.action.STOP_DOWNLOAD_SERVICE"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "Active Video Downloads",
                        NotificationManager.IMPORTANCE_LOW,
                    ).apply {
                        description = "Shows progress for active Universal HD Video Downloader tasks."
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }

        fun buildNotification(context: Context, activeCount: Int, speedText: String): Notification {
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("HD Video Pro ($activeCount active)")
                .setContentText(speedText)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .build()
        }

        fun updateOrStart(context: Context, activeCount: Int, speedText: String) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                putExtra(EXTRA_ACTIVE_COUNT, activeCount)
                putExtra(EXTRA_SPEED_TEXT, speedText)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, DownloadForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
