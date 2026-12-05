package io.github.andreaszel.reachymobile.mcp

import io.github.oshai.kotlinlogging.KLogger
import io.github.oshai.kotlinlogging.KotlinLogging
import io.modelcontextprotocol.kotlin.sdk.shared.AbstractClientTransport
import io.modelcontextprotocol.kotlin.sdk.shared.TransportSendOptions
import io.modelcontextprotocol.kotlin.sdk.types.JSONRPCMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.launch

// One end of an in-memory MCP link, client and server live in the app
class InProcessTransport private constructor(private val outgoing: SendChannel<JSONRPCMessage>, private val incoming: ReceiveChannel<JSONRPCMessage>) : AbstractClientTransport() {
    override val logger: KLogger = KotlinLogging.logger {}
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override suspend fun initialize() {
        scope.launch {
            for (message in incoming) {
                try {
                    _onMessage(message)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _onError(e)
                }
            }
            invokeOnCloseCallback()
        }
    }

    override suspend fun performSend(message: JSONRPCMessage, options: TransportSendOptions?) {
        outgoing.send(message)
    }

    override suspend fun closeResources() {
        outgoing.close()
        scope.cancel()
    }

    companion object {
        fun linkedPair(): Pair<InProcessTransport, InProcessTransport> {
            val toServer = Channel<JSONRPCMessage>(Channel.UNLIMITED)
            val toClient = Channel<JSONRPCMessage>(Channel.UNLIMITED)
            return InProcessTransport(toServer, toClient) to InProcessTransport(toClient, toServer)
        }
    }
}
