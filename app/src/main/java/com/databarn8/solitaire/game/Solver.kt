package com.databarn8.solitaire.game

/**
 * Best-effort Klondike solver.
 *
 * It is used for:
 *  - the "can this deal be won?" check
 *  - finding winnable seeds for the Winnable mode (offline / fallback)
 *
 * It never drives the hint. Hints are random legal moves by design.
 *
 * Honesty rules:
 *  - WON  means a full solution was found and can be replayed.
 *  - LOST means the search space was exhausted without a solution.
 *  - UNKNOWN means a budget or depth limit was hit. Never reported as LOST.
 */
object Solver {

    enum class Status { WON, LOST, UNKNOWN }

    data class Result(
        val status: Status,
        val nodes: Int = 0,
        val path: List<Move> = emptyList()
    )

    fun solve(
        start: GameState,
        nodeBudget: Int = 200_000,
        timeMs: Long = 8_000,
        stop: () -> Boolean = { false },
        shuffleSeed: Long? = null,
        maxDepth: Int = 500,
        autoPlaySafe: Boolean = true
    ): Result {
        val rnd = shuffleSeed?.let { kotlin.random.Random(it) }
        val visited = HashSet<Long>(1 shl 14)
        val deadline = System.currentTimeMillis() + timeMs
        var nodes = 0
        var aborted = false
        var truncated = false

        fun trim(path: MutableList<Move>, size: Int) {
            while (path.size > size) path.removeAt(path.size - 1)
        }

        fun dfs(state: GameState, path: MutableList<Move>): Boolean {
            if (Klondike.isWon(state)) return true
            nodes += 1
            if (nodes > nodeBudget) { aborted = true; return false }
            if (path.size >= maxDepth) { truncated = true; return false }
            if ((nodes and 0x3FF) == 0) {
                if (System.currentTimeMillis() > deadline || stop()) { aborted = true; return false }
            }

            val base = path.size
            var s = state
            if (autoPlaySafe) {
                while (true) {
                    val safe = safeFoundationMove(s) ?: break
                    val next = Klondike.apply(s, safe) ?: break
                    s = next
                    path.add(safe)
                    if (Klondike.isWon(s)) return true
                }
            }

            if (!visited.add(stateHash(s))) { trim(path, base); return false }

            for (move in orderedMoves(s, rnd)) {
                val next = Klondike.apply(s, move) ?: continue
                path.add(move)
                if (dfs(next, path)) return true
                path.removeAt(path.size - 1)
                if (aborted || truncated) { trim(path, base); return false }
            }
            trim(path, base)
            return false
        }

        val path = ArrayList<Move>(160)
        val won = dfs(start, path)
        return when {
            won -> Result(Status.WON, nodes, path.toList())
            aborted || truncated -> Result(Status.UNKNOWN, nodes)
            else -> Result(Status.LOST, nodes)
        }
    }

    /**
     * Tries several random orderings over several random deals. Returns a seed only
     * when a full winning line was found, so the deal is a witness rather than a guess.
     */
    fun findWinnableSeed(
        drawCount: Int = 3,
        attempts: Int = 24,
        nodeBudget: Int = 300_000,
        timeMs: Long = 4_000,
        stop: () -> Boolean = { false }
    ): Long? {
        val rnd = kotlin.random.Random.Default
        repeat(attempts) {
            if (stop()) return null
            val seed = rnd.nextLong()
            val state = Klondike.newGame(seed, drawCount)
            repeat(3) { round ->
                if (stop()) return null
                val result = solve(
                    state,
                    nodeBudget = nodeBudget / 3,
                    timeMs = timeMs,
                    stop = stop,
                    shuffleSeed = rnd.nextLong() + round
                )
                if (result.status == Status.WON) return seed
            }
        }
        return null
    }

