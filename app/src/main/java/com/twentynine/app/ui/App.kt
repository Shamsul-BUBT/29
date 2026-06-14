package com.twentynine.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.twentynine.app.net.MultiplayerClient
import com.twentynine.core.BotBrain
import com.twentynine.core.Card
import com.twentynine.core.ClientCommand
import com.twentynine.core.GameEngine
import com.twentynine.core.GameState
import com.twentynine.core.GameSnapshot
import com.twentynine.core.RoundPhase
import com.twentynine.core.Seat
import com.twentynine.core.Suit
import com.twentynine.core.ServerEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class ScreenMode { SETUP, LOCAL_GAME, MULTIPLAYER }

@Composable
fun TwentyNineApp() {
    TwentyNineTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            var screen by remember { mutableStateOf(ScreenMode.SETUP) }
            var playerName by remember { mutableStateOf("Player") }
            var serverUrl by remember { mutableStateOf("http://10.0.2.2:8080") }
            var roomCode by remember { mutableStateOf("") }
            var botCount by remember { mutableIntStateOf(3) }
            val engine = remember { GameEngine() }
            var gameState by remember { mutableStateOf(engine.newRound()) }
            var redrawTick by remember { mutableIntStateOf(0) }
            val multiplayerClient = remember { MultiplayerClient() }
            var multiplayerSeat by remember { mutableStateOf<Seat?>(null) }
            var multiplayerSnapshot by remember { mutableStateOf<GameSnapshot?>(null) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()

            LaunchedEffect(screen, gameState.phase, gameState.currentTurn) {
                if (screen != ScreenMode.LOCAL_GAME) return@LaunchedEffect
                while (gameState.phase in setOf(RoundPhase.BIDDING, RoundPhase.TRUMP_SELECTION, RoundPhase.FIRST_PHASE, RoundPhase.SECOND_PHASE)
                    && gameState.currentTurn != Seat.SOUTH
                    && gameState.phase != RoundPhase.ROUND_COMPLETE
                    && gameState.phase != RoundPhase.MATCH_COMPLETE
                ) {
                    delay(450)
                    advanceBotTurn(engine, gameState) { redrawTick++ }
                }
            }

            Scaffold { padding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFF08121F), Color(0xFF13263D), Color(0xFF0B101A))
                            )
                        )
                        .padding(padding)
                        .padding(16.dp)
                ) {
                    when (screen) {
                        ScreenMode.SETUP -> SetupScreen(
                            playerName = playerName,
                            onPlayerNameChange = { playerName = it },
                            serverUrl = serverUrl,
                            onServerUrlChange = { serverUrl = it },
                            roomCode = roomCode,
                            onRoomCodeChange = { roomCode = it },
                            botCount = botCount,
                            onBotCountChange = { botCount = it },
                            onStartLocal = {
                                gameState = engine.newRound()
                                screen = ScreenMode.LOCAL_GAME
                                redrawTick++
                            },
                            onCreateRoom = {
                                scope.launch {
                                    screen = ScreenMode.MULTIPLAYER
                                    multiplayerClient.connect(serverUrl, ClientCommand.CreateRoom(playerName)) { event ->
                                        when (event) {
                                            is ServerEvent.Joined -> {
                                                multiplayerSeat = event.seat
                                                multiplayerSnapshot = event.snapshot
                                            }

                                            is ServerEvent.Snapshot -> multiplayerSnapshot = event.snapshot
                                            is ServerEvent.ErrorMessage -> multiplayerSnapshot = (multiplayerSnapshot ?: engine.newRound().let { engine.snapshot(it) }).copy(message = event.message)
                                        }
                                    }
                                }
                            },
                            onJoinRoom = {
                                scope.launch {
                                    screen = ScreenMode.MULTIPLAYER
                                    multiplayerClient.connect(serverUrl, ClientCommand.JoinRoom(roomCode, playerName)) { event ->
                                        when (event) {
                                            is ServerEvent.Joined -> {
                                                multiplayerSeat = event.seat
                                                multiplayerSnapshot = event.snapshot
                                            }

                                            is ServerEvent.Snapshot -> multiplayerSnapshot = event.snapshot
                                            is ServerEvent.ErrorMessage -> multiplayerSnapshot = (multiplayerSnapshot ?: engine.newRound().let { engine.snapshot(it) }).copy(message = event.message)
                                        }
                                    }
                                }
                            }
                        )

                        ScreenMode.LOCAL_GAME -> LocalGameScreen(
                            gameState = gameState,
                            onReset = {
                                gameState = engine.newRound()
                                redrawTick++
                            },
                            onPass = {
                                engine.passBid(gameState, Seat.SOUTH)
                                redrawTick++
                            },
                            onBid = { amount ->
                                engine.placeBid(gameState, Seat.SOUTH, amount)
                                redrawTick++
                            },
                            onSelectTrump = { suit, card ->
                                engine.selectTrump(gameState, Seat.SOUTH, suit, card)
                                redrawTick++
                            },
                            onPlay = { card, expose ->
                                engine.playCard(gameState, Seat.SOUTH, card, expose)
                                redrawTick++
                            },
                            onDeclarePair = {
                                engine.declarePair(gameState, Seat.SOUTH)
                                redrawTick++
                            },
                            onBackToSetup = {
                                screen = ScreenMode.SETUP
                            }
                        )

                        ScreenMode.MULTIPLAYER -> MultiplayerGameScreen(
                            snapshot = multiplayerSnapshot,
                            seat = multiplayerSeat,
                            onSend = { command ->
                                scope.launch { multiplayerClient.send(command) }
                            },
                            onDisconnect = {
                                scope.launch { multiplayerClient.close() }
                                screen = ScreenMode.SETUP
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MultiplayerGameScreen(
    snapshot: GameSnapshot?,
    seat: Seat?,
    onSend: (ClientCommand) -> Unit,
    onDisconnect: () -> Unit,
) {
    val current = snapshot
    val hand = current?.hand.orEmpty().sortedWith(compareByDescending<Card> { it.suit.ordinal }.thenByDescending { it.rank.trickValue })

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("Multiplayer", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Seat: ${seat?.name ?: "..."}", color = Color(0xFFB8C6D9))
                Text(current?.message ?: "Connecting...", color = Color(0xFFB8C6D9))
            }
            FilledTonalButton(onClick = onDisconnect) { Text("Disconnect") }
        }

        if (current != null) {
            GameSnapshotCard(current)

            when (current.phase) {
                RoundPhase.BIDDING -> {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Bid", color = Color.White, fontWeight = FontWeight.Bold)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29).forEach { amount ->
                                    FilledTonalButton(onClick = { onSend(ClientCommand.PlaceBid(amount)) }) { Text(amount.toString()) }
                                }
                            }
                            Button(onClick = { onSend(ClientCommand.PassBid) }) { Text("Pass") }
                        }
                    }
                }

                RoundPhase.TRUMP_SELECTION -> {
                    if (seat == current.bidder) {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Choose trump", color = Color.White, fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Suit.ordered.forEach { suit ->
                                        val suitCards = hand.filter { it.suit == suit }
                                        if (suitCards.isNotEmpty()) {
                                            FilledTonalButton(onClick = {
                                                onSend(ClientCommand.SelectTrump(suit, suitCards.minBy { it.rank.trickValue }))
                                            }) { Text(suit.name) }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                RoundPhase.FIRST_PHASE, RoundPhase.SECOND_PHASE -> {
                    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Hand", color = Color.White, fontWeight = FontWeight.Bold)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(hand) { card ->
                                    Button(onClick = { onSend(ClientCommand.PlayCard(card)) }) { Text(card.toString()) }
                                }
                            }
                            if (seat == current.bidder && current.hiddenTrumpCard != null) {
                                Button(onClick = { onSend(ClientCommand.PlayCard(current.hiddenTrumpCard!!, exposeTrump = true)) }) {
                                    Text("Expose trump")
                                }
                            }
                            if (seat == current.bidder && current.pendingPairSeat == null) {
                                FilledTonalButton(onClick = { onSend(ClientCommand.DeclarePair) }) { Text("Declare pair") }
                            }
                        }
                    }
                }

                else -> Unit
            }
        }
    }
}

