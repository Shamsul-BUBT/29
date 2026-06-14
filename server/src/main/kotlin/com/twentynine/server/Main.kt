package com.twentynine.server

import com.twentynine.core.ClientCommand
import com.twentynine.core.GameEngine
import com.twentynine.core.GameState
import com.twentynine.core.Protocol
import com.twentynine.core.RoundPhase
import com.twentynine.core.Seat
import com.twentynine.core.ServerEvent
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import io.ktor.websocket.send
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.util.UUID

fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0", module = Application::module).start(wait = true)
}

fun Application.module() {
    install(WebSockets)
    install(io.ktor.server.plugins.contentnegotiation.ContentNegotiation) {
        json(Protocol.json)
    }

    val registry = RoomRegistry()

    routing {
        get("/") {
            call.respondText("Twenty-Nine multiplayer server is running")
        }

        webSocket("/ws") {
            try {
                val firstFrame = incoming.receiveCatching().getOrNull()
                if (firstFrame == null || firstFrame !is Frame.Text) {
                    send(Protocol.json.encodeToString(ServerEvent.ErrorMessage("Expected an initial command")))
                    return@webSocket
                }

                val initialCommand = Protocol.json.decodeFromString(ClientCommand.serializer(), firstFrame.readText())

                val room = when (initialCommand) {
                    is ClientCommand.CreateRoom -> registry.createRoom(initialCommand.playerName)
                    is ClientCommand.JoinRoom -> registry.joinRoom(initialCommand.roomCode, initialCommand.playerName)
                    else -> {
                        send(Protocol.json.encodeToString(ServerEvent.ErrorMessage("First command must create or join a room")))
                        return@webSocket
                    }
                }

                val session = RoomSession(this, room, initialCommand)
                session.run()
            } catch (e: Exception) {
                send(Protocol.json.encodeToString(ServerEvent.ErrorMessage("Error: ${e.message}")))
            }
        }
    }
}

private class RoomRegistry {
    private val rooms = mutableMapOf<String, Room>()
    private val mutex = Mutex()

    suspend fun createRoom(hostName: String): Room = mutex.withLock {
        val code = UUID.randomUUID().toString().take(8)
        val room = Room(code, hostName)
        rooms[code] = room
        room
    }

    suspend fun joinRoom(roomCode: String, playerName: String): Room = mutex.withLock {
        val room = rooms[roomCode] ?: error("Room $roomCode not found")
        room.setPendingJoiner(playerName)
        room
    }
}

private class Room(
    val code: String,
    private val hostName: String,
) {
    private val engine = GameEngine()
    private var state: GameState = engine.newRound()
    private val connections = mutableMapOf<Seat, RoomSession>()
    private var pendingJoinerName: String? = null

    fun hasSpace(): Boolean = connections.size < 4

    fun setPendingJoiner(playerName: String) {
        pendingJoinerName = playerName
    }

    fun attach(session: RoomSession): Seat {
        val seat = Seat.entries.first { it !in connections.keys }
        connections[seat] = session
        return seat
    }

    suspend fun broadcast(event: ServerEvent) {
        connections.values.forEach { it.send(event) }
    }

    fun snapshotFor(seat: Seat): ServerEvent.Snapshot {
        return ServerEvent.Snapshot(
            engine.snapshot(state).copy(
                hand = state.visibleHand(seat),
                message = "${seat.name} joined room $code"
            )
        )
    }

    suspend fun handle(seat: Seat, command: ClientCommand) {
        when (command) {
            is ClientCommand.PlaceBid -> engine.placeBid(state, seat, command.amount)
            ClientCommand.PassBid -> engine.passBid(state, seat)
            is ClientCommand.DeclarePair -> engine.declarePair(state, seat)
            is ClientCommand.PlayCard -> engine.playCard(state, seat, command.card, command.exposeTrump)
            is ClientCommand.SelectTrump -> engine.selectTrump(state, seat, command.suit, command.hiddenTrump)
            is ClientCommand.JoinRoom,
            is ClientCommand.CreateRoom,
            is ClientCommand.StartLocalGame -> Unit
        }
        broadcastSnapshots()
    }

    private suspend fun broadcastSnapshots() {
        connections.forEach { (seat, session) ->
            session.send(
                ServerEvent.Snapshot(
                    engine.snapshot(state).copy(
                        hand = state.visibleHand(seat)
                    )
                )
            )
        }
    }
}

private class RoomSession(
    private val socket: io.ktor.server.websocket.WebSocketServerSession,
    private val room: Room,
) {
    suspend fun run() {
        val seat = room.attach(this)
        send(ServerEvent.Joined(room.code, seat, room.snapshotFor(seat).snapshot))

        try {
            for (frame in socket.incoming) {
                if (frame is Frame.Text) {
                    val command = Protocol.json.decodeFromString(ClientCommand.serializer(), frame.readText())
                    room.handle(seat, command)
                }
            }
        } catch (e: Exception) {
            send(ServerEvent.ErrorMessage("Error: ${e.message}"))
        }
    }

    suspend fun send(event: ServerEvent) {
        try {
            socket.send(Protocol.json.encodeToString(ServerEvent.serializer(), event))
        } catch (e: Exception) {
            // Socket closed
        }
    }
}
