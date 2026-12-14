package com.databarn8.solitaire.ui

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.GameState
import com.databarn8.solitaire.game.GameStateCodec
import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Move
import com.databarn8.solitaire.game.Solver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
    private companion object {
        const val PREF_STATE = "saved_state"
        const val PREF_SEED = "saved_seed"
        const val PREF_VERDICT = "saved_verdict"
        const val PREF_SCORE = "saved_score"
        const val PREF_ELAPSED = "saved_elapsed"
    }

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
    var flash by mutableStateOf<String?>(null)
        private set
    var busy by mutableStateOf<String?>(null)
        private set
    var dialog by mutableStateOf<GameDialog?>(null)
        private set
    var errors by mutableStateOf(0)
        private set
    var dealVerdict by mutableStateOf<DealVerdict?>(null)
        private set
    var score by mutableStateOf(0)
        private set
    var elapsed by mutableStateOf(0)
        private set

    init {
        // A simple game clock: one tick a second while the deal is unfinished.
        scope.launch {
            while (true) {
                delay(1000)
                if (dialog != GameDialog.Won) elapsed += 1
            }
        }
    }

    private var currentSeed: Long = 1L
    @Volatile
    private var cancelFlag = false

    val hasBundledSeeds: Boolean get() = winnableSeeds.isNotEmpty()
    val canUndo: Boolean get() = history.isNotEmpty()

    /** Nothing is face down, so the rest of the deal can be played out. */
    val canAutoFinish: Boolean get() = Klondike.canAutoFinish(state)

    /**
     * Sends every remaining card to its foundation, keeping each step on the
     * undo stack. Only offered when no card is hidden.
     */
    fun autoFinish() {
        if (busy != null) return
        val moves = Klondike.autoFinishMoves(state)
        if (moves == null) {
            say("The rest cannot be finished automatically")
            return
        }
        if (moves.isEmpty()) return
        var s = state
        var gained = 0
        for (move in moves) {
            val next = Klondike.apply(s, move) ?: break
            history = history + s
            if (move is Move.TableauToFoundation || move is Move.WasteToFoundation) gained += 10
            s = next
        }
        state = s
        score = (score + gained).coerceAtLeast(0)
        selection = null
        hint = null
        hintText = null
        flash = null
        if (Klondike.isWon(state)) {
            score += 700
            dialog = GameDialog.Won
        }
        persist()
    }

    fun startFirstGame() {
        mode = when {
            prefs.getString("mode", "W") == "C" -> GameMode.CLASSIC
            winnableSeeds.isNotEmpty() -> GameMode.WINNABLE
            else -> GameMode.CLASSIC
        }
        val restored = prefs.getString(PREF_STATE, null)?.let { GameStateCodec.decode(it) }
        if (restored != null && !Klondike.isWon(restored)) {
            state = restored
            currentSeed = prefs.getLong(PREF_SEED, 0L)
            history = emptyList()
            score = prefs.getInt(PREF_SCORE, 0)
            elapsed = prefs.getInt(PREF_ELAPSED, 0)
            dealVerdict = prefs.getInt(PREF_VERDICT, -1).let {
                if (it in DealVerdict.values().indices) DealVerdict.values()[it] else null
            }
            if (dealVerdict == null || dealVerdict == DealVerdict.CHECKING) {
                if (mode == GameMode.WINNABLE && hasBundledSeeds) {
                    dealVerdict = DealVerdict.WINNABLE
                } else {
                    checkDealInBackground()
                }
            }
            return
        }
        newGame(mode)
    }

    /** Keeps the game on disk so closing the app does not lose it. */
    private fun persist() {
        prefs.edit()
            .putString(PREF_STATE, GameStateCodec.encode(state))
            .putLong(PREF_SEED, currentSeed)
            .putInt(PREF_VERDICT, dealVerdict?.ordinal ?: -1)
            .putInt(PREF_SCORE, score)
            .putInt(PREF_ELAPSED, elapsed)
            .apply()
    }

    fun newGame(useMode: GameMode = mode) {
        cancelFlag = true
        mode = useMode
        dealVerdict = null
        prefs.edit().putString("mode", if (useMode == GameMode.WINNABLE) "W" else "C").apply()
        selection = null
        hint = null
        hintText = null
        flash = null
        dialog = null
        errors = 0
        score = 0
        elapsed = 0
        if (useMode == GameMode.WINNABLE) {
            if (winnableSeeds.isNotEmpty()) dealVerified() else searchAndDeal()
        } else {
            dealRandom()
        }
    }

    fun restart() {
        history = emptyList()
        score = 0
        elapsed = 0
        selection = null
        hint = null
        hintText = null
        flash = null
        dialog = null
        errors = 0
        state = Klondike.newGame(currentSeed, 3)
        if (mode == GameMode.WINNABLE && hasBundledSeeds) {
            dealVerdict = DealVerdict.WINNABLE
        } else {
            checkDealInBackground()
        }
        persist()
    }

    private fun dealRandom() {
        val seed = kotlin.random.Random.Default.nextLong()
        currentSeed = seed
        state = Klondike.newGame(seed, 3)
        history = emptyList()
        checkDealInBackground()
        persist()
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
            persist()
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
        persist()
    }

    private fun searchAndDeal() {
        busy = "Finding a winnable deal…"
        cancelFlag = false
        scope.launch {
            val seed = try {
                withContext(Dispatchers.Default) {
                    Solver.findWinnableSeed(3, attempts = 30, nodeBudget = 400_000, timeMs = 5_000, stop = { cancelFlag })
                }
            } finally {
                busy = null
            }
            if (seed != null) {
                currentSeed = seed
                state = Klondike.newGame(seed, 3)
                history = emptyList()
                dealVerdict = DealVerdict.WINNABLE
                persist()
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

    private fun say(text: String) {
        flash = text
        scope.launch {
            delay(1700)
            if (flash == text) flash = null
        }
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

    /** Tapping empty space in a column: drop whatever is selected, or clear. */
    fun tapPile(pile: Int) {
        if (busy != null) return
        val sel = selection ?: return
        val move = moveToPile(sel, pile)
        if (move != null) {
            applyMove(move)
        } else {
            selection = null
            hint = null
        }
    }

    /**
     * Tapping a card:
     *  - with a selection, try to move onto it;
     *  - otherwise, play the obvious move immediately (safe foundation, or the only
     *    legal tableau spot), and only fall back to selecting when there is a choice.
     */
    fun tapCard(pile: Int, index: Int) {
        if (busy != null) return
        val cards = state.tableau[pile]
        val card = cards.getOrNull(index) ?: return

        val sel = selection
        if (sel != null) {
            if (sel is Selection.Tableau && sel.pile == pile && sel.index == index) {
                if (hint != null) return
                selection = null
                return
            }
            val move = moveToPile(sel, pile)
            if (move != null) {
                applyMove(move)
                return
            }
        }
        if (!card.faceUp || !Klondike.validSequenceFrom(cards, index)) {
            selection = null
            return
        }

        // A single top card can go somewhere on its own.
        if (index == cards.lastIndex) {
            val foundation = foundationFor(card)
            val places = Klondike.tableauDestinations(state, pile, index)
            // Send it home when that is free of risk, or when home is the only home.
            if (foundation != null && (Klondike.isSafeForFoundation(state, card) || places.isEmpty())) {
                applyMove(Move.TableauToFoundation(pile, foundation))
                return
            }
            // Two columns can take it and either is legal: play the leftmost
            // instead of stopping to ask.
            val dest = Klondike.preferredDestination(places)
            val move = dest?.let { moveToPile(Selection.Tableau(pile, index), it) }
            if (move != null) {
                applyMove(move)
                return
            }
            if (places.isEmpty() && foundation == null) {
                say("${card.label}: no legal place to move it")
            }
        } else {
            // A whole run with somewhere to go: play it, same rule.
            val places = Klondike.tableauDestinations(state, pile, index)
            val dest = Klondike.preferredDestination(places)
            val move = dest?.let { moveToPile(Selection.Tableau(pile, index), it) }
            if (move != null) {
                applyMove(move)
                return
            }
        }
        selection = Selection.Tableau(pile, index)
        hint = null
        hintText = null
    }

    fun tapWaste() {
        if (busy != null) return
        val top = state.waste.lastOrNull() ?: return
        if (selection is Selection.Waste) {
            selection = null
            return
        }
        val foundation = foundationFor(top)
        val places = (0 until 7).filter { Klondike.canPlaceOnTableau(top, state.tableau[it]) }
        if (foundation != null && (Klondike.isSafeForFoundation(state, top) || places.isEmpty())) {
            applyMove(Move.WasteToFoundation(foundation))
            return
        }
        val dest = Klondike.preferredDestination(places)
        if (dest != null) {
            applyMove(Move.WasteToTableau(dest))
            return
        }
        if (places.isEmpty() && foundation == null) {
            say("${top.label}: no legal place to move it")
        }
        selection = Selection.Waste
        hint = null
        hintText = null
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
        hint = null
        hintText = null
    }

    // ------------------------------------------------------------ drag & drop

    fun dropOnPile(sel: Selection, pile: Int): Boolean {
        val move = moveToPile(sel, pile) ?: run {
            say("That card cannot go there")
            return false
        }
        applyMove(move)
        return true
    }

    fun dropOnFoundation(sel: Selection, foundation: Int): Boolean {
        val move = when (sel) {
            is Selection.Tableau ->
                if (sel.index == state.tableau[sel.pile].lastIndex) {
                    Move.TableauToFoundation(sel.pile, foundation)
                } else null
            is Selection.Waste -> Move.WasteToFoundation(foundation)
            is Selection.Foundation -> null
        }
        if (move == null || Klondike.apply(state, move) == null) {
            say("That card cannot go there")
            return false
        }
        applyMove(move)
        return true
    }

    /** Pile numbers 0..6, plus 100 + foundation index. */
    fun legalDestinations(): Set<Int> {
        val sel = selection ?: return emptySet()
        val out = HashSet<Int>(8)
        when (sel) {
            is Selection.Tableau ->
                out.addAll(Klondike.tableauDestinations(state, sel.pile, sel.index))
            is Selection.Waste -> {
                val top = state.waste.lastOrNull()
                if (top != null) {
                    for (p in 0 until 7) if (Klondike.canPlaceOnTableau(top, state.tableau[p])) out.add(p)
                }
            }
            is Selection.Foundation -> {
                val top = state.foundations[sel.pile].lastOrNull()
                if (top != null) {
                    for (p in 0 until 7) if (Klondike.canPlaceOnTableau(top, state.tableau[p])) out.add(p)
                }
            }
        }
        val top = when (sel) {
            is Selection.Tableau ->
                if (sel.index == state.tableau[sel.pile].lastIndex) state.tableau[sel.pile].lastOrNull() else null
            is Selection.Waste -> state.waste.lastOrNull()
            is Selection.Foundation -> null
        }
        if (top != null) {
            for (f in 0 until 4) {
                if (Klondike.canPlaceOnFoundation(top, state.foundations[f])) out.add(100 + f)
            }
        }
        return out
    }

    private fun foundationFor(card: Card): Int? {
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
        when (move) {
            is Move.TableauToFoundation, is Move.WasteToFoundation -> score += 10
            is Move.FoundationToTableau -> score -= 2
            else -> Unit
        }
        score = score.coerceAtLeast(0)
        push(next)
    }

    private fun push(next: GameState) {
        history = history + state
        state = next
        selection = null
        hint = null
        hintText = null
        flash = null
        when {
            Klondike.isWon(state) -> {
                score += 700
                dialog = GameDialog.Won
            }
            Klondike.isDeadEnd(state) -> dialog = GameDialog.DeadEnd
        }
        persist()
    }

    fun undo() {
        if (history.isEmpty()) return
        score = (score - 15).coerceAtLeast(0)
        state = history.last()
        history = history.dropLast(1)
        selection = null
        hint = null
        hintText = null
        flash = null
        dialog = null
        persist()
    }

    // ---------------------------------------------------------------- hints

    fun showHint() {
        if (busy != null) {
            say("Still working…")
            return
        }
        // With unlimited passes, "draw" is always legal, so the hint would keep
        // suggesting it forever on a position that can no longer change. Say so.
        if (Klondike.isDeadEnd(state) || Klondike.legalMoves(state).isEmpty()) {
            hint = null
            hintText = null
            flash = "No moves left — start a new game"
            dialog = GameDialog.DeadEnd
            return
        }
        val move = Klondike.hint(state, hint)
        if (move == null) {
            hint = null
            hintText = null
            flash = "No moves left — start a new game"
            dialog = GameDialog.DeadEnd
            return
        }
        hint = move
        hintText = Klondike.describe(state, move)
        // Select the hinted card as well, so tapping the highlighted destination
        // completes the move instead of being treated as a fresh tap.
        selection = when (move) {
            is Move.TableauToTableau -> Selection.Tableau(move.from, move.cardIndex)
            is Move.TableauToFoundation -> Selection.Tableau(move.from, state.tableau[move.from].lastIndex)
            is Move.WasteToTableau, is Move.WasteToFoundation -> Selection.Waste
            is Move.FoundationToTableau -> Selection.Foundation(move.foundation)
            Move.Draw -> null
        }
    }

    // ------------------------------------------------------- winnability

    fun checkWinnability() {
        if (busy != null) return
        val snapshot = state
        busy = "Searching for a full solution…"
        cancelFlag = false
        scope.launch {
            val result = try {
                withContext(Dispatchers.Default) {
                    Solver.solve(snapshot, nodeBudget = 500_000, timeMs = 15_000, stop = { cancelFlag })
                }
            } finally {
                busy = null
            }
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
            persist()
            dialog = GameDialog.Message(title, text)
        }
    }
}
