package com.twentynine.core

import kotlinx.serialization.Serializable

@Serializable
enum class Suit {
    CLUBS,
    DIAMONDS,
    HEARTS,
    SPADES;

    val symbol: String
        get() = when (this) {
            CLUBS -> "♣"
            DIAMONDS -> "♦"
            HEARTS -> "♥"
            SPADES -> "♠"
        }

    val isRed: Boolean
        get() = this == DIAMONDS || this == HEARTS

    companion object {
        val ordered = entries
    }
}

@Serializable
enum class Rank(val trickValue: Int, val points: Int, val label: String) {
    JACK(8, 3, "J"),
    NINE(7, 2, "9"),
    ACE(6, 1, "A"),
    TEN(5, 1, "10"),
    KING(4, 0, "K"),
    QUEEN(3, 0, "Q"),
    EIGHT(2, 0, "8"),
    SEVEN(1, 0, "7");

    companion object {
        val trickRanking = entries.sortedByDescending { it.trickValue }
    }
}

@Serializable
data class Card(val suit: Suit, val rank: Rank) {
    override fun toString(): String = "${rank.label}${suit.symbol}"
}

@Serializable
enum class Seat {
    NORTH,
    EAST,
    SOUTH,
    WEST;

    val team: Team
        get() = if (this == NORTH || this == SOUTH) Team.NS else Team.EW

    fun next(): Seat = when (this) {
        NORTH -> EAST
        EAST -> SOUTH
        SOUTH -> WEST
        WEST -> NORTH
    }

    fun previous(): Seat = when (this) {
        NORTH -> WEST
        EAST -> NORTH
        SOUTH -> EAST
        WEST -> SOUTH
    }

    fun partner(): Seat = when (this) {
        NORTH -> SOUTH
        EAST -> WEST
        SOUTH -> NORTH
        WEST -> EAST
    }
}

@Serializable
enum class Team {
    NS,
    EW;

    fun opponent(): Team = if (this == NS) EW else NS
}

@Serializable
enum class RoundPhase {
    BIDDING,
    TRUMP_SELECTION,
    FIRST_PHASE,
    SECOND_PHASE,
    ROUND_COMPLETE,
    MATCH_COMPLETE
}

@Serializable
data class GameConfig(
    val targetScore: Int = 7,
    val minimumBid: Int = 16,
    val maximumBid: Int = 29,
    val pairBonus: Int = 4,
    val lastTrickBonus: Int = 1
)

@Serializable
data class PlayerProfile(
    val seat: Seat,
    val name: String,
    val isBot: Boolean = false,
    val isRemote: Boolean = false
)

@Serializable
data class TrickPlay(
    val seat: Seat,
    val card: Card,
    val exposedTrump: Boolean = false
)

@Serializable
data class TrickRecord(
    val plays: List<TrickPlay>,
    val winner: Seat,
    val pointsAwarded: Int
)

@Serializable
data class GameSnapshot(
    val phase: RoundPhase,
    val dealer: Seat,
    val currentTurn: Seat,
    val bidder: Seat? = null,
    val highestBid: Int = 0,
    val trumpSuit: Suit? = null,
    val hiddenTrumpOwner: Seat? = null,
    val hiddenTrumpCard: Card? = null,
    val exposedTrump: Boolean = false,
    val pendingPairSeat: Seat? = null,
    val roundCardPointsNs: Int = 0,
    val roundCardPointsEw: Int = 0,
    val matchPointsNs: Int = 0,
    val matchPointsEw: Int = 0,
    val remainingDeck: Int = 0,
    val hand: List<Card> = emptyList(),
    val currentTrick: List<TrickPlay> = emptyList(),
    val completedTricks: List<TrickRecord> = emptyList(),
    val message: String = ""
)

@Serializable
sealed class ClientCommand {
    @Serializable
    data class JoinRoom(val roomCode: String, val playerName: String) : ClientCommand()

    @Serializable
    data class CreateRoom(val playerName: String) : ClientCommand()

    @Serializable
    data class StartLocalGame(val playerName: String, val botCount: Int = 3) : ClientCommand()

    @Serializable
    data class PlaceBid(val amount: Int) : ClientCommand()

    @Serializable
    data object PassBid : ClientCommand()

    @Serializable
    data class SelectTrump(val suit: Suit, val hiddenTrump: Card) : ClientCommand()

    @Serializable
    data class PlayCard(val card: Card, val exposeTrump: Boolean = false) : ClientCommand()

    @Serializable
    data object DeclarePair : ClientCommand()
}

@Serializable
sealed class ServerEvent {
    @Serializable
    data class Joined(val roomCode: String, val seat: Seat, val snapshot: GameSnapshot) : ServerEvent()

    @Serializable
    data class Snapshot(val snapshot: GameSnapshot) : ServerEvent()

    @Serializable
    data class ErrorMessage(val message: String) : ServerEvent()
}
