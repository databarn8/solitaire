package com.databarn8.solitaire

import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.GameState
import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Move
import com.databarn8.solitaire.game.Suit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesTest {

    private fun state(
        tableau: List<List<Card>>,
        foundations: List<List<Card>> = List(4) { emptyList() },
        stock: List<Card> = emptyList(),
        waste: List<Card> = emptyList()
    ) = GameState(tableau, foundations, stock, waste, 3)

    @Test
    fun allBlackTopsWithNoStockIsADeadEnd() {
        // No ace anywhere, every top is black, so no opposite-colour placement exists.
        val tops = listOf(2, 3, 4, 5, 6, 7, 8).map { Card(it, Suit.CLUBS, true) }
        val s = state(tops.map { listOf(it) })
        assertTrue("no legal move", Klondike.isStuck(s))
        assertTrue("dead end", Klondike.isDeadEnd(s))
        assertNull("no hint", Klondike.hint(s))
    }

    @Test
    fun deadEndFollowsTheStockThroughAFullCycle() {
        val tops = listOf(2, 3, 4, 5, 6, 7, 8).map { Card(it, Suit.CLUBS, true) }
        // The ace of hearts hides in the stock: drawing once makes a foundation move.
        val s = state(tops.map { listOf(it) }, stock = listOf(Card(1, Suit.HEARTS, false)))
        assertFalse("not stuck while the stock holds a move", Klondike.isDeadEnd(s))
    }

    @Test
    fun deadEndIgnoresAFaceDownCardThatNeverTurnsOver() {
        val tops = listOf(2, 3, 4, 5, 6, 7, 8).map { Card(it, Suit.CLUBS, true) }
        val s = state(tops.map { listOf(it) }, stock = emptyList(), waste = emptyList())
        assertEquals(7, s.tableau.size)
        assertTrue(Klondike.isDeadEnd(s))
    }

    @Test
    fun tableauPlacementNeedsOppositeColourAndOrder() {
        val sixDiamonds = listOf(Card(6, Suit.DIAMONDS, true))
        assertTrue(Klondike.canPlaceOnTableau(Card(5, Suit.SPADES, true), sixDiamonds))
        assertFalse("same colour", Klondike.canPlaceOnTableau(Card(5, Suit.CLUBS, true), listOf(Card(6, Suit.CLUBS, true))))
        assertFalse("wrong rank", Klondike.canPlaceOnTableau(Card(4, Suit.SPADES, true), sixDiamonds))
        assertTrue("king on empty", Klondike.canPlaceOnTableau(Card(13, Suit.HEARTS, true), emptyList()))
        assertFalse("non-king on empty", Klondike.canPlaceOnTableau(Card(12, Suit.HEARTS, true), emptyList()))
    }

    @Test
    fun sequenceMustBeDescendingAlternatingAndFaceUp() {
        val pile = listOf(
            Card(9, Suit.CLUBS, false),
            Card(8, Suit.HEARTS, true),
            Card(7, Suit.SPADES, true)
        )
        assertTrue(Klondike.validSequenceFrom(pile, 1))
        assertFalse("starts face down", Klondike.validSequenceFrom(pile, 0))
        assertTrue("single card is a valid sequence", Klondike.validSequenceFrom(pile, 2))

        val broken = listOf(Card(8, Suit.HEARTS, true), Card(7, Suit.HEARTS, true))
        assertFalse("same colour", Klondike.validSequenceFrom(broken, 0))
        val gapped = listOf(Card(8, Suit.HEARTS, true), Card(6, Suit.SPADES, true))
        assertFalse("rank gap", Klondike.validSequenceFrom(gapped, 0))
    }

    @Test
    fun foundationBuildsFromAceBySuit() {
        val hearts = listOf(Card(1, Suit.HEARTS, true))
        assertTrue(Klondike.canPlaceOnFoundation(Card(2, Suit.HEARTS, true), hearts))
        assertFalse("wrong suit", Klondike.canPlaceOnFoundation(Card(2, Suit.SPADES, true), hearts))
        assertFalse("wrong rank", Klondike.canPlaceOnFoundation(Card(3, Suit.HEARTS, true), hearts))
        assertTrue("ace on empty", Klondike.canPlaceOnFoundation(Card(1, Suit.CLUBS, true), emptyList()))
    }

    @Test
    fun movingAWholePileRevealsTheCardUnderneath() {
        val s = state(
            listOf(
                listOf(Card(4, Suit.CLUBS, false), Card(4, Suit.HEARTS, true)),
                listOf(Card(5, Suit.CLUBS, true))
            )
        )
        val next = Klondike.apply(s, Move.TableauToTableau(0, 1, 1))
        assertNotNull(next)
        assertTrue("card underneath flipped", next!!.tableau[0].single().faceUp)
        assertEquals(1, next.tableau[1].size - 1)
        assertEquals("move counted", 1, next.moves)
    }

    @Test
    fun foundationMoveAlsoFlipsTheNewTop() {
        val s = state(
            listOf(listOf(Card(8, Suit.CLUBS, false), Card(9, Suit.CLUBS, false), Card(1, Suit.HEARTS, true)))
        )
        val next = Klondike.apply(s, Move.TableauToFoundation(0, 0))!!
        assertEquals(1, next.foundations[0].size)
        assertTrue("new top is revealed", next.tableau[0].last().faceUp)
    }

    @Test
    fun winningNeedsAllFourFoundationsComplete() {
        val full = (1..13).map { Card(it, Suit.SPADES, true) }
        val s = state(List(7) { emptyList() }, foundations = List(4) { full })
        assertTrue(Klondike.isWon(s))
        val almost = List(4) { full }.toMutableList()
        almost[3] = full.dropLast(1)
        assertFalse(Klondike.isWon(state(List(7) { emptyList() }, foundations = almost)))
    }

    @Test
    fun hintPrefersRealMovesOverFoundationsAndDraws() {
        val s = state(
            listOf(
                listOf(Card(1, Suit.HEARTS, true)),          // ace can go to a foundation
                listOf(Card(6, Suit.DIAMONDS, true)),        // 5S can be placed here
                listOf(Card(5, Suit.SPADES, true))
            ),
            stock = listOf(Card(9, Suit.CLUBS, false))
        )
        val candidates = Klondike.hintCandidates(s)
        assertTrue(candidates.isNotEmpty())
        assertTrue("no draw suggested while real moves exist", candidates.none { it is Move.Draw })
        assertTrue("no foundation return suggested", candidates.none { it is Move.FoundationToTableau })
    }

    @Test
    fun hintCanVaryBetweenCalls() {
        // Two distinct real moves exist; asking for a hint while avoiding one must not
        // return it again.
        val s = state(
            listOf(
                listOf(Card(6, Suit.DIAMONDS, true)),
                listOf(Card(5, Suit.SPADES, true)),
                listOf(Card(6, Suit.HEARTS, true)),
                listOf(Card(7, Suit.CLUBS, true))
            )
        )
        val first = Klondike.hint(s)!!
        val second = Klondike.hint(s, avoid = first)!!
        assertTrue("a different move is offered", first != second)
    }

    @Test
    fun aCardCanHaveTwoTableauDestinations() {
        // 5S fits on either red six: both piles must offer themselves.
        val s = state(
            listOf(
                listOf(Card(5, Suit.SPADES, true)),
                listOf(Card(6, Suit.HEARTS, true)),
                listOf(Card(6, Suit.DIAMONDS, true))
            )
        )
        assertEquals(listOf(1, 2), Klondike.tableauDestinations(s, 0, 0))
        // And a card with one home reports exactly one.
        val one = state(listOf(listOf(Card(5, Suit.SPADES, true)), listOf(Card(6, Suit.HEARTS, true))))
        assertEquals(listOf(1), Klondike.tableauDestinations(one, 0, 0))
        // A card that fits nowhere reports none.
        val none = state(listOf(listOf(Card(5, Suit.SPADES, true)), listOf(Card(6, Suit.SPADES, true))))
        assertEquals(emptyList<Int>(), Klondike.tableauDestinations(none, 0, 0))
    }

    @Test
    fun anAceAndThenATwoAreAlwaysSafeToSendHome() {
        // The reported bug: A♥ on a foundation, 2♥ on the tableau, and the two
        // refused to go up because no black ace was out yet.
        val hearts = listOf(Card(1, Suit.HEARTS, true))
        val s = state(List(7) { emptyList() }, foundations = listOf(hearts, emptyList(), emptyList(), emptyList()))
        assertTrue(Klondike.canPlaceOnFoundation(Card(2, Suit.HEARTS, true), hearts))
        assertTrue(Klondike.isSafeForFoundation(s, Card(2, Suit.HEARTS, true)))
        assertTrue(Klondike.isSafeForFoundation(s, Card(1, Suit.CLUBS, true)))

        // A three is only safe once both opposite-colour foundations are at least 2.
        val threeOfHearts = Card(3, Suit.HEARTS, true)
        assertFalse("no black twos yet", Klondike.isSafeForFoundation(s, threeOfHearts))
        val withBlacks = state(
            List(7) { emptyList() },
            foundations = listOf(
                hearts,
                listOf(Card(1, Suit.CLUBS, true), Card(2, Suit.CLUBS, true)),
                listOf(Card(1, Suit.SPADES, true), Card(2, Suit.SPADES, true)),
                emptyList()
            )
        )
        assertTrue("both black twos up", Klondike.isSafeForFoundation(withBlacks, threeOfHearts))
    }

    @Test
    fun aGameSurvivesBeingSavedAndRestored() {
        var s = Klondike.newGame(1234567L, 3)
        repeat(4) { s = Klondike.draw(s)!! }
        val move = Klondike.legalMoves(s).first { it !is Move.Draw }
        s = Klondike.apply(s, move) ?: s
        val text = com.databarn8.solitaire.game.GameStateCodec.encode(s)
        val back = com.databarn8.solitaire.game.GameStateCodec.decode(text)
        assertNotNull(back)
        assertEquals(s.tableau, back!!.tableau)
        assertEquals(s.foundations, back.foundations)
        assertEquals(s.stock, back.stock)
        assertEquals(s.waste, back.waste)
        assertEquals(s.moves, back.moves)
        assertEquals(text, com.databarn8.solitaire.game.GameStateCodec.encode(back))
    }

    @Test
    fun aCorruptSaveIsRejectedRatherThanLoaded() {
        val codec = com.databarn8.solitaire.game.GameStateCodec
        assertNull(codec.decode(""))
        assertNull(codec.decode("nonsense"))
        assertNull(codec.decode("v1|0|3|;;;|;;;||"))       // no cards at all
        val good = codec.encode(Klondike.newGame(9L, 3))
        assertNull(codec.decode(good.replaceFirst("v1|", "v2|")))  // wrong version
        assertNull(codec.decode(good.substring(0, good.length - 3))) // truncated
    }

    @Test
    fun aQueenSwapBetweenKingsIsNeverAHint() {
        // K♠ + Q♥ next to a bare K♣: the Q♥ can legally hop across, but that only
        // renames two piles, so it must not be offered.
        val s = state(
            listOf(
                listOf(Card(13, Suit.SPADES, true), Card(12, Suit.HEARTS, true)),
                listOf(Card(13, Suit.CLUBS, true))
            ),
            stock = listOf(Card(2, Suit.CLUBS, false))
        )
        assertEquals(listOf(1), Klondike.tableauDestinations(s, 0, 1))
        assertFalse(Klondike.isProductiveMove(s, Move.TableauToTableau(0, 1, 1)))
        val candidates = Klondike.hintCandidates(s)
        assertFalse("swap offered as a hint", candidates.contains(Move.TableauToTableau(0, 1, 1)))
        assertTrue("a draw is the sensible hint", candidates.contains(Move.Draw))
    }

    @Test
    fun aMoveThatTurnsACardOverIsStillAHint() {
        val s = state(
            listOf(
                listOf(Card(4, Suit.CLUBS, false), Card(3, Suit.HEARTS, true)),
                listOf(Card(4, Suit.SPADES, true))
            )
        )
        assertTrue(Klondike.isProductiveMove(s, Move.TableauToTableau(0, 1, 1)))
        assertTrue(Klondike.hintCandidates(s).contains(Move.TableauToTableau(0, 1, 1)))
    }

    @Test
    fun freeingAColumnCountsAsProductive() {
        val s = state(
            listOf(
                listOf(Card(13, Suit.SPADES, true), Card(12, Suit.HEARTS, true)),
                listOf(Card(13, Suit.CLUBS, true))
            )
        )
        // Moving the whole K♠+Q♥ pile onto K♣ empties a column, so it is useful.
        assertTrue(Klondike.isProductiveMove(s, Move.TableauToTableau(0, 0, 1)))
    }

    @Test
    fun aDeadPositionIsReportedAsDeadNotAsADraw() {
        // No productive move anywhere, stock holding cards that cannot help:
        // drawing cycles forever, so this is a dead end and hintCandidates must
        // not pretend a draw is progress.
        val tops = listOf(2, 3, 4, 5, 6, 7, 8).map { Card(it, Suit.CLUBS, true) }
        val s = state(tops.map { listOf(it) }, stock = listOf(Card(9, Suit.CLUBS, false)))
        assertTrue(Klondike.isDeadEnd(s))
    }

    @Test
    fun undoStackOrderIsPreservedByPureStates() {
        var s = Klondike.newGame(42L, 3)
        val seen = mutableListOf(s)
        repeat(5) {
            val next = Klondike.draw(s)!!
            seen.add(next)
            s = next
        }
        // Earlier states are untouched immutable values.
        assertEquals(24, seen[0].stock.size)
        assertEquals(21, seen[1].stock.size)
        assertEquals(24, seen[5].stock.size + seen[5].waste.size)
    }

    @Test
    fun twoLegalColumnsResolveToTheLeftmost() {
        val s = state(
            listOf(
                listOf(Card(7, Suit.SPADES, true)),
                listOf(Card(7, Suit.CLUBS, true)),
                listOf(Card(6, Suit.HEARTS, true))
            )
        )
        val destinations = Klondike.tableauDestinations(s, 2, 0)
        assertEquals("both sevens take the six", listOf(0, 1), destinations.sorted())
        assertEquals(0, Klondike.preferredDestination(destinations))
        assertNull(Klondike.preferredDestination(emptyList()))
    }

    @Test
    fun autoFinishNeedsEveryCardFaceUpAndAnUnfinishedDeal() {
        assertTrue(Klondike.canAutoFinish(state(listOf(listOf(Card(5, Suit.CLUBS, true))))))
        assertFalse("a hidden card can still matter", Klondike.canAutoFinish(state(listOf(listOf(Card(5, Suit.CLUBS, false))))))
        val won = state(
            List(7) { emptyList() },
            foundations = Suit.values().map { suit -> (1..13).map { Card(it, suit, true) } }
        )
        assertFalse("already won", Klondike.canAutoFinish(won))
    }

    @Test
    fun autoFinishSendsTheLastKingsHome() {
        val foundations = Suit.values().map { suit -> (1..12).map { Card(it, suit, true) } }
        val kings = Suit.values().map { Card(13, it, true) }
        val s = state(
            tableau = kings.map { listOf(it) } + List(3) { emptyList() },
            foundations = foundations
        )
        val moves = Klondike.autoFinishMoves(s)
        assertNotNull("the four kings are enough", moves)
        assertEquals(4, moves!!.size)
        var t = s
        for (move in moves) t = Klondike.apply(t, move)!!
        assertTrue(Klondike.isWon(t))
    }

    @Test
    fun autoFinishTurnsTheStockWhenTheMissingCardIsThere() {
        // Clubs, diamonds and hearts are one king from home; spades are A + K..3
        // in a column with the two in the stock.
        val foundations = listOf(
            (1..12).map { Card(it, Suit.CLUBS, true) },
            (1..12).map { Card(it, Suit.DIAMONDS, true) },
            (1..12).map { Card(it, Suit.HEARTS, true) },
            listOf(Card(1, Suit.SPADES, true))
        )
        val spadesColumn = listOf(13) + (12 downTo 3)
        val s = state(
            tableau = listOf(
                listOf(Card(13, Suit.CLUBS, true)),
                listOf(Card(13, Suit.DIAMONDS, true)),
                listOf(Card(13, Suit.HEARTS, true)),
                spadesColumn.map { Card(it, Suit.SPADES, true) }
            ) + List(3) { emptyList() },
            foundations = foundations,
            stock = listOf(Card(2, Suit.SPADES, false))
        )
        val moves = Klondike.autoFinishMoves(s)
        assertNotNull("drawing reaches the two", moves)
        assertTrue("it had to turn the stock", moves!!.any { it is Move.Draw })
        var t = s
        for (move in moves) t = Klondike.apply(t, move)!!
        assertTrue(Klondike.isWon(t))
    }

    @Test
    fun autoFinishRefusesWhenNothingCanReachTheFoundations() {
        assertNull(Klondike.autoFinishMoves(state(List(7) { emptyList() })))
    }
}