@Composable
private fun GameSnapshotCard(snapshot: GameSnapshot) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Phase: ${snapshot.phase}", color = Color.White, fontWeight = FontWeight.Bold)
            Text("Turn: ${snapshot.currentTurn}", color = Color(0xFFB8C6D9))
            Text("Bid: ${snapshot.highestBid}", color = Color(0xFFB8C6D9))
            Text("Trump: ${snapshot.trumpSuit?.name ?: "none"}", color = Color(0xFFB8C6D9))
            Text("NS ${snapshot.roundCardPointsNs} / ${snapshot.matchPointsNs}", color = Color(0xFFB8C6D9))
            Text("EW ${snapshot.roundCardPointsEw} / ${snapshot.matchPointsEw}", color = Color(0xFFB8C6D9))
        }
    }
}

@Composable
private fun SetupScreen(
    playerName: String,
    onPlayerNameChange: (String) -> Unit,
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    roomCode: String,
    onRoomCodeChange: (String) -> Unit,
    botCount: Int,
    onBotCountChange: (Int) -> Unit,
    onStartLocal: () -> Unit,
    onCreateRoom: () -> Unit,
    onJoinRoom: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("Twenty-Nine", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black, color = Color.White)
        Spacer(Modifier.height(8.dp))
        Text("International 29 with bots and multiplayer rooms", color = Color(0xFFB8C6D9))
        Spacer(Modifier.height(24.dp))

        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = playerName, onValueChange = onPlayerNameChange, label = { Text("Player name") })
                OutlinedTextField(value = serverUrl, onValueChange = onServerUrlChange, label = { Text("Server URL") })
                OutlinedTextField(value = roomCode, onValueChange = onRoomCodeChange, label = { Text("Room code") })
                OutlinedTextField(value = botCount.toString(), onValueChange = { onBotCountChange(it.toIntOrNull()?.coerceIn(0, 3) ?: botCount) }, label = { Text("Bot seats for local game") })
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = onStartLocal) { Text("Play vs bots") }
                    FilledTonalButton(onClick = onCreateRoom) { Text("Create room") }
                    FilledTonalButton(onClick = onJoinRoom) { Text("Join room") }
                }
            }
        }
    }
}

