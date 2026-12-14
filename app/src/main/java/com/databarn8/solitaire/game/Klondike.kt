package com.databarn8.solitaire.game

enum class Suit(val symbol: String, val red: Boolean) {
    CLUBS("♣", false),
    DIAMONDS("♦", true),
    HEARTS("♥", true),
    SPADES("♠", false)
}

data class Card(
    val rank: Int,
    val suit: Suit,
    val faceUp: Boolean = false
) {
    val red: Boolean get() = suit.red
    val rankLabel: String
        get() = when (rank) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> rank.toString()
        }

    val label: String get() = "$rankLabel${suit.symbol}"
}

data class GameState(
    val tableau: List<List<Card>>,
    val foundations: List<List<Card>>,
    val stock: List<Card>,
    val waste: List<Card>,
    val drawCount: Int = 3,
    val moves: Int = 0,
    val passes: Int = 0
)

sealed class Move {
    data class TableauToTableau(val from: Int, val cardIndex: Int, val to: Int) : Move()
    data class TableauToFoundation(val from: Int, val foundation: Int) : Move()
    data class WasteToTableau(val to: Int) : Move()
    data class WasteToFoundation(val foundation: Int) : Move()
    data class FoundationToTableau(val foundation: Int, val to: Int) : Move()
    object Draw : Move()
}

object Klondike {

    fun newGame(seed: Long, drawCount: Int = 3): GameState {
        val deck = buildDeck().shuffled(kotlin.random.Random(seed))
        var index = 0
        val tableau = (0..6).map { pile ->
            (0..pile).map { row ->
                val card = deck[index++]
                card.copy(faceUp = row == pile)
            }
        }
        val stock = deck.drop(index).map { it.copy(faceUp = false) }
        return GameState(
            tableau = tableau,
            foundations = List(4) { emptyList() },
            stock = stock,
            waste = emptyList(),
            drawCount = drawCount
        )
    }

    private fun buildDeck(): List<Card> {
        val cards = mutableListOf<Card>()
        for (suit in Suit.values()) {
            for (rank in 1..13) {
                cards.add(Card(rank, suit, faceUp = false))
            }
        }
        return cards
    }

    fun foundationTop(pile: List<Card>): Card? = pile.lastOrNull()

    fun canPlaceOnTableau(card: Card, destination: List<Card>): Boolean {
        val top = destination.lastOrNull() ?: return card.rank == 13
        return top.faceUp && top.rank == card.rank + 1 && top.red != card.red
    }

    fun canPlaceOnFoundation(card: Card, destination: List<Card>): Boolean {
        val top = destination.lastOrNull() ?: return card.rank == 1
        return top.suit == card.suit && top.rank + 1 == card.rank
    }

    fun validSequenceFrom(pile: List<Card>, startIndex: Int): Boolean {
        if (startIndex !in pile.indices) return false
        if (!pile[startIndex].faceUp) return false
        for (i in startIndex until pile.lastIndex) {
            val a = pile[i]
            val b = pile[i + 1]
            if (!a.faceUp || !b.faceUp) return false
            if (a.rank != b.rank + 1) return false
            if (a.red == b.red) return false
        }
        return true
    }

    fun legalMoves(state: GameState): List<Move> {
        val moves = mutableListOf<Move>()

        // Tableau -> tableau (any valid face-up sequence)
        for (from in state.tableau.indices) {
            val pile = state.tableau[from]
            for (index in pile.indices) {
                if (!validSequenceFrom(pile, index)) continue
                val card = pile[index]
                for (to in state.tableau.indices) {
                    if (to == from) continue
                    if (canPlaceOnTableau(card, state.tableau[to])) {
                        moves.add(Move.TableauToTableau(from, index, to))
                    }
                }
            }
        }

        // Tableau top -> foundation
        for (from in state.tableau.indices) {
            val top = state.tableau[from].lastOrNull() ?: continue
            for (foundation in state.foundations.indices) {
                if (canPlaceOnFoundation(top, state.foundations[foundation])) {
                    moves.add(Move.TableauToFoundation(from, foundation))
                }
            }
        }

        // Waste -> tableau / foundation
        state.waste.lastOrNull()?.let { top ->
            for (to in state.tableau.indices) {
                if (canPlaceOnTableau(top, state.tableau[to])) {
                    moves.add(Move.WasteToTableau(to))
                }
            }
            for (foundation in state.foundations.indices) {
                if (canPlaceOnFoundation(top, state.foundations[foundation])) {
                    moves.add(Move.WasteToFoundation(foundation))
                }
            }
        }

        // Foundation -> tableau (allowed; filtered out of most hints)
        for (foundation in state.foundations.indices) {
            val top = state.foundations[foundation].lastOrNull() ?: continue
            for (to in state.tableau.indices) {
                if (canPlaceOnTableau(top, state.tableau[to])) {
                    moves.add(Move.FoundationToTableau(foundation, to))
                }
            }
        }

        // Draw / recycle
        if (state.stock.isNotEmpty() || state.waste.isNotEmpty()) {
            moves.add(Move.Draw)
        }

        return moves
    }

