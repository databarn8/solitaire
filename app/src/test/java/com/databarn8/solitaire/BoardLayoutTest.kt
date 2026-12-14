package com.databarn8.solitaire

import androidx.compose.ui.unit.dp
import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.Suit
import com.databarn8.solitaire.ui.pileOffsets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The tableau fan is the touch target for every card above the bottom one, so
 * its step is pinned here: a fully open pile must give each card a tall strip.
 */
class BoardLayoutTest {

    private val cardH = 100.dp

    private fun openPile(n: Int) = List(n) { Card(13 - it, Suit.CLUBS, true) }

    @Test
    fun anOpenPileFansWideWhenThereIsRoom() {
        val offsets = pileOffsets(openPile(6), cardH, available = 800.dp)
        val step = (offsets[1] - offsets[0]).value
        assertEquals("0.38 of the card height", 38f, step, 0.01f)
        // The whole fan still fits.
        assertTrue((offsets.last() + cardH).value <= 800f)
    }

    @Test
    fun aLongOpenPileStillFitsTheColumn() {
        val offsets = pileOffsets(openPile(13), cardH, available = 400.dp)
        assertTrue("fan bottom within the column", (offsets.last() + cardH).value <= 400.01f)
        val step = (offsets[1] - offsets[0]).value
        assertTrue("still a usable strip", step >= 20f)
    }

    @Test
    fun hiddenCardsStayCompact() {
        val pile = listOf(
            Card(9, Suit.CLUBS, false),
            Card(8, Suit.HEARTS, false),
            Card(7, Suit.SPADES, true)
        )
        val offsets = pileOffsets(pile, cardH, available = 800.dp)
        assertEquals("0.10 for a hidden card", 10f, (offsets[1] - offsets[0]).value, 0.01f)
        assertEquals(10f, (offsets[2] - offsets[1]).value, 0.01f)
    }

    @Test
    fun oneCardHasNoStep() {
        val offsets = pileOffsets(openPile(1), cardH, available = 800.dp)
        assertEquals(1, offsets.size)
        assertEquals(0f, offsets[0].value, 0.01f)
    }
}
