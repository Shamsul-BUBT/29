package com.twentynine.core

object BotBrain {
    fun chooseBid(state: GameState, seat: Seat): Int? {
        val hand = state.visibleHand(seat)
        val trumpScores = Suit.ordered.associateWith { suit ->
            hand.filter { it.suit == suit }.sumOf { card -> card.rank.points * 3 + card.rank.trickValue }
        }
        val bestSuitScore = trumpScores.maxOfOrNull { it.value } ?: 0
        if (bestSuitScore < 8) return null
        val estimatedBid = (state.config.minimumBid + bestSuitScore / 4).coerceAtMost(state.config.maximumBid)
        return estimatedBid
    }

    fun chooseTrump(state: GameState, seat: Seat): Pair<Suit, Card>? {
        val hand = state.hands.getValue(seat)
        val suit = Suit.ordered.maxByOrNull { candidate ->
            hand.filter { it.suit == candidate }.sumOf { it.rank.points * 3 + it.rank.trickValue }
        } ?: return null

        val hiddenTrump = hand.filter { it.suit == suit }.minWithOrNull(compareBy<Card> { it.rank.points }.thenBy { it.rank.trickValue })
            ?: return null
        return suit to hiddenTrump
    }

    fun choosePlay(state: GameState, seat: Seat): CardPlayChoice {
        val legal = stateEngine.legalPlays(state, seat)
        val hand = state.visibleHand(seat)
        val trickLeader = state.currentTrick.firstOrNull()?.seat
        val trumpSuit = state.trumpSuit

        val choice = when {
            legal.isEmpty() -> hand.first()
            state.currentTrick.isEmpty() -> {
                legal.sortedBy { it.rank.points * 10 + it.rank.trickValue }.first()
            }
            trumpSuit != null && legal.any { it.suit == trumpSuit } -> {
                legal.filter { it.suit == trumpSuit }.maxBy { it.rank.trickValue }
            }
            trickLeader?.team == seat.team -> {
                legal.sortedBy { it.rank.points * 10 + it.rank.trickValue }.first()
            }
            else -> legal.sortedBy { it.rank.points * 10 + it.rank.trickValue }.first()
        }

        val expose = seat == state.bidder && state.phase == RoundPhase.FIRST_PHASE &&
            state.hiddenTrumpCard != null && choice == state.hiddenTrumpCard && state.currentTrick.isNotEmpty()

        return CardPlayChoice(choice, expose)
    }

    private val stateEngine = GameEngine()
}

data class CardPlayChoice(val card: Card, val exposeTrump: Boolean = false)
