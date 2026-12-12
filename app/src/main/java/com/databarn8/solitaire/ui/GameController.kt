package com.databarn8.solitaire.ui

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.databarn8.solitaire.game.GameState
import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Move
import com.databarn8.solitaire.game.Solver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class GameMode { CLASSIC, WINNABLE }

/** What the solver knows about the deal as it was dealt. */
enum class DealVerdict { CHECKING, WINNABLE, UNWINNABLE, UNKNOWN }

sealed class Selection {
    data class Tableau(val pile: Int, val index: Int) : Selection()
    object Waste : Selection()
    data class Foundation(val pile: Int) : Selection()
}

sealed class GameDialog {
    object Won : GameDialog()
    object DeadEnd : GameDialog()
    data class Message(val title: String, val text: String) : GameDialog()
}

class GameController(
    private val scope: CoroutineScope,
    private val winnableSeeds: LongArray,
    private val prefs: SharedPreferences
) {
    var mode by mutableStateOf(GameMode.CLASSIC)
        private set
    var state by mutableStateOf(Klondike.newGame(1L))
        private set
    var history by mutableStateOf(listOf<GameState>())
        private set
    var selection by mutableStateOf<Selection?>(null)
    var hint by mutableStateOf<Move?>(null)
        private set
    var hintText by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var dialog by mutableStateOf<GameDialog?>(null)
        private set
    var errors by mutableStateOf(0)
        private set
    var dealVerdict by mutableStateOf<DealVerdict?>(null)
        private set

    private var currentSeed: Long = 1L
    @Volatile
    private var cancelFlag = false
    private var lastTapPile = -1
    private var lastTapIndex = -1
    private var lastTapTime = 0L

    val hasBundledSeeds: Boolean get() = winnableSeeds.isNotEmpty()
    val canUndo: Boolean get() = history.isNotEmpty()

    fun startFirstGame() {
        mode = when {
            prefs.getString("mode", "W") == "C" -> GameMode.CLASSIC
            winnableSeeds.isNotEmpty() -> GameMode.WINNABLE
            else -> GameMode.CLASSIC
        }
        newGame(mode)
    }

    fun newGame(useMode: GameMode = mode) {
        cancelFlag = true
        mode = useMode
        dealVerdict = null
        prefs.edit().putString("mode", if (useMode == GameMode.WINNABLE) "W" else "C").apply()
        selection = null
        hint = null
        hintText = null
        dialog = null
        errors = 0
        if (useMode == GameMode.WINNABLE) {
            if (winnableSeeds.isNotEmpty()) {
                dealVerified()
            } else {
                searchAndDeal()
            }
        } else {
            dealRandom()
        }
    }

    fun restart() {
        history = emptyList()
        selection = null
        hint = null
        hintText = null
        dialog = null
        errors = 0
        state = Klondike.newGame(currentSeed, 3)
        if (mode == GameMode.WINNABLE && hasBundledSeeds) {
            dealVerdict = DealVerdict.WINNABLE
        } else {
            checkDealInBackground()
        }
    }

    private fun dealRandom() {
        val seed = kotlin.random.Random.Default.nextLong()
        currentSeed = seed
        state = Klondike.newGame(seed, 3)
        history = emptyList()
        checkDealInBackground()
    }

    /**
     * Checks the freshly dealt position quietly, so a deal with no solution can be
     * named before the player invests moves in it. Runs off the UI thread.
     */
    private fun checkDealInBackground() {
        val snapshot = state
        val mySeed = currentSeed
        dealVerdict = DealVerdict.CHECKING
        scope.launch {
            val r = withContext(Dispatchers.Default) {
                Solver.solve(snapshot, nodeBudget = 400_000, timeMs = 9_000)
            }
            if (currentSeed != mySeed) return@launch
            dealVerdict = when (r.status) {
                Solver.Status.WON -> DealVerdict.WINNABLE
                Solver.Status.LOST -> DealVerdict.UNWINNABLE
                else -> DealVerdict.UNKNOWN
            }
        }
    }

    private fun dealVerified() {
        var seed = winnableSeeds.random()
        if (winnableSeeds.size > 1 && seed == currentSeed) {
            seed = winnableSeeds.random()
            if (seed == currentSeed) seed = winnableSeeds[(winnableSeeds.indexOf(currentSeed) + 1) % winnableSeeds.size]
        }
        currentSeed = seed
        state = Klondike.newGame(seed, 3)
        history = emptyList()
        // These seeds were verified with the same rules offline: a solution exists.
        dealVerdict = DealVerdict.WINNABLE
    }

    private fun searchAndDeal() {
        busy = "Finding a winnable deal…"
        cancelFlag = false
        scope.launch {
            val seed = withContext(Dispatchers.Default) {
                Solver.findWinnableSeed(3, attempts = 30, nodeBudget = 400_000, timeMs = 5_000, stop = { cancelFlag })
            }
            busy = null
            if (seed != null) {
                currentSeed = seed
                state = Klondike.newGame(seed, 3)
                history = emptyList()
                dealVerdict = DealVerdict.WINNABLE
            } else {
                dialog = GameDialog.Message(
                    "No verified deal found",
                    "The search budget ran out before a winnable deal was proven. " +
                        "Start a classic random deal, or try again."
                )
            }
        }
    }

    fun cancelBusy() {
        cancelFlag = true
    }

    fun dismissDialog() {
        dialog = null
    }

    // ---------------------------------------------------------------- moves

    fun tapStock() {
        if (busy != null) return
        selection = null
        hint = null
        hintText = null
        val next = Klondike.draw(state) ?: return
        push(next)
    }

    fun tapPile(pile: Int) {
        if (busy != null) return
        val sel = selection
        if (sel != null) {
            val move = moveToPile(sel, pile)
            if (move != null) {
                applyMove(move)
                return
            }
        }
        selection = null
    }

    fun tapCard(pile: Int, index: Int) {
        if (busy != null) return
        val cards = state.tableau[pile]
        val card = cards.getOrNull(index) ?: return

        // Double tap on the same card sends it to a foundation when legal.
        val now = System.currentTimeMillis()
        val doubleTap = pile == lastTapPile && index == lastTapIndex && now - lastTapTime < 400
        lastTapPile = pile
        lastTapIndex = index
        lastTapTime = now
        if (doubleTap && index == cards.lastIndex && card.faceUp) {
            val foundation = foundationFor(card)
            if (foundation != null) {
                applyMove(Move.TableauToFoundation(pile, foundation))
                return
            }
        }

        val sel = selection
        if (sel != null) {
            if (sel is Selection.Tableau && sel.pile == pile && sel.index == index) {
                selection = null
                return
            }
            val move = moveToPile(sel, pile)
            if (move != null) {
                applyMove(move)
                return
            }
        }
        selection = if (card.faceUp && Klondike.validSequenceFrom(cards, index)) {
            Selection.Tableau(pile, index)
        } else {
            null
        }
    }

    fun tapWaste() {
        if (busy != null) return
        val top = state.waste.lastOrNull() ?: return
        val now = System.currentTimeMillis()
        val doubleTap = lastTapPile == -2 && now - lastTapTime < 400
        lastTapPile = -2
        lastTapIndex = -1
        lastTapTime = now
        if (doubleTap) {
            val foundation = foundationFor(top)
            if (foundation != null) {
                applyMove(Move.WasteToFoundation(foundation))
                return
            }
        }
        selection = if (selection is Selection.Waste) null else Selection.Waste
    }

    fun tapFoundation(pile: Int) {
        if (busy != null) return
        val sel = selection
        if (sel != null) {
            val move = when (sel) {
                is Selection.Tableau ->
                    if (sel.index == state.tableau[sel.pile].lastIndex) {
                        Move.TableauToFoundation(sel.pile, pile)
                    } else null
                is Selection.Waste -> Move.WasteToFoundation(pile)
                is Selection.Foundation -> null
            }
            if (move != null && Klondike.apply(state, move) != null) {
                applyMove(move)
                return
            }
        }
        selection = if (state.foundations[pile].isNotEmpty()) Selection.Foundation(pile) else null
    }

    private fun foundationFor(card: com.databarn8.solitaire.game.Card): Int? {
        for (f in state.foundations.indices) {
            if (Klondike.canPlaceOnFoundation(card, state.foundations[f])) return f
        }
        return null
    }

    private fun moveToPile(sel: Selection, pile: Int): Move? = when (sel) {
        is Selection.Tableau -> {
            if (sel.pile == pile) null
            else {
                val move = Move.TableauToTableau(sel.pile, sel.index, pile)
                if (Klondike.apply(state, move) != null) move else null
            }
        }
        is Selection.Waste -> {
            val move = Move.WasteToTableau(pile)
            if (Klondike.apply(state, move) != null) move else null
        }
        is Selection.Foundation -> {
            val move = Move.FoundationToTableau(sel.pile, pile)
            if (Klondike.apply(state, move) != null) move else null
        }
    }

    fun applyMove(move: Move) {
        val next = Klondike.apply(state, move) ?: run { errors += 1; return }
        push(next)
    }

    private fun push(next: GameState) {
        history = history + state
        state = next
        selection = null
        hint = null
        hintText = null
        when {
            Klondike.isWon(state) -> dialog = GameDialog.Won
            Klondike.isDeadEnd(state) -> dialog = GameDialog.DeadEnd
        }
    }

    fun undo() {
        if (history.isEmpty()) return
        state = history.last()
        history = history.dropLast(1)
        selection = null
        hint = null
        hintText = null
        dialog = null
    }

    // ---------------------------------------------------------------- hints

    fun showHint() {
        if (busy != null) return
        val move = Klondike.hint(state, hint)
        if (move == null) {
            dialog = GameDialog.DeadEnd
            return
        }
        hint = move
        hintText = Klondike.describe(state, move)
    }

    // ------------------------------------------------------- winnability

    fun checkWinnability() {
        if (busy != null) return
        val snapshot = state
        busy = "Searching for a full solution…"
        cancelFlag = false
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                Solver.solve(snapshot, nodeBudget = 500_000, timeMs = 15_000, stop = { cancelFlag })
            }
            busy = null
            dealVerdict = when (result.status) {
                Solver.Status.WON -> DealVerdict.WINNABLE
                Solver.Status.LOST -> DealVerdict.UNWINNABLE
                else -> DealVerdict.UNKNOWN
            }
            val text = when (result.status) {
                Solver.Status.WON ->
                    "The game can still be won from here.\n\n" +
                        "A full solution was found in ${result.path.size} moves."
                Solver.Status.LOST ->
                    "The game cannot be won from here.\n\n" +
                        "The whole search space was examined (${result.nodes} positions) " +
                        "with no winning line. Start a new game."
                Solver.Status.UNKNOWN ->
                    "Not proven either way.\n\n" +
                        "The search stopped after ${result.nodes} positions (budget reached). " +
                        "It may still be winnable."
            }
            val title = when (result.status) {
                Solver.Status.WON -> "Winnable"
                Solver.Status.LOST -> "Unwinnable"
                Solver.Status.UNKNOWN -> "Unknown"
            }
            dialog = GameDialog.Message(title, text)
        }
    }

}
