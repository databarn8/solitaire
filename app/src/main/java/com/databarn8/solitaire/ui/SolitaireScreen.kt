package com.databarn8.solitaire.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Move

private val slotShape = RoundedCornerShape(4.dp)
private val AcceptGreen = Color(0xFF00E676)
private val FoundationGold = Color(0xFFD8C25E)
private val LabelGold = Color(0xFFF4DE8A)

@Composable
private fun Modifier.noRipple(onClick: () -> Unit): Modifier = this.clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick
)

/** A card (or sequence) currently under the finger. */
private data class DragState(
    val source: Selection,
    val cards: List<Card>,
    val x: Float,
    val y: Float
)

@Composable
fun SolitaireScreen(controller: GameController) {
    var drag by remember { mutableStateOf<DragState?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val felt = Brush.radialGradient(
            colors = listOf(Color(0xFF0AA400), Color(0xFF077E00), Color(0xFF033A06)),
            center = Offset(wPx * 0.5f, hPx * 0.34f),
            radius = maxOf(wPx, hPx) * 0.62f
        )

        val sidePad = 1.dp
        val gap = 1.dp
        val cardW = (maxWidth - sidePad * 2 - gap * 6) / 7
        val cardH = cardW * 1.45f
        val rowGap = 5.dp
        val statusH = 34.dp
        val barH = 72.dp
        val tableauH = (maxHeight - statusH - cardH - rowGap * 2 - barH - 6.dp).coerceAtLeast(90.dp)

        val cardWPx = with(density) { cardW.toPx() }
        val cardHPx = with(density) { cardH.toPx() }
        val gapPx = with(density) { gap.toPx() }
        val sidePadPx = with(density) { sidePad.toPx() }
        val rowGapPx = with(density) { rowGap.toPx() }
        val topRowPx = rowGapPx + cardHPx
        val tableauYPx = rowGapPx * 2 + cardHPx

        // Top row, left to right: 4 foundations, a gap, the waste fan, the stock.
        val colStep = cardWPx + gapPx
        val wasteLeft = sidePadPx + 4 * colStep + 0.6f * cardWPx + gapPx
        val stockLeft = wasteLeft + 1.4f * cardWPx + gapPx

        fun columnAt(x: Float): Int = ((x - sidePadPx) / colStep).toInt().coerceIn(0, 6)

        fun foundationAt(x: Float): Int? {
            for (i in 0 until 4) {
                val left = sidePadPx + i * colStep
                if (x >= left - gapPx / 2 && x <= left + cardWPx + gapPx / 2) return i
            }
            return null
        }

        fun sourceAt(x: Float, y: Float): Pair<Selection, List<Card>>? {
            val st = controller.state
            if (y < topRowPx) {
                foundationAt(x)?.let { f ->
                    return st.foundations[f].lastOrNull()?.let { Selection.Foundation(f) to listOf(it) }
                }
                if (x >= wasteLeft && x < stockLeft) {
                    return st.waste.lastOrNull()?.let { Selection.Waste to listOf(it) }
                }
                return null
            }
            val pile = columnAt(x)
            val pileCards = st.tableau[pile]
            if (pileCards.isEmpty()) return null
            val offs = pileOffsets(pileCards, cardH, tableauH)
            var index = 0
            for (i in offs.indices) {
                val top = with(density) { offs[i].toPx() }
                if (y - tableauYPx >= top) index = i else break
            }
            if (y - tableauYPx < 0f) return null
            val card = pileCards[index]
            if (!card.faceUp) return null
            if (!Klondike.validSequenceFrom(pileCards, index)) return null
            return Selection.Tableau(pile, index) to pileCards.subList(index, pileCards.size).toList()
        }

        fun targetAt(x: Float, y: Float): Int {
            if (y < tableauYPx - cardHPx * 0.5f) {
                return foundationAt(x)?.let { 100 + it } ?: -1
            }
            return columnAt(x)
        }

        val destinations = controller.legalDestinations()

        Column(Modifier.fillMaxSize().background(felt)) {
            StatusBar(controller)

            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .pointerInput(cardW, cardH, tableauH) {
                        detectDragGestures(
                            onDragStart = { pos ->
                                val src = sourceAt(pos.x, pos.y)
                                if (src != null) {
                                    drag = DragState(src.first, src.second, pos.x, pos.y)
                                }
                            },
                            onDrag = { change, _ ->
                                val d = drag
                                if (d != null) {
                                    change.consume()
                                    drag = d.copy(x = change.position.x, y = change.position.y)
                                }
                            },
                            onDragEnd = {
                                val d = drag
                                if (d != null) {
                                    val t = targetAt(d.x, d.y)
                                    if (t >= 100) {
                                        controller.dropOnFoundation(d.source, t - 100)
                                    } else if (t in 0..6) {
                                        controller.dropOnPile(d.source, t)
                                    }
                                    controller.selection = null
                                }
                                drag = null
                            },
                            onDragCancel = { drag = null }
                        )
                    }
            ) {
                Column(Modifier.fillMaxSize()) {
                    Spacer(Modifier.height(rowGap))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = sidePad),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        for (f in 0 until 4) {
                            FoundationSlot(controller, f, cardW, cardH, (100 + f) in destinations)
                        }
                        Spacer(Modifier.width(cardW * 0.6f))
                        WasteSlot(controller, cardW, cardH)
                        StockSlot(controller, cardW, cardH)
                    }

                    Spacer(Modifier.height(rowGap))

                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = sidePad).height(tableauH),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        val hintMove = controller.hint
                        val st = controller.state
                        for (p in 0 until 7) {
                            TableauColumn(
                                controller = controller,
                                pileIndex = p,
                                pile = st.tableau[p],
                                cardW = cardW,
                                cardH = cardH,
                                available = tableauH,
                                selected = controller.selection,
                                hintMove = hintMove,
                                dragging = drag?.source,
                                isDestination = p in destinations
                            )
                        }
                    }
                }

                val d = drag
                if (d != null) {
                    val gx = d.x - cardWPx * 0.35f
                    val gy = d.y - cardHPx * 0.28f
                    d.cards.forEachIndexed { i, card ->
                        PlayingCard(
                            card = card,
                            width = cardW,
                            height = cardH,
                            modifier = Modifier.offset {
                                IntOffset(gx.toInt(), (gy + i * cardHPx * 0.26f).toInt())
                            }
                        )
                    }
                }
            }

            BottomBar(controller)
        }
    }

    if (controller.busy != null) {
        BusyOverlay(controller.busy ?: "", onCancel = { controller.cancelBusy() })
    }

    when (val d = controller.dialog) {
        GameDialog.Won -> AlertDialog(
            onDismissRequest = { controller.dismissDialog() },
            title = { DialogTitle("You won!") },
            text = {
                DialogBody(
                    "${controller.state.moves} moves in ${clock(controller.elapsed)}, " +
                        "score ${controller.score}. Every deal can be won — this one was."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.dismissDialog()
                    controller.newGame()
                }) { Text("New game") }
            },
            dismissButton = {
                TextButton(onClick = { controller.dismissDialog() }) { Text("Close") }
            }
        )
        GameDialog.DeadEnd -> AlertDialog(
            onDismissRequest = { controller.dismissDialog() },
            title = { DialogTitle("No moves left") },
            text = {
                DialogBody(
                    "No legal move remains, and cycling the stock returns to the same position. " +
                        "This deal cannot be finished — start a new game."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    controller.dismissDialog()
                    controller.newGame()
                }) { Text("New game") }
            },
            dismissButton = {
                TextButton(onClick = { controller.undo() }) { Text("Undo last move") }
            }
        )
        is GameDialog.Message -> AlertDialog(
            onDismissRequest = { controller.dismissDialog() },
            title = { DialogTitle(d.title) },
            text = { DialogBody(d.text) },
            confirmButton = {
                TextButton(onClick = { controller.dismissDialog() }) { Text("OK") }
            }
        )
        null -> Unit
    }
}