    fun draw(state: GameState): GameState? {
        if (state.stock.isNotEmpty()) {
            val n = minOf(state.drawCount, state.stock.size)
            val drawn = state.stock.takeLast(n).reversed()
            val newStock = state.stock.dropLast(n)
            val newWaste = state.waste + drawn.map { it.copy(faceUp = true) }
            return state.copy(stock = newStock, waste = newWaste)
        }
        if (state.waste.isNotEmpty()) {
            val newStock = state.waste.reversed().map { it.copy(faceUp = false) }
            return state.copy(stock = newStock, waste = emptyList(), passes = state.passes + 1)
        }
        return null
    }

    fun apply(state: GameState, move: Move): GameState? {
        return when (move) {
            is Move.TableauToTableau -> applyTableauToTableau(state, move)
            is Move.TableauToFoundation -> applyTableauToFoundation(state, move)
            is Move.WasteToTableau -> applyWasteToTableau(state, move)
            is Move.WasteToFoundation -> applyWasteToFoundation(state, move)
            is Move.FoundationToTableau -> applyFoundationToTableau(state, move)
            Move.Draw -> draw(state)
        }
    }

    private fun applyTableauToTableau(state: GameState, move: Move.TableauToTableau): GameState? {
        if (move.from == move.to) return null
        val fromPile = state.tableau[move.from]
        if (!validSequenceFrom(fromPile, move.cardIndex)) return null
        val sequence = fromPile.subList(move.cardIndex, fromPile.size)
        if (!canPlaceOnTableau(sequence.first(), state.tableau[move.to])) return null

        val newFrom = fromPile.subList(0, move.cardIndex).toMutableList()
        if (newFrom.isNotEmpty() && !newFrom.last().faceUp) {
            newFrom[newFrom.lastIndex] = newFrom.last().copy(faceUp = true)
        }
        val newTableau = state.tableau.toMutableList()
        newTableau[move.from] = newFrom
        newTableau[move.to] = state.tableau[move.to] + sequence
        return state.copy(tableau = newTableau, moves = state.moves + 1)
    }

    private fun applyTableauToFoundation(state: GameState, move: Move.TableauToFoundation): GameState? {
        val fromPile = state.tableau[move.from]
        val card = fromPile.lastOrNull() ?: return null
        if (!canPlaceOnFoundation(card, state.foundations[move.foundation])) return null

        val newFrom = fromPile.dropLast(1).toMutableList()
        if (newFrom.isNotEmpty() && !newFrom.last().faceUp) {
            newFrom[newFrom.lastIndex] = newFrom.last().copy(faceUp = true)
        }
        val newTableau = state.tableau.toMutableList()
        newTableau[move.from] = newFrom
        val newFoundations = state.foundations.toMutableList()
        newFoundations[move.foundation] = state.foundations[move.foundation] + card
        return state.copy(
            tableau = newTableau,
            foundations = newFoundations,
            moves = state.moves + 1
        )
    }

    private fun applyWasteToTableau(state: GameState, move: Move.WasteToTableau): GameState? {
        val card = state.waste.lastOrNull() ?: return null
        if (!canPlaceOnTableau(card, state.tableau[move.to])) return null
        val newTableau = state.tableau.toMutableList()
        newTableau[move.to] = state.tableau[move.to] + card
        return state.copy(
            tableau = newTableau,
            waste = state.waste.dropLast(1),
            moves = state.moves + 1
        )
    }