    /**
     * A card of rank r can be sent to a foundation without losing anything when
     * both opposite-colour foundations already hold a card of rank >= r - 1:
     * no opposite-colour card that could still need this one is outstanding.
     */
    private fun safeFoundationMove(state: GameState): Move? {
        // Waste first: the waste top is the cheapest card to commit.
        state.waste.lastOrNull()?.let { card ->
            if (isSafeToFoundation(state, card)) {
                foundationIndexFor(state, card)?.let { return Move.WasteToFoundation(it) }
            }
        }
        for (p in state.tableau.indices) {
            val card = state.tableau[p].lastOrNull() ?: continue
            if (!card.faceUp) continue
            if (!isSafeToFoundation(state, card)) continue
            val f = foundationIndexFor(state, card) ?: continue
            return Move.TableauToFoundation(p, f)
        }
        return null
    }

    private fun foundationIndexFor(state: GameState, card: Card): Int? {
        for (f in state.foundations.indices) {
            if (Klondike.canPlaceOnFoundation(card, state.foundations[f])) return f
        }
        return null
    }

    private fun isSafeToFoundation(state: GameState, card: Card): Boolean {
        val r = card.rank
        if (r <= 1) return true
        var redTop = 0
        var blackTop = 0
        for (f in state.foundations.indices) {
            val top = state.foundations[f].lastOrNull() ?: continue
            if (top.red) redTop = maxOf(redTop, top.rank) else blackTop = maxOf(blackTop, top.rank)
        }
        return if (card.red) blackTop >= r - 1 else redTop >= r - 1
    }

    private fun orderedMoves(state: GameState, rnd: kotlin.random.Random?): List<Move> {
        val scored = ArrayList<Pair<Move, Int>>(24)
        for (move in Klondike.legalMoves(state)) {
            if (isPointless(state, move)) continue
            scored.add(move to score(state, move))
        }
        if (scored.isEmpty()) return emptyList()
        if (scored.size == 1) return listOf(scored[0].first)
        val list = if (rnd == null) scored else scored.shuffled(rnd)
        return list.sortedByDescending { it.second }.map { it.first }
    }

    /** Moves that provably change nothing. */
    private fun isPointless(state: GameState, move: Move): Boolean {
        if (move is Move.TableauToTableau) {
            // Moving a whole pile onto another empty pile just renames columns.
            if (move.cardIndex == 0 && state.tableau[move.to].isEmpty()) return true
        }
        return false
    }

    private fun score(state: GameState, move: Move): Int = when (move) {
        is Move.TableauToFoundation -> 100 + state.tableau[move.from].last().rank
        is Move.WasteToFoundation -> 95 + (state.waste.lastOrNull()?.rank ?: 0)
        is Move.TableauToTableau -> {
            val pile = state.tableau[move.from]
            val revealsFaceDown = move.cardIndex > 0 && !pile[move.cardIndex - 1].faceUp
            val emptiesColumn = move.cardIndex == 0
            val ontoNonEmpty = state.tableau[move.to].isNotEmpty()
            when {
                revealsFaceDown -> 90 + if (ontoNonEmpty) 3 else 0
                emptiesColumn -> 70
                else -> 40 + if (ontoNonEmpty) 5 else 0
            }
        }
        is Move.WasteToTableau -> 60 + if (state.tableau[move.to].isNotEmpty()) 5 else 0
        is Move.FoundationToTableau -> 5
        Move.Draw -> 0
    }

    /** FNV-1a over the canonical position. `passes` is deliberately excluded. */
    fun stateHash(state: GameState): Long {
        var h = -0x340d631b7bdddcdbL
        fun mix(v: Int) {
            h = h * 0x100000001b3L xor v.toLong()
        }
        state.tableau.forEach { pile ->
            pile.forEach { card ->
                mix(card.rank * 2 + if (card.faceUp) 1 else 0)
                mix(card.suit.ordinal)
            }
            mix(0x101)
        }
        state.foundations.forEach { pile ->
            pile.forEach { mix(it.rank) }
            mix(0x202)
        }
        state.stock.forEach { mix(it.rank); mix(it.suit.ordinal) }
        mix(0x303)
        state.waste.forEach { mix(it.rank); mix(it.suit.ordinal) }
        return h
    }
}
