package com.twentynine.core

import kotlin.random.Random

class GameEngine(private val config: GameConfig = GameConfig()) {
    fun newRound(seed: Int = Random.nextInt()): GameState {
        val rng = Random(seed)
        val deck = buildDeck().shuffled(rng).toMutableList()
        val hands = Seat.entries.associateWith { mutableListOf<Card>() }.toMutableMap()
        repeat(4) {
            Seat.entries.forEach { seat ->
                hands.getValue(seat).add(deck.removeAt(0))
            }
        }

        return GameState(
            config = config,
            dealer = Seat.WEST,
            currentTurn = Seat.WEST.next(),
            hands = hands,
            remainingDeck = deck,
            phase = RoundPhase.BIDDING,
            message = "Bid starts at ${config.minimumBid}."
        )
    }

    fun placeBid(state: GameState, seat: Seat, amount: Int): Boolean {
        if (state.phase != RoundPhase.BIDDING || seat != state.currentTurn) return false
        val isFirstBid = state.highestBid == 0
        if (amount !in config.minimumBid..config.maximumBid) return false
        if (!isFirstBid && amount <= state.highestBid) return false

        state.highestBid = amount
        state.bidder = seat
        state.passStreak = 0
        state.currentTurn = seat.next()
        state.message = "$seat bids $amount."
        return true
    }

    fun passBid(state: GameState, seat: Seat): Boolean {
        if (state.phase != RoundPhase.BIDDING || seat != state.currentTurn) return false
        if (state.highestBid == 0 && seat == state.startSeat) return false

        state.passStreak += 1
        state.currentTurn = seat.next()
        state.message = "$seat passes."

        if (state.highestBid > 0 && state.passStreak >= 3) {
            state.phase = RoundPhase.TRUMP_SELECTION
            state.currentTurn = state.bidder ?: seat
            state.message = "${state.bidder} won the auction with ${state.highestBid}. Choose trump."
        }

        return true
    }

    fun selectTrump(state: GameState, seat: Seat, suit: Suit, hiddenTrump: Card): Boolean {
        if (state.phase != RoundPhase.TRUMP_SELECTION || state.bidder != seat) return false
        val hand = state.hands.getValue(seat)
        if (hiddenTrump !in hand || hiddenTrump.suit != suit) return false

        hand.remove(hiddenTrump)
        state.trumpSuit = suit
        state.hiddenTrumpCard = hiddenTrump
        state.hiddenTrumpOwner = seat
        dealRemainingCards(state)
        state.phase = RoundPhase.FIRST_PHASE
        state.currentTurn = state.startSeat
        state.message = "$seat selected ${suit.name} as trump."
        return true
    }

    fun declarePair(state: GameState, seat: Seat): Boolean {
        if (state.phase == RoundPhase.BIDDING || state.trumpSuit == null) return false
        val team = seat.team
        val trumpSuit = state.trumpSuit ?: return false
        val hand = state.visibleHand(seat)
        val hasPair = hand.any { it.suit == trumpSuit && it.rank == Rank.KING } &&
            hand.any { it.suit == trumpSuit && it.rank == Rank.QUEEN }
        if (!hasPair) return false
        state.pendingPairSeat = seat
        state.pendingPairTeam = team
        state.message = "$seat declares pair."
        return true
    }

    fun playCard(state: GameState, seat: Seat, card: Card, exposeTrump: Boolean = false): Boolean {
        if (seat != state.currentTurn) return false
        if (state.phase != RoundPhase.FIRST_PHASE && state.phase != RoundPhase.SECOND_PHASE) return false

        val legal = legalPlays(state, seat)
        val playCard = if (exposeTrump) state.hiddenTrumpCard else card
        if (playCard == null || playCard !in legal) return false

        if (exposeTrump) {
            state.hiddenTrumpCard = null
            state.exposedTrump = true
            state.phase = RoundPhase.SECOND_PHASE
        } else {
            state.hands.getValue(seat).remove(playCard)
        }

        state.currentTrick.add(TrickPlay(seat = seat, card = playCard, exposedTrump = exposeTrump))

        if (state.currentTrick.size == 4) {
            resolveTrick(state)
        } else {
            state.currentTurn = seat.next()
        }

        return true
    }

    fun legalPlays(state: GameState, seat: Seat): List<Card> {
        val hand = state.visibleHand(seat)
        if (state.currentTrick.isEmpty()) {
            if (state.phase == RoundPhase.FIRST_PHASE && seat == state.bidder && state.trumpSuit != null) {
                val nonTrumpCards = hand.filterNot { it.suit == state.trumpSuit }
                if (nonTrumpCards.isNotEmpty()) return nonTrumpCards
            }
            return hand
        }

        val leadSuit = state.currentTrick.first().card.suit
        val suitCards = hand.filter { it.suit == leadSuit }
        if (suitCards.isNotEmpty()) return suitCards

        if (state.phase == RoundPhase.FIRST_PHASE && seat == state.bidder && state.hiddenTrumpCard != null) {
            return hand + state.hiddenTrumpCard!!
        }

        val trumpSuit = state.trumpSuit
        if (state.phase == RoundPhase.SECOND_PHASE && trumpSuit != null) {
            val trumpCards = hand.filter { it.suit == trumpSuit }
            if (trumpCards.isNotEmpty()) {
                val highestTrump = state.currentTrick.filter { it.card.suit == trumpSuit }.maxByOrNull { it.card.rank.trickValue }
                if (highestTrump != null) {
                    val higherTrumps = trumpCards.filter { it.rank.trickValue > highestTrump.card.rank.trickValue }
                    if (higherTrumps.isNotEmpty()) return higherTrumps
                }
                return hand
            }
        }

        return hand
    }