    private fun applyWasteToFoundation(state: GameState, move: Move.WasteToFoundation): GameState? {
        val card = state.waste.lastOrNull() ?: return null
        if (!canPlaceOnFoundation(card, state.foundations[move.foundation])) return null
        val newFoundations = state.foundations.toMutableList()
        newFoundations[move.foundation] = state.foundations[move.foundation] + card
        return state.copy(
            foundations = newFoundations,
            waste = state.waste.dropLast(1),
            moves = state.moves + 1
        )
    }

    private fun applyFoundationToTableau(state: GameState, move: Move.FoundationToTableau): GameState? {
        val card = state.foundations[move.foundation].lastOrNull() ?: return null
        if (!canPlaceOnTableau(card, state.tableau[move.to])) return null
        val newFoundations = state.foundations.toMutableList()
        newFoundations[move.foundation] = state.foundations[move.foundation].dropLast(1)
        val newTableau = state.tableau.toMutableList()
        newTableau[move.to] = state.tableau[move.to] + card
        return state.copy(
            tableau = newTableau,
            foundations = newFoundations,
            moves = state.moves + 1
        )
    }

    fun isWon(state: GameState): Boolean =
        state.foundations.all { it.size == 13 }

    fun isStuck(state: GameState): Boolean = legalMoves(state).isEmpty()

    private fun stockSignature(state: GameState): Long {
        var h = -0x340d631b7bdddcdbL
        state.stock.forEach { h = h * 0x100000001b3L xor ((it.rank * 4 + it.suit.ordinal).toLong()) }
        h = h * 0x100000001b3L xor 0x7fL
        state.waste.forEach { h = h * 0x100000001b3L xor ((it.rank * 4 + it.suit.ordinal).toLong()) }
        return h
    }

    /**
     * True when drawing cards can no longer change the position: no non-draw move
     * exists and one full pass through the stock returns to the same arrangement.
     * With unlimited passes this is the honest "you cannot win this deal" signal.
     */
    fun isDeadEnd(state: GameState): Boolean {
        var s = state
        val seen = HashSet<Long>()
        while (true) {
            if (legalMoves(s).any { it !is Move.Draw }) return false
            if (!seen.add(stockSignature(s))) return true
            s = draw(s) ?: return true
        }
    }

    /**
     * True when sending [card] to a foundation can never cost anything.
     *
     * An ace always has a foundation of its own suit, and a two can only ever hold
     * an ace, which never needs the tableau — so ranks 1 and 2 are always safe.
     * From three up, a card could still be needed to hold an opposite-colour card
     * of the rank below, so both of those foundations must already be there.
     */
    fun isSafeForFoundation(state: GameState, card: Card): Boolean {
        val r = card.rank
        if (r <= 2) return true
        var redTop = 0
        var blackTop = 0
        for (pile in state.foundations) {
            val top = pile.lastOrNull() ?: continue
            if (top.red) redTop = maxOf(redTop, top.rank) else blackTop = maxOf(blackTop, top.rank)
        }
        return if (card.red) blackTop >= r - 1 else redTop >= r - 1
    }

    /** Every tableau pile that can receive the sequence starting at [cardIndex]. */
    fun tableauDestinations(state: GameState, from: Int, cardIndex: Int): List<Int> =
        legalMoves(state)
            .filterIsInstance<Move.TableauToTableau>()
            .filter { it.from == from && it.cardIndex == cardIndex }
            .map { it.to }
            .distinct()

    /**
     * Several columns can accept the same card and any of them is legal, so the
     * game does not ask: it takes the leftmost. (Only a king can reach an empty
     * column, so the choice is always between real piles.)
     */
    fun preferredDestination(destinations: List<Int>): Int? = destinations.minOrNull()

    /** No hidden card is left, so the rest of the deal can be played out. */
    fun canAutoFinish(state: GameState): Boolean =
        !isWon(state) && state.tableau.all { pile -> pile.all { it.faceUp } }

