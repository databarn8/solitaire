# Solitaire

Classic Klondike solitaire for Android. **Draw 3**, unlimited passes through the
stock, unlimited undo, random hints, and a solver that can tell you whether a
deal can still be won.

Package `com.databarn8.solitaire`, minSdk 26, Compose UI.

## What it does

- **Klondike, Draw 3** — 7 tableau columns, 4 foundations, stock and waste.
- **Drag and drop.** Drag a card or a whole sequence onto a pile or a foundation.
- **Tap to play.** A single tap plays the obvious move: a safe card goes to its
  foundation, and a card with somewhere to go is moved there. When two columns
  can take the same card either one is legal, so the game plays the leftmost
  instead of asking — no second tap. A tap on the top card of a run moves the
  whole run the same way. If nothing can take the card the header says so.
- **Auto finish.** Once no card is face down the bottom bar offers **Finish**:
  it sends every remaining card to its foundation (turning the stock as needed)
  and shows the win. Each step stays on the undo stack.
- **Wide fans.** A pile with no hidden cards fans as wide as the column allows
  (up to 0.38 of a card height per card), so a card in the middle of a run is a
  real touch target instead of a sliver. Hidden cards stay compact.
- **Layout:** foundations on the left, the flip-through waste and stock on the
  right, one-line corner indices, gold Ace foundations and an ornate blue back,
  on a radial green table.
- **Chrome:** a status pill with Score / Time / Moves at the top, and a circular
  action bar at the bottom (New Game, Winnable, Shuffle, Hint, Undo).
- **The game is saved after every move**, so closing the app or a crash resumes
  the same deal. Undo steps are not carried across a restart.
- **Hint** — picks a *random legal move*, not a winning line. Press it again and
  you get a different move. Foundation-to-tableau moves and stock draws are only
  suggested when nothing better exists.
- **Unlimited undo** — as far back as the start of the deal, including draws.
- **Two deal modes**
  - *Winnable deals* — dealt from a pool of seeds that were verified with a full
    solution search. Every one of them can be finished.
  - *Classic random* — a normal shuffle, exactly like a real game. Some deals
    have no solution.
- **Honest verdicts**
  - *No moves left* — when no legal move exists and cycling the stock returns to
    the same position. The app offers a new game.
  - *Check winnability* — runs the solver in the background and reports
    **Winnable** (with the solution length), **Unwinnable** (only when the whole
    search space was exhausted), or **Unknown** (budget reached — it never
    claims unwinnable without a completed proof).

## Random-deal odds (why the two modes exist)

Klondike Draw 3 with unlimited passes is winnable **81.945% ± 0.084%** of the
time with perfect play (Gent, *The Winnability of Klondike Solitaire and Many
Other Patience Games*, 2019, 1,000,000 deals). Human win rates are far lower
(~11–12%), because players cannot see the hidden cards. About **18% of random
Draw 3 deals have no solution at all** — which is why a classic deal sometimes
cannot be finished no matter how well you play.

## Build

```bash
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Requires JDK 17 (`JAVA_HOME=/opt/android-studio/jbr`) and an Android SDK with
compileSdk 33.

## Tests

```bash
./gradlew testDebugUnitTest
```

- Rules: deal shape, draw-3 and recycle order (a full cycle reproduces the same
  order, so unlimited passes are sound), dead-end detection.
- `GEN_STATS=1 ./gradlew testDebugUnitTest --tests '*SolverToolTest*'` measures
  the solver's real solve rate over random deals.
- `GEN_SEEDS=1 ... generateWinnableSeeds` regenerates
  `app/src/main/assets/winnable_seeds.txt`.

## Layout

```
app/src/main/java/com/databarn8/solitaire/
  game/Klondike.kt   rules, moves, undo-ready immutable states, hints
  game/Solver.kt     DFS solver with safe-autoplay pruning
  ui/GameController.kt  input handling, undo stack, dialogs, solver calls
  ui/SolitaireScreen.kt board rendering
  ui/Theme.kt        felt palette
```