private fun clock(seconds: Int): String = "%02d:%02d".format(seconds / 60, seconds % 60)

// ------------------------------------------------------------- status bar

@Composable
private fun StatusBar(controller: GameController) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(34.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box {
            Box(
                Modifier.size(30.dp).clip(CircleShape).noRipple { menu = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White, modifier = Modifier.size(22.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { MenuText("Check winnability") },
                    onClick = {
                        menu = false
                        controller.checkWinnability()
                    }
                )
                DropdownMenuItem(
                    text = { MenuText("Restart this deal") },
                    onClick = {
                        menu = false
                        controller.restart()
                    }
                )
                DropdownMenuItem(
                    text = { MenuText("New winnable deal") },
                    onClick = {
                        menu = false
                        controller.newGame(GameMode.WINNABLE)
                    }
                )
                DropdownMenuItem(
                    text = { MenuText("New classic random deal") },
                    onClick = {
                        menu = false
                        controller.newGame(GameMode.CLASSIC)
                    }
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        Row(
            Modifier.weight(1f).height(24.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x66000000))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val message = controller.flash ?: controller.hintText ?: when {
                controller.dealVerdict == DealVerdict.UNWINNABLE -> "⛔ No solution — new deal"
                else -> null
            }
            if (message != null) {
                Text(
                    message,
                    fontSize = 10.sp,
                    maxLines = 1,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        controller.flash != null -> Color(0xFFFFCC80)
                        controller.hintText != null -> Gold
                        else -> Color(0xFFFF8A80)
                    }
                )
            } else {
                StatusValue("Score:", controller.score.toString().padStart(5, '0'))
                StatusValue("Time:", clock(controller.elapsed))
                StatusValue("Moves:", controller.state.moves.toString())
            }
        }
    }
}

@Composable
private fun StatusValue(label: String, value: String) {
    Row {
        Text(label, fontSize = 10.sp, color = LabelGold)
        Spacer(Modifier.width(3.dp))
        Text(value, fontSize = 10.sp, color = Color.White, fontWeight = FontWeight.Bold)
    }
}

// ------------------------------------------------------------- bottom bar

@Composable
private fun BottomBar(controller: GameController) {
    Row(
        Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BarButton("New Game", Icons.Default.Add, primary = true, enabled = true) {
            controller.newGame()
        }
        BarButton("Winnable", Icons.Default.Star, enabled = controller.hasBundledSeeds) {
            controller.newGame(GameMode.WINNABLE)
        }
        BarButton("Shuffle", Icons.Default.Shuffle) {
            controller.newGame(GameMode.CLASSIC)
        }
        BarButton("Hint", Icons.Default.Lightbulb) {
            controller.showHint()
        }
        BarButton(
            "Finish",
            Icons.Default.Check,
            primary = controller.canAutoFinish,
            enabled = controller.canAutoFinish
        ) {
            controller.autoFinish()
        }
        BarButton("Undo", Icons.Default.Undo, enabled = controller.canUndo) {
            controller.undo()
        }
    }
}

@Composable
private fun BarButton(
    label: String,
    icon: ImageVector,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(60.dp).noRipple { if (enabled) onClick() }
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (primary) Color.White else Color(0x59000000))
                .border(1.5.dp, Color.White.copy(alpha = if (enabled) 0.8f else 0.3f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (primary) Color(0xFF06701F) else Color.White.copy(alpha = if (enabled) 1f else 0.5f),
                modifier = Modifier.size(22.dp)
            )
        }
        Spacer(Modifier.height(3.dp))
        Text(
            label,
            fontSize = 9.sp,
            color = Color.White.copy(alpha = if (enabled) 1f else 0.6f),
            maxLines = 1
        )
    }
}

