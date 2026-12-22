package io.github.andreaszel.reachymobile.server

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import io.github.andreaszel.reachymobile.MainActivity
import io.github.andreaszel.reachymobile.R
import io.github.andreaszel.reachymobile.command.CommandHandler
import io.github.andreaszel.reachymobile.command.CommandLog
import io.github.andreaszel.reachymobile.evaluation.LatencyLog
import io.github.andreaszel.reachymobile.mcp.McpHost
import io.github.andreaszel.reachymobile.mood.MoodHost
import io.github.andreaszel.reachymobile.router.CommandExecutor
import io.github.andreaszel.reachymobile.router.LayaHost
import io.github.andreaszel.reachymobile.settings.AppSettings
import io.github.andreaszel.reachymobile.stt.CommandTranscriber
import io.github.andreaszel.reachymobile.stt.PcmRecognizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import kotlin.concurrent.thread

// Hosts the robot WebSocket server
class ServerService : LifecycleService() {
    private var server: RobotServer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val port = AppSettings.get(this).port.value
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(port), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE)
        if (server == null) startServer(port)
        return START_STICKY
    }

    override fun onDestroy() {
        server?.let { thread(name = "robot-server-stop") { it.stop() } }
        server = null
        ServerStatus.updateRobot(null)
        if (ServerStatus.state.value !is ServerState.Failed) ServerStatus.update(ServerState.Stopped)
        super.onDestroy()
    }

    private fun startServer(port: Int) {
        val log: (String) -> Unit = { Log.i(TAG, it) }
        val router = LayaHost.router(this)
        lifecycleScope.launch(Dispatchers.Default) { LayaHost.preload(this@ServerService) }
        val handler = CommandHandler(CommandTranscriber(PcmRecognizer(this, onDevice = false, log = log), router), CommandExecutor(router, McpHost.get(this)::client, MoodHost.source(this)::mood, log), McpHost.noteTaker(this), CommandLog::add, LatencyLog(File(getExternalFilesDir(null), LATENCY_FILE))::append, log)
        val robotServer = RobotServer(port, handler, log) { robot -> ServerStatus.updateRobot(robot); ServerStatus.update(ServerState.Running(port, robot != null)) }
        server = robotServer
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                robotServer.start()
                ServerStatus.update(ServerState.Running(port))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Server failed to start on port $port", e)
                ServerStatus.update(ServerState.Failed("Port $port: ${e.message ?: e::class.simpleName}"))
                stopSelf()
            }
        }
    }

    private fun buildNotification(port: Int): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, getString(R.string.channel_server), NotificationManager.IMPORTANCE_LOW))
        val openApp = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL_ID).setSmallIcon(R.drawable.ic_launcher_foreground).setContentTitle(getString(R.string.app_name)).setContentText(getString(R.string.notification_running, port)).setContentIntent(openApp).setOngoing(true).build()
    }

    companion object {
        const val TAG = "RobotServer"
        private const val CHANNEL_ID = "server"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "stop"
        private const val LATENCY_FILE = "evaluation/latency.csv"

        fun start(context: Context) {
            context.startForegroundService(Intent(context, ServerService::class.java))
        }

        fun stop(context: Context) {
            context.startService(Intent(context, ServerService::class.java).setAction(ACTION_STOP))
        }
    }
}