    /**
     * The moves that send every remaining card to its foundation, or null when
     * cycling the stock cannot expose a playable card.
     *
     * With nothing face down, the top of each column is its lowest card, so a
     * foundation move never blocks the card below it: repeatedly send the tops
     * home and turn the stock, and a finishable deal always finishes.
     */
    fun autoFinishMoves(state: GameState, maxSteps: Int = 600): List<Move>? {
        var s = state
        val moves = ArrayList<Move>()
        val seen = HashSet<Long>()
        var steps = 0
        while (!isWon(s) && steps++ < maxSteps) {
            var move: Move? = null
            for (p in s.tableau.indices) {
                val top = s.tableau[p].lastOrNull() ?: continue
                val f = s.foundations.indices.firstOrNull { canPlaceOnFoundation(top, s.foundations[it]) }
                if (f != null) { move = Move.TableauToFoundation(p, f); break }
            }
            if (move == null) {
                val top = s.waste.lastOrNull()
                val f = top?.let { card ->
                    s.foundations.indices.firstOrNull { canPlaceOnFoundation(card, s.foundations[it]) }
                }
                if (top != null && f != null) move = Move.WasteToFoundation(f)
            }
            if (move != null) {
                s = apply(s, move) ?: return null
                moves.add(move)
                seen.clear()          // the position changed; a new cycle may help
                continue
            }
            // Nothing exposed fits. A full turn of the stock with no foundation
            // move in between means the rest is unreachable.
            if (!seen.add(stockSignature(s))) return null
            s = draw(s) ?: return null
            moves.add(Move.Draw)
        }
        return if (isWon(s)) moves else null
    }

    /**
     * A move that actually changes the position: it turns a face-down card over,
     * frees a column, fills a foundation, or advances the waste.
     *
     * Moving a Queen from one King onto another King is legal but pointless — it
     * only swaps two piles that behave the same, so it must never be offered.
     */
    fun isProductiveMove(state: GameState, move: Move): Boolean = when (move) {
        is Move.TableauToTableau -> {
            val pile = state.tableau[move.from]
            val reveals = move.cardIndex > 0 && !pile[move.cardIndex - 1].faceUp
            // Whole-pile moves only matter when they free the column.
            val freesColumn = move.cardIndex == 0 && state.tableau[move.to].isNotEmpty()
            reveals || freesColumn
        }
        else -> true
    }

    /** Legal moves worth suggesting as a hint, in no particular order. */
    fun hintCandidates(state: GameState): List<Move> {
        val moves = legalMoves(state)
        if (moves.isEmpty()) return emptyList()
        val useful = moves.filter {
            it !is Move.Draw && it !is Move.FoundationToTableau && isProductiveMove(state, it)
        }
        if (useful.isNotEmpty()) return useful
        // Nothing useful to move: drawing is the only thing that can change the deal.
        val draw = moves.firstOrNull { it is Move.Draw }
        if (draw != null) return listOf(draw)
        val backwards = moves.filter { it !is Move.FoundationToTableau }
        return if (backwards.isNotEmpty()) backwards else moves
    }

    /** A random legal move. Repeated calls may return different moves by design. */
    fun hint(state: GameState, avoid: Move? = null): Move? {
        val pool = hintCandidates(state)
        if (pool.isEmpty()) return null
        if (avoid != null && pool.size > 1) {
            val without = pool.filter { it != avoid }
            if (without.isNotEmpty()) return without.random()
        }
        return pool.random()
    }

    fun describe(state: GameState, move: Move): String = when (move) {
        is Move.TableauToTableau -> {
            val card = state.tableau[move.from].getOrNull(move.cardIndex)?.label ?: "card"
            val dest = state.tableau[move.to].lastOrNull()?.label
            if (dest != null) "Move $card onto $dest" else "Move $card to the empty column"
        }
        is Move.TableauToFoundation -> {
            val card = state.tableau[move.from].lastOrNull()?.label ?: "card"
            "Move $card to a foundation"
        }
        is Move.WasteToTableau -> {
            val card = state.waste.lastOrNull()?.label ?: "waste card"
            val dest = state.tableau[move.to].lastOrNull()?.label
            if (dest != null) "Move waste $card onto $dest" else "Move waste $card to the empty column"
        }
        is Move.WasteToFoundation -> {
            val card = state.waste.lastOrNull()?.label ?: "waste card"
            "Move waste $card to a foundation"
        }
        is Move.FoundationToTableau -> {
            val card = state.foundations[move.foundation].lastOrNull()?.label ?: "card"
            "Move $card from the foundation back to the tableau"
        }
        Move.Draw -> if (state.stock.isEmpty()) "Turn the waste back over" else "Draw ${state.drawCount} from the stock"
    }
}