// ------------------------------------------------------------------ slots

@Composable
private fun StockSlot(controller: GameController, w: Dp, h: Dp) {
    val stock = controller.state.stock
    val waste = controller.state.waste
    Box(Modifier.width(w).height(h)) {
        if (stock.isNotEmpty()) {
            Box(Modifier.fillMaxSize().noRipple { controller.tapStock() }) {
                CardBack(w, h)
                Badge("${stock.size}", Modifier.align(Alignment.BottomEnd))
                if (controller.hint == Move.Draw) DropTarget(w, h, Gold)
            }
        } else {
            EmptySlot(
                w, h,
                label = if (waste.isNotEmpty()) "↻" else "",
                highlighted = controller.hint == Move.Draw,
                onClick = { controller.tapStock() }
            )
        }
    }
}

@Composable
private fun WasteSlot(controller: GameController, w: Dp, h: Dp) {
    val waste = controller.state.waste
    Box(Modifier.width(w * 1.4f).height(h)) {
        if (waste.isEmpty()) {
            Box(Modifier.align(Alignment.CenterEnd)) {
                EmptySlot(w, h, label = "", highlighted = false, onClick = { })
            }
        } else {
            val show = waste.takeLast(3)
            show.forEachIndexed { i, card ->
                val dx = w * 0.20f * i
                val top = i == show.lastIndex
                PlayingCard(
                    card = card,
                    width = w,
                    height = h,
                    modifier = Modifier.offset(x = dx),
                    selected = top && controller.selection is Selection.Waste,
                    hinted = top && (controller.hint is Move.WasteToTableau ||
                        controller.hint is Move.WasteToFoundation),
                    onClick = if (top) ({ controller.tapWaste() }) else null
                )
            }
        }
    }
}

