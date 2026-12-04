package io.github.andreaszel.reachymobile.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import io.github.andreaszel.reachymobile.MainActivity
import io.github.andreaszel.reachymobile.R
import io.github.andreaszel.reachymobile.settings.AppSettings

// Hosts the robot WebSocket server (added in #6)
class ServerService : LifecycleService() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val port = AppSettings.get(this).port.value
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(port), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        ServerStatus.update(ServerState.Running(port))
        return START_STICKY
    }

    override fun onDestroy() {
        ServerStatus.update(ServerState.Stopped)
        super.onDestroy()
    }

    private fun buildNotification(port: Int): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, getString(R.string.channel_server), NotificationManager.IMPORTANCE_LOW))
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID).setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.notification_running, port)).setContentIntent(openApp).setOngoing(true).build()
    }

    companion object {
        private const val CHANNEL_ID = "server"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "stop"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ServerService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ServerService::class.java).setAction(ACTION_STOP))
        }
    }
}
