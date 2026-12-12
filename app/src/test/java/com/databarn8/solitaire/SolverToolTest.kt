package com.databarn8.solitaire

import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Solver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SolverToolTest {

    @Test
    fun dealShapeIsCorrect() {
        for (seed in 1L..50L) {
            val s = Klondike.newGame(seed, 3)
            assertEquals(7, s.tableau.size)
            s.tableau.forEachIndexed { i, pile ->
                assertEquals("pile $i size", i + 1, pile.size)
                assertTrue("top of pile $i is face up", pile.last().faceUp)
                pile.dropLast(1).forEach { assertTrue("hidden card face down", !it.faceUp) }
            }
            assertEquals("stock size", 52 - 28, s.stock.size)
            assertTrue("stock face down", s.stock.none { it.faceUp })
            assertTrue("waste empty", s.waste.isEmpty())
            val all = s.tableau.flatten() + s.stock
            assertEquals("52 distinct cards", 52, all.toSet().size)
        }
    }

    @Test
    fun drawThreeMovesCardsAndRecycles() {
        var s = Klondike.newGame(7L, 3)
        val before = s.stock.size
        s = Klondike.draw(s)!!
        assertEquals(before - 3, s.stock.size)
        assertEquals(3, s.waste.size)
        assertTrue(s.waste.all { it.faceUp })

        // Drain the stock completely, then one more draw recycles the waste.
        while (s.stock.isNotEmpty()) s = Klondike.draw(s)!!
        assertEquals(24, s.waste.size)
        val firstPass = s.waste.map { it.label }
        val recycled = Klondike.draw(s)!!
        assertEquals(24, recycled.stock.size)
        assertTrue(recycled.waste.isEmpty())
        assertTrue(recycled.stock.none { it.faceUp })
        assertEquals(1, recycled.passes)

        // A second pass draws the same cards in the same order (unlimited passes work).
        var cycled = recycled
        while (cycled.stock.isNotEmpty()) cycled = Klondike.draw(cycled)!!
        assertEquals(firstPass, cycled.waste.map { it.label })
        assertEquals(1, cycled.passes)
    }

    @Test
    fun deadEndDetectsNoProgressCycle() {
        // A fresh deal always has moves.
        assertTrue(!Klondike.isDeadEnd(Klondike.newGame(11L, 3)))
    }

    /** Measurement only. Run with GEN_STATS=1. */
    @Test
    fun measureWinRate() {
        if (System.getenv("GEN_STATS") == null) return
        val n = System.getenv("GEN_STATS_N")?.toIntOrNull() ?: 20
        val timeMs = System.getenv("GEN_STATS_MS")?.toLongOrNull() ?: 3000L
        val budget = System.getenv("GEN_STATS_NODES")?.toIntOrNull() ?: 300_000
        val rnd = kotlin.random.Random(987654321L)
        var wins = 0
        var unknown = 0
        var lost = 0
        val t0 = System.currentTimeMillis()
        var totalNodes = 0L
        repeat(n) { i ->
            val seed = rnd.nextLong()
            val state = Klondike.newGame(seed, 3)
            var best: Solver.Result? = null
            for (round in 0 until 2) {
                val r = Solver.solve(state, budget, timeMs, shuffleSeed = rnd.nextLong() + round)
                if (r.status == Solver.Status.WON) { best = r; break }
                if (best == null || r.nodes > best!!.nodes) best = r
            }
            totalNodes += best!!.nodes
            when (best!!.status) {
                Solver.Status.WON -> wins++
                Solver.Status.LOST -> lost++
                Solver.Status.UNKNOWN -> unknown++
            }
            println("deal ${i + 1}: ${best!!.status} nodes=${best!!.nodes} turns=${best!!.path.size}")
        }
        val secs = (System.currentTimeMillis() - t0) / 1000.0
        println("=== $n deals in $secs s, avg nodes ${totalNodes / n}")
        println("=== WON $wins  LOST $lost  UNKNOWN $unknown  (win rate ${100.0 * wins / n}%)")
    }

    /** Finds a seed whose opening deal has a card with two or more destinations. */
    @Test
    fun findTwoDestinationSeed() {
        if (System.getenv("GEN_PROBE") == null) return
        val seeds = File("src/main/assets/winnable_seeds.txt").readLines()
            .mapNotNull { it.trim().toLongOrNull() }
        for (seed in seeds) {
            val st = Klondike.newGame(seed, 3)
            for (p in 0 until 7) {
                val pile = st.tableau[p]
                if (pile.isEmpty()) continue
                val idx = pile.lastIndex
                if (!pile[idx].faceUp) continue
                val dests = Klondike.tableauDestinations(st, p, idx)
                if (dests.size >= 2) {
                    println("SEED $seed pile $p card ${pile[idx].label} -> $dests")
                    return
                }
            }
        }
        println("SEED none found")
    }

    /** Finds a seed whose opening deal shows an ace and the matching two. */
    @Test
    fun findAceTwoSeed() {
        if (System.getenv("GEN_PROBE2") == null) return
        val seeds = File("src/main/assets/winnable_seeds.txt").readLines()
            .mapNotNull { it.trim().toLongOrNull() }
        for (seed in seeds) {
            val st = Klondike.newGame(seed, 3)
            val tops = (0 until 7).mapNotNull { p ->
                st.tableau[p].lastOrNull()?.let { if (it.faceUp) p to it else null }
            }
            for ((ap, ac) in tops) {
                if (ac.rank != 1) continue
                for ((bp, bc) in tops) {
                    if (bp == ap) continue
                    if (bc.rank == 2 && bc.suit == ac.suit) {
                        println("SEED $seed ace ${ac.label} pile $ap / two ${bc.label} pile $bp")
                        return
                    }
                }
            }
        }
        println("SEED none")
    }

    /** Generates app/src/main/assets/winnable_seeds.txt. Run with GEN_SEEDS=1. */
    @Test
    fun generateWinnableSeeds() {
        if (System.getenv("GEN_SEEDS") == null) return
        val target = System.getenv("GEN_SEEDS_N")?.toIntOrNull() ?: 200
        val totalBudgetMs = (System.getenv("GEN_SEEDS_BUDGET_S")?.toLongOrNull() ?: 600L) * 1000
        val rnd = kotlin.random.Random(20261212L)
        val seeds = ArrayList<Long>(target)
        val t0 = System.currentTimeMillis()
        var tried = 0
        while (seeds.size < target && System.currentTimeMillis() - t0 < totalBudgetMs) {
            val seed = rnd.nextLong()
            tried++
            val state = Klondike.newGame(seed, 3)
            val found = (0 until 3).any { round ->
                Solver.solve(state, 600_000, 6_000, shuffleSeed = rnd.nextLong() + round).status == Solver.Status.WON
            }
            if (found) {
                seeds.add(seed)
                println("verified ${seeds.size}/$target (tried $tried)")
            }
        }
        val out = File("src/main/assets/winnable_seeds.txt")
        out.parentFile.mkdirs()
        out.writeText(seeds.joinToString("\n") + "\n")
        println("=== wrote ${seeds.size} verified seeds from $tried deals in " +
            "${(System.currentTimeMillis() - t0) / 1000} s")
    }
}