@Composable
private fun LocalGameScreen(
    gameState: GameState,
    onReset: () -> Unit,
    onPass: () -> Unit,
    onBid: (Int) -> Unit,
    onSelectTrump: (Suit, Card) -> Unit,
    onPlay: (Card, Boolean) -> Unit,
    onDeclarePair: () -> Unit,
    onBackToSetup: () -> Unit,
) {
    val southHand = gameState.visibleHand(Seat.SOUTH).sortedWith(compareByDescending<Card> { it.suit.ordinal }.thenByDescending { it.rank.trickValue })
    val bidButtons = listOf(16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29)

    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Column {
                Text("${gameState.phase}", color = Color.White, fontWeight = FontWeight.Bold)
                Text(gameState.message, color = Color(0xFFB8C6D9))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = onBackToSetup) { Text("Setup") }
                FilledTonalButton(onClick = onReset) {
                    Icon(Icons.Default.Refresh, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("New round")
                }
            }
        }

        GameScoreCard(gameState)

        if (gameState.phase == RoundPhase.BIDDING) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Bidding", color = Color.White, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        bidButtons.forEach { amount ->
                            FilledTonalButton(onClick = { onBid(amount) }) { Text(amount.toString()) }
                        }
                    }
                    Button(onClick = onPass) { Text("Pass") }
                }
            }
        }

        if (gameState.phase == RoundPhase.TRUMP_SELECTION && gameState.bidder == Seat.SOUTH) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Choose trump and hidden card", color = Color.White, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Suit.ordered.forEach { suit ->
                            val suitCards = southHand.filter { it.suit == suit }
                            if (suitCards.isNotEmpty()) {
                                FilledTonalButton(onClick = { onSelectTrump(suit, suitCards.minBy { it.rank.trickValue }) }) { Text(suit.name) }
                            }
                        }
                    }
                }
            }
        }

        if (gameState.phase == RoundPhase.FIRST_PHASE || gameState.phase == RoundPhase.SECOND_PHASE) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Current trick", color = Color.White, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(gameState.currentTrick) { play ->
                            TrickChip("${play.seat}: ${play.card}")
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        southHand.forEach { card ->
                            Button(onClick = { onPlay(card, false) }) { Text(card.toString()) }
                        }
                    }
                    if (gameState.bidder == Seat.SOUTH && gameState.hiddenTrumpCard != null) {
                        Button(onClick = { onPlay(gameState.hiddenTrumpCard!!, true) }) {
                            Text("Expose trump")
                        }
                    }
                    if (gameState.pendingPairSeat == null && gameState.bidder == Seat.SOUTH) {
                        FilledTonalButton(onClick = onDeclarePair) { Text("Declare pair") }
                    }
                }
            }
        }

        if (gameState.completedTricks.isNotEmpty()) {
            Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Completed tricks", color = Color.White, fontWeight = FontWeight.Bold)
                    gameState.completedTricks.takeLast(3).forEach { trick ->
                        Text("Winner: ${trick.winner} | Points: ${trick.pointsAwarded}", color = Color(0xFFB8C6D9))
                    }
                }
            }
        }
    }
}