@Composable
private fun FoundationSlot(controller: GameController, index: Int, w: Dp, h: Dp, isDestination: Boolean) {
    val pile = controller.state.foundations[index]
    val hinted = when (val m = controller.hint) {
        is Move.TableauToFoundation -> m.foundation == index
        is Move.WasteToFoundation -> m.foundation == index
        else -> false
    }
    Box(Modifier.width(w).height(h)) {
        if (pile.isEmpty()) {
            EmptySlot(w, h, label = "A", gold = true) { controller.tapFoundation(index) }
        } else {
            PlayingCard(
                card = pile.last(),
                width = w,
                height = h,
                selected = controller.selection is Selection.Foundation &&
                    (controller.selection as Selection.Foundation).pile == index,
                hinted = hinted,
                onClick = { controller.tapFoundation(index) }
            )
        }
        if (hinted || isDestination) {
            DropTarget(w, h, if (hinted) Gold else AcceptGreen)
        }
    }
}

@Composable
private fun TableauColumn(
    controller: GameController,
    pileIndex: Int,
    pile: List<Card>,
    cardW: Dp,
    cardH: Dp,
    available: Dp,
    selected: Selection?,
    hintMove: Move?,
    dragging: Selection?,
    isDestination: Boolean
) {
    val offsets = pileOffsets(pile, cardH, available)
    val destHint = when (hintMove) {
        is Move.TableauToTableau -> hintMove.to == pileIndex
        is Move.WasteToTableau -> hintMove.to == pileIndex
        is Move.FoundationToTableau -> hintMove.to == pileIndex
        else -> false
    }
    val sourceHintRange: IntRange? = when (hintMove) {
        is Move.TableauToTableau -> if (hintMove.from == pileIndex) {
            hintMove.cardIndex until pile.size
        } else null
        is Move.TableauToFoundation -> if (hintMove.from == pileIndex) pile.lastIndex..pile.lastIndex else null
        else -> null
    }

    Box(
        Modifier.width(cardW).fillMaxHeight()
            .noRipple { controller.tapPile(pileIndex) }
    ) {
        if (pile.isEmpty()) {
            EmptySlot(cardW, cardH, label = "K", gold = false) {
                controller.tapPile(pileIndex)
            }
        } else {
            pile.forEachIndexed { i, card ->
                val isSel = selected is Selection.Tableau &&
                    selected.pile == pileIndex && i >= selected.index
                val isHint = sourceHintRange != null && i in sourceHintRange
                val isDragged = dragging is Selection.Tableau &&
                    dragging.pile == pileIndex && i >= dragging.index
                PlayingCard(
                    card = card,
                    width = cardW,
                    height = cardH,
                    modifier = Modifier.offset(y = offsets[i]),
                    selected = isSel,
                    hinted = isHint,
                    dimmed = isDragged,
                    onClick = { controller.tapCard(pileIndex, i) }
                )
            }
        }
        if (destHint || isDestination) {
            val step = if (offsets.size >= 2) offsets.last() - offsets[offsets.size - 2] else cardH * 0.30f
            val dropY = if (offsets.isEmpty()) 0.dp else offsets.last() + step
            DropTarget(cardW, cardH, if (destHint) Gold else AcceptGreen, Modifier.offset(y = dropY))
        }
    }
}

internal fun pileOffsets(pile: List<Card>, cardH: Dp, available: Dp): List<Dp> {
    if (pile.isEmpty()) return emptyList()
    val faceDownStep = cardH * 0.10f
    // A pile with no hidden cards gets the tallest exposed strip that still fits,
    // so the card you want to grab is easy to hit. Hidden cards stay compact.
    val upCount = pile.dropLast(1).count { it.faceUp }
    val downCount = pile.size - 1 - upCount
    val maxUpStep = cardH * 0.38f
    val minUpStep = cardH * 0.20f
    val room = available - cardH - faceDownStep * downCount
    val faceUpStep = if (upCount == 0) maxUpStep
        else (room / upCount.toFloat()).coerceIn(minUpStep, maxUpStep)
    var y = 0.dp
    val raw = ArrayList<Dp>(pile.size)
    for (i in pile.indices) {
        raw.add(y)
        if (i < pile.lastIndex) y += if (pile[i].faceUp) faceUpStep else faceDownStep
    }
    val needed = raw.last() + cardH
    if (needed <= available || needed <= cardH) return raw
    val scale = ((available - cardH) / (needed - cardH)).coerceIn(0.25f, 1f)
    return raw.map { it * scale }
}

// ----------------------------------------------------------------- cards

@Composable
private fun DropTarget(w: Dp, h: Dp, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.width(w).height(h).clip(slotShape)
            .background(color.copy(alpha = 0.28f))
            .border(2.5.dp, color, slotShape)
    )
}

