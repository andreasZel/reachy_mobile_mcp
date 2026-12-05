package io.github.andreaszel.reachymobile.server

import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.origin
import io.ktor.server.routing.routing
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.close
import java.util.concurrent.atomic.AtomicReference
import kotlin.time.Duration.Companion.seconds

// WebSocket server for a single robot client
class RobotServer(private val port: Int, private val handler: RobotHandler, private val log: (String) -> Unit, private val onRobotChanged: (IdleFrameSource?) -> Unit = {}) {
    private val active = AtomicReference<RobotConnection?>(null)

    private val engine = embeddedServer(CIO, port = port, host = "0.0.0.0") {
        install(WebSockets) {
            pingPeriod = 15.seconds
            timeout = 30.seconds
            maxFrameSize = MAX_FRAME_BYTES
        }
        routing {
            webSocket("/") { serve(this) }
        }
    }

    suspend fun start() {
        engine.startSuspend(wait = false)
        log("Listening on port $port")
    }

    // Blocking, call off the main thread
    fun stop() {
        engine.stop(gracePeriodMillis = 500, timeoutMillis = 2_000)
        log("Stopped")
    }

    private suspend fun serve(socket: DefaultWebSocketServerSession) {
        val remote = socket.call.request.origin.remoteAddress
        val connection = RobotConnection(socket, log)
        if (!active.compareAndSet(null, connection)) {
            log("Rejected $remote, a robot is already connected")
            socket.close(CloseReason(CloseReason.Codes.TRY_AGAIN_LATER, "Another robot is connected"))
            return
        }
        log("Robot connected from $remote")
        onRobotChanged(connection)
        try {
            connection.run(handler)
        } finally {
            active.set(null)
            onRobotChanged(null)
            log("Robot disconnected")
        }
    }

    companion object {
        const val MAX_FRAME_BYTES = 4L * 1024 * 1024
    }
}