    fun snapshot(state: GameState): GameSnapshot {
        return GameSnapshot(
            phase = state.phase,
            dealer = state.dealer,
            currentTurn = state.currentTurn,
            bidder = state.bidder,
            highestBid = state.highestBid,
            trumpSuit = state.trumpSuit,
            hiddenTrumpOwner = state.hiddenTrumpOwner,
            hiddenTrumpCard = state.hiddenTrumpCard,
            exposedTrump = state.exposedTrump,
            pendingPairSeat = state.pendingPairSeat,
            roundCardPointsNs = state.roundCardPoints.getValue(Team.NS),
            roundCardPointsEw = state.roundCardPoints.getValue(Team.EW),
            matchPointsNs = state.matchPoints.getValue(Team.NS),
            matchPointsEw = state.matchPoints.getValue(Team.EW),
            remainingDeck = state.remainingDeck.size,
            currentTrick = state.currentTrick.toList(),
            completedTricks = state.completedTricks.toList(),
            message = state.message
        )
    }

    private fun dealRemainingCards(state: GameState) {
        repeat(4) {
            Seat.entries.forEach { seat ->
                state.hands.getValue(seat).add(state.remainingDeck.removeAt(0))
            }
        }
    }

    private fun resolveTrick(state: GameState) {
        val trumpSuit = state.trumpSuit
        val plays = state.currentTrick.toList()
        val leadSuit = plays.first().card.suit
        val winningPlay = when {
            trumpSuit != null && plays.any { it.card.suit == trumpSuit } -> {
                plays.filter { it.card.suit == trumpSuit }.maxByOrNull { it.card.rank.trickValue }!!
            }
            else -> {
                plays.filter { it.card.suit == leadSuit }.maxByOrNull { it.card.rank.trickValue }!!
            }
        }

        val trickPoints = plays.sumOf { it.card.rank.points } + if (state.completedTricks.size == 7) config.lastTrickBonus else 0
        state.roundCardPoints[winningPlay.seat.team] = state.roundCardPoints.getValue(winningPlay.seat.team) + trickPoints
        state.completedTricks.add(TrickRecord(plays = plays, winner = winningPlay.seat, pointsAwarded = trickPoints))
        state.currentTrick.clear()
        state.currentTurn = winningPlay.seat

        if (state.completedTricks.size == 8) {
            finishRound(state)
        }
    }

    private fun finishRound(state: GameState) {
        state.phase = RoundPhase.ROUND_COMPLETE
        val bidderTeam = state.bidder?.team ?: Team.NS
        val bidderScore = state.roundCardPoints.getValue(bidderTeam)
        val adjustedTarget = state.highestBid + pairAdjustment(state, bidderTeam)
        val wonRound = bidderScore >= adjustedTarget
        val points = if (wonRound) 1 else -1
        state.matchPoints[bidderTeam] = state.matchPoints.getValue(bidderTeam) + points
        state.matchPoints[bidderTeam.opponent()] = state.matchPoints.getValue(bidderTeam.opponent())
        state.message = if (wonRound) {
            "${bidderTeam.name} made the contract (${bidderScore} / $adjustedTarget)."
        } else {
            "${bidderTeam.name} failed the contract (${bidderScore} / $adjustedTarget)."
        }

        if (state.matchPoints.getValue(Team.NS) >= config.targetScore || state.matchPoints.getValue(Team.EW) >= config.targetScore) {
            state.phase = RoundPhase.MATCH_COMPLETE
        }
    }

    private fun pairAdjustment(state: GameState, bidderTeam: Team): Int {
        val pairTeam = state.pendingPairTeam ?: return 0
        return if (pairTeam == bidderTeam) -config.pairBonus else config.pairBonus
    }

    private fun buildDeck(): List<Card> = Suit.ordered.flatMap { suit ->
        Rank.trickRanking.map { rank -> Card(suit, rank) }
    }
}

data class GameState(
    val config: GameConfig,
    val dealer: Seat,
    var currentTurn: Seat,
    val hands: MutableMap<Seat, MutableList<Card>>,
    val remainingDeck: MutableList<Card>,
    var phase: RoundPhase,
    var highestBid: Int = 0,
    var bidder: Seat? = null,
    var passStreak: Int = 0,
    var trumpSuit: Suit? = null,
    var hiddenTrumpOwner: Seat? = null,
    var hiddenTrumpCard: Card? = null,
    var exposedTrump: Boolean = false,
    var pendingPairSeat: Seat? = null,
    var pendingPairTeam: Team? = null,
    val roundCardPoints: MutableMap<Team, Int> = mutableMapOf(Team.NS to 0, Team.EW to 0),
    val matchPoints: MutableMap<Team, Int> = mutableMapOf(Team.NS to 0, Team.EW to 0),
    val currentTrick: MutableList<TrickPlay> = mutableListOf(),
    val completedTricks: MutableList<TrickRecord> = mutableListOf(),
    var message: String = ""
) {
    val startSeat: Seat = dealer.next()

    fun visibleHand(seat: Seat): List<Card> = buildList {
        addAll(hands.getValue(seat))
        if (hiddenTrumpOwner == seat && hiddenTrumpCard != null) add(hiddenTrumpCard!!)
    }
}