@Composable
private fun EmptySlot(
    w: Dp,
    h: Dp,
    label: String,
    gold: Boolean = false,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        Modifier.width(w).height(h)
            .clip(slotShape)
            .background(if (gold) Color(0x332B4A12) else Color(0x33000000))
            .border(
                if (gold) 2.dp else 1.dp,
                when {
                    highlighted -> Gold
                    gold -> FoundationGold
                    else -> Color(0x70000000)
                },
                slotShape
            )
            .noRipple(onClick),
        contentAlignment = Alignment.Center
    ) {
        if (label.isNotEmpty()) {
            Text(
                label,
                color = if (gold) FoundationGold else Color(0x55FFFFFF),
                fontSize = (w.value * if (gold) 0.48f else 0.34f).sp,
                fontFamily = FontFamily.Serif
            )
        }
    }
}

@Composable
private fun CardBack(w: Dp, h: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.width(w).height(h)
            .shadow(2.dp, slotShape, clip = false)
            .clip(slotShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF24509E), Color(0xFF12306E))))
            .border(1.dp, Color(0xFF0A1C42), slotShape)
    ) {
        Box(
            Modifier.padding(w * 0.07f).fillMaxSize()
                .clip(slotShape)
                .border(1.dp, Color(0x99A9C6F5), slotShape)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val step = size.width / 4.2f
                val r = step * 0.20f
                var y = step * 0.5f
                while (y < size.height) {
                    var x = step * 0.5f
                    while (x < size.width) {
                        val p = Path().apply {
                            moveTo(x, y - r)
                            lineTo(x + r, y)
                            lineTo(x, y + r)
                            lineTo(x - r, y)
                            close()
                        }
                        drawPath(p, Color(0x55A9C6F5))
                        x += step
                    }
                    y += step
                }
            }
        }
    }
}

@Composable
private fun PlayingCard(
    card: Card,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    hinted: Boolean = false,
    dimmed: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val border = when {
        hinted -> Gold
        selected -> Color(0xFFFFD54F)
        !card.faceUp -> Color(0xFF0A1C42)
        else -> Color(0xFF9A9A9A)
    }
    val borderWidth = if (hinted || selected) 2.dp else 1.dp
    var m = modifier.width(width).height(height)
        .shadow(if (selected || hinted) 6.dp else 1.5.dp, slotShape, clip = false)
    if (dimmed) m = m.alpha(0.35f)
    m = m.clip(slotShape)
    if (onClick != null) m = m.noRipple(onClick)
    Box(
        m.background(if (card.faceUp) Color(0xFFFDFDFB) else Color(0xFF17356F), slotShape)
            .border(borderWidth, border, slotShape)
    ) {
        if (!card.faceUp) {
            CardBack(width, height, Modifier.fillMaxSize())
        } else {
            CardFace(card, width, height)
        }
    }
}

@Composable
private fun CardFace(card: Card, w: Dp, h: Dp) {
    val color = if (card.red) CardRed else CardBlack
    val rankSize = (w.value * 0.30f).sp
    val suitSize = (w.value * 0.24f).sp
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(Alignment.TopStart).padding(start = w * 0.06f, top = h * 0.02f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                card.rankLabel,
                color = color,
                fontSize = rankSize,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(w * 0.02f))
            Text(
                card.suit.symbol,
                color = color,
                fontSize = suitSize,
                fontFamily = FontFamily.Serif
            )
        }
        Text(
            card.suit.symbol,
            color = color,
            fontSize = (w.value * 0.52f).sp,
            fontFamily = FontFamily.Serif,
            modifier = Modifier.align(Alignment.Center).offset(y = h * 0.10f)
        )
    }
}

@Composable
private fun Badge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier.padding(2.dp).clip(CircleShape).background(Color(0xDD000000)).padding(horizontal = 5.dp, vertical = 1.dp)
    ) {
        Text(text, color = Color.White, fontSize = 10.sp)
    }
}

@Composable
private fun BusyOverlay(text: String, onCancel: () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color(0xB3000000)),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Gold)
            Spacer(Modifier.height(14.dp))
            Text(text, color = Color.White, textAlign = TextAlign.Center, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onCancel) { Text("Cancel", color = Gold) }
        }
    }
}

@Composable
private fun DialogTitle(text: String) {
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, lineHeight = 22.sp)
}

@Composable
private fun DialogBody(text: String) {
    Text(text, fontSize = 13.sp, lineHeight = 18.sp)
}

@Composable
private fun MenuText(text: String) {
    Text(text, fontSize = 14.sp)
}