@Composable
private fun GameScoreCard(gameState: GameState) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF101A2A))) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text("NS", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Round ${gameState.roundCardPoints[com.twentynine.core.Team.NS] ?: 0}", color = Color(0xFFB8C6D9))
                Text("Match ${gameState.matchPoints[com.twentynine.core.Team.NS] ?: 0}", color = Color(0xFFB8C6D9))
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("EW", color = Color.White, fontWeight = FontWeight.Bold)
                Text("Round ${gameState.roundCardPoints[com.twentynine.core.Team.EW] ?: 0}", color = Color(0xFFB8C6D9))
                Text("Match ${gameState.matchPoints[com.twentynine.core.Team.EW] ?: 0}", color = Color(0xFFB8C6D9))
            }
        }
    }
}

@Composable
private fun TrickChip(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF23344D))) {
        Text(text, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Color.White)
    }
}

private fun advanceBotTurn(engine: GameEngine, state: GameState, onChanged: () -> Unit) {
    when (state.phase) {
        RoundPhase.BIDDING -> {
            val bid = BotBrain.chooseBid(state, state.currentTurn)
            if (bid == null) {
                engine.passBid(state, state.currentTurn)
            } else {
                engine.placeBid(state, state.currentTurn, bid)
            }
            onChanged()
            if (state.phase == RoundPhase.TRUMP_SELECTION && state.bidder != null) {
                advanceBotTurn(engine, state, onChanged)
            }
        }

        RoundPhase.TRUMP_SELECTION -> {
            val bidder = state.bidder ?: return
            val choice = BotBrain.chooseTrump(state, bidder) ?: return
            engine.selectTrump(state, bidder, choice.first, choice.second)
            onChanged()
        }

        RoundPhase.FIRST_PHASE, RoundPhase.SECOND_PHASE -> {
            val seat = state.currentTurn
            val play = BotBrain.choosePlay(state, seat)
            engine.playCard(state, seat, play.card, play.exposeTrump)
            onChanged()
        }

        else -> Unit
    }
}
