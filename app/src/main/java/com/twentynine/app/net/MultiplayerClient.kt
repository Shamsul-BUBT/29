package com.twentynine.app.net

import com.twentynine.core.ClientCommand
import com.twentynine.core.Protocol
import com.twentynine.core.ServerEvent
import io.ktor.client.HttpClient
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.serialization.encodeToString
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession

class MultiplayerClient {
    private val client = HttpClient {
        install(WebSockets)
        install(ContentNegotiation) {
            json(Protocol.json)
        }
    }

    private val _events = MutableSharedFlow<ServerEvent>(extraBufferCapacity = 32)
    val events = _events.asSharedFlow()
    private var session: DefaultClientWebSocketSession? = null

    suspend fun connect(serverUrl: String, command: ClientCommand, onEvent: (ServerEvent) -> Unit) {
        client.webSocket(urlString = "$serverUrl/ws") {
            session = this
            send(Frame.Text(Protocol.json.encodeToString(ClientCommand.serializer(), command)))
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    val event = Protocol.json.decodeFromString(ServerEvent.serializer(), frame.readText())
                    _events.tryEmit(event)
                    onEvent(event)
                }
            }
        }
    }

    suspend fun send(command: ClientCommand) {
        session?.send(Frame.Text(Protocol.json.encodeToString(ClientCommand.serializer(), command)))
    }

    suspend fun close() {
        session?.close()
        client.close()
    }
}
