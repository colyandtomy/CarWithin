package com.example.carwithin.core.platform.system

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import com.example.carwithin.core.session.port.ForegroundSession

/** Foreground-service notification shell; wording/channel/id match the verified service. */
class SessionNotifier(
    private val service: Service,
    private val activityClass: Class<*>,
) : ForegroundSession {
    private var foreground = false

    init {
        createChannel()
    }

    fun createChannel() {
        val notifications = service.getSystemService(NotificationManager::class.java) ?: return
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "投屏会话", NotificationManager.IMPORTANCE_LOW)
        )
    }

    override fun ensureRunning() {
        if (foreground) return
        service.startService(Intent(service, service.javaClass))
        val open = PendingIntent.getActivity(
            service,
            0,
            Intent(service, activityClass),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            service,
            0,
            Intent(service, service.javaClass).setAction(STOP_ACTION),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = Notification.Builder(service, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_slideshow)
            .setContentTitle("CarWithin")
            .setContentText("车联会话运行中")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .build()
        service.startForeground(1, notification)
        foreground = true
    }

    override fun releaseIfIdle() {
        if (!foreground) return
        foreground = false
        service.stopForeground(Service.STOP_FOREGROUND_REMOVE)
        service.stopSelf()
    }

    companion object {
        const val CHANNEL = "projection"
        const val STOP_ACTION = "com.example.carwithin.STOP_PROJECTION"
    }
}
