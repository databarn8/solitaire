package com.databarn8.solitaire.game

/**
 * Compact text form of a [GameState], so a game in progress survives the app
 * being closed or killed.
 *
 * Layout: `v1|moves|drawCount|tableau|foundations|stock|waste`
 *   - a pile is its cards joined by ','
 *   - a card is `rank.suitUp`, e.g. `12.10` = Queen, suit 1, face down
 * Decoding validates the deck: 52 cards, all distinct.
 */
object GameStateCodec {

    private const val VERSION = "v1"

    fun encode(state: GameState): String {
        fun card(c: Card) = "${c.rank}.${c.suit.ordinal}${if (c.faceUp) 1 else 0}"
        fun pile(cards: List<Card>) = cards.joinToString(",") { card(it) }
        return listOf(
            VERSION,
            state.moves.toString(),
            state.drawCount.toString(),
            state.tableau.joinToString(";") { pile(it) },
            state.foundations.joinToString(";") { pile(it) },
            pile(state.stock),
            pile(state.waste)
        ).joinToString("|")
    }

    fun decode(text: String): GameState? {
        val parts = text.split('|')
        if (parts.size != 7 || parts[0] != VERSION) return null
        val moves = parts[1].toIntOrNull() ?: return null
        val drawCount = parts[2].toIntOrNull() ?: return null
        if (drawCount !in 1..3) return null

        fun parseCard(token: String): Card? {
            val dot = token.indexOf('.')
            if (dot <= 0) return null
            val rank = token.substring(0, dot).toIntOrNull() ?: return null
            val rest = token.substring(dot + 1)
            if (rest.length != 2) return null
            val suit = rest[0].digitToIntOrNull() ?: return null
            if (suit !in 0..3) return null
            if (rank !in 1..13) return null
            val up = when (rest[1]) {
                '1' -> true
                '0' -> false
                else -> return null
            }
            return Card(rank, Suit.values()[suit], up)
        }

        fun parsePile(text: String): List<Card>? {
            if (text.isEmpty()) return emptyList()
            val out = ArrayList<Card>()
            for (token in text.split(',')) out.add(parseCard(token) ?: return null)
            return out
        }

        val tableau = parts[3].split(';').map { parsePile(it) ?: return null }
        val foundations = parts[4].split(';').map { parsePile(it) ?: return null }
        val stock = parsePile(parts[5]) ?: return null
        val waste = parsePile(parts[6]) ?: return null

        if (tableau.size != 7 || foundations.size != 4) return null
        // Every card a deck has, exactly once.
        val all = tableau.flatten() + foundations.flatten() + stock + waste
        if (all.size != 52) return null
        val distinct = all.map { it.rank * 4 + it.suit.ordinal }.toSet()
        if (distinct.size != 52) return null
        // A face-up card may never sit above a face-down one in a pile.
        for (pile in tableau) {
            var sawFaceUp = false
            for (c in pile) {
                if (c.faceUp) sawFaceUp = true else if (sawFaceUp) return null
            }
        }
        return GameState(tableau, foundations, stock, waste, drawCount, moves)
    }
}
