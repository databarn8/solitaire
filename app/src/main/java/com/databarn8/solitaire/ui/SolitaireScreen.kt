package com.databarn8.solitaire.ui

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
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.Klondike
import com.databarn8.solitaire.game.Move

private val slotShape = RoundedCornerShape(6.dp)
private val AcceptGreen = Color(0xFF00E676)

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

    BoxWithConstraints(Modifier.fillMaxSize().background(Felt)) {
        val density = LocalDensity.current
        val sidePad = 2.dp
        val gap = 2.dp
        val cardW = (maxWidth - sidePad * 2 - gap * 6) / 7
        val cardH = cardW * 1.62f
        val rowGap = 6.dp
        val headerH = 44.dp
        val tableauH = (maxHeight - headerH - cardH - rowGap * 2 - 4.dp).coerceAtLeast(100.dp)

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

        /** Pile index + card index under a board-local point, or null. */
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

        /** Where a release at (x, y) should land: a tableau column or a foundation. */
        fun targetAt(x: Float, y: Float): Int {
            if (y < tableauYPx - cardHPx * 0.5f) {
                return foundationAt(x)?.let { 100 + it } ?: -1
            }
            return columnAt(x)
        }

        val destinations = controller.legalDestinations()

        Column(Modifier.fillMaxSize()) {
            Header(controller)
            Spacer(Modifier.height(rowGap))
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

                // The card(s) under the finger.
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
                                IntOffset(
                                    gx.toInt(),
                                    (gy + i * cardHPx * 0.30f).toInt()
                                )
                            }
                        )
                    }
                }
            }
        }
    }

    if (controller.busy != null) {
        BusyOverlay(controller.busy ?: "", onCancel = { controller.cancelBusy() })
    }

    when (val d = controller.dialog) {
        GameDialog.Won -> AlertDialog(
            onDismissRequest = { controller.dismissDialog() },
            title = { DialogTitle("You won!") },
            text = { DialogBody("${controller.state.moves} moves. Every deal can be won — this one was.") },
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

@Composable
private fun Header(controller: GameController) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(FeltDark).padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Solitaire", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
            Text(
                controller.flash ?: controller.hintText ?: subtitle(controller),
                fontSize = 10.sp,
                color = when {
                    controller.flash != null -> Color(0xFFFFCC80)
                    controller.hintText != null -> Gold
                    controller.dealVerdict == DealVerdict.UNWINNABLE -> Color(0xFFFF8A80)
                    else -> Color(0xFFB9E3C8)
                },
                maxLines = 1
            )
        }
        IconButton(onClick = { controller.undo() }, enabled = controller.canUndo, modifier = Modifier.size(38.dp)) {
            Icon(
                Icons.Default.Undo,
                contentDescription = "Undo",
                tint = if (controller.canUndo) Color.White else Color(0x66FFFFFF)
            )
        }
        IconButton(onClick = { controller.showHint() }, modifier = Modifier.size(38.dp)) {
            Icon(Icons.Default.Lightbulb, contentDescription = "Hint", tint = Color.White)
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Default.MoreVert, contentDescription = "Menu", tint = Color.White)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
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
                DropdownMenuItem(
                    text = { MenuText("Restart this deal") },
                    onClick = {
                        menu = false
                        controller.restart()
                    }
                )
                DropdownMenuItem(
                    text = { MenuText("Check winnability") },
                    onClick = {
                        menu = false
                        controller.checkWinnability()
                    }
                )
            }
        }
    }
}

private fun subtitle(c: GameController): String {
    if (c.dealVerdict == DealVerdict.UNWINNABLE) return "⛔ No solution — new deal"
    val n = c.state.moves
    val moves = if (n == 1) "1 move" else "$n moves"
    val base = when {
        c.mode == GameMode.WINNABLE ->
            if (c.dealVerdict == DealVerdict.WINNABLE) "✓ Winnable" else "Winnable deal"
        c.dealVerdict == DealVerdict.CHECKING -> "Random · checking…"
        c.dealVerdict == DealVerdict.WINNABLE -> "Random · solvable"
        c.dealVerdict == DealVerdict.UNKNOWN -> "Random · unproven"
        else -> "Random"
    }
    return "$base · $moves"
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
    // Wider than one card so the fan can spread towards the foundations.
    Box(Modifier.width(w * 1.4f).height(h)) {
        if (waste.isEmpty()) {
            // Keep the empty slot next to the stock, where the first card will land.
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
            EmptySlot(w, h, label = "A", highlighted = false) { controller.tapFoundation(index) }
        } else {
            PlayingCard(
                card = pile.last(),
                width = w,
                height = h,
                modifier = Modifier,
                selected = controller.selection is Selection.Foundation &&
                    (controller.selection as Selection.Foundation).pile == index,
                hinted = hinted,
                onClick = { controller.tapFoundation(index) }
            )
        }
        if (destinationsHint(hinted, isDestination)) {
            DropTarget(w, h, if (hinted) Gold else AcceptGreen)
        }
    }
}

private fun destinationsHint(hinted: Boolean, isDestination: Boolean) = hinted || isDestination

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
            EmptySlot(cardW, cardH, label = "K", highlighted = false) {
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
        // The receiving position: gold for a hint, green for the current selection.
        if (destHint || isDestination) {
            val dropY = if (offsets.isEmpty()) 0.dp else offsets.last() + cardH * 0.28f
            DropTarget(
                cardW, cardH,
                if (destHint) Gold else AcceptGreen,
                Modifier.offset(y = dropY)
            )
        }
    }
}

private fun pileOffsets(pile: List<Card>, cardH: Dp, available: Dp): List<Dp> {
    if (pile.isEmpty()) return emptyList()
    val faceDownStep = cardH * 0.15f
    val faceUpStep = cardH * 0.28f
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

/** Bright translucent marker over a pile that will accept the selected card. */
@Composable
private fun DropTarget(w: Dp, h: Dp, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.width(w).height(h).clip(slotShape)
            .background(color.copy(alpha = 0.30f))
            .border(3.dp, color, slotShape)
    )
}

@Composable
private fun EmptySlot(
    w: Dp,
    h: Dp,
    label: String,
    highlighted: Boolean,
    onClick: () -> Unit
) {
    Box(
        Modifier.width(w).height(h)
            .clip(slotShape)
            .background(Color(0x33000000))
            .border(1.dp, if (highlighted) Gold else Color(0x88000000), slotShape)
            .noRipple(onClick),
        contentAlignment = Alignment.Center
    ) {
        if (label.isNotEmpty()) {
            Text(label, color = Color(0x55FFFFFF), fontSize = (w.value * 0.34f).sp)
        }
    }
}

@Composable
private fun CardBack(w: Dp, h: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier.width(w).height(h)
            .shadow(2.dp, slotShape, clip = false)
            .clip(slotShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF25439B), Color(0xFF15295F))))
            .border(1.dp, Color(0xFF0B1740), slotShape)
    ) {
        Box(
            Modifier.padding(w * 0.10f).fillMaxSize().clip(slotShape)
                .border(1.dp, Color(0x6660A5FA), slotShape)
        )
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
        !card.faceUp -> Color(0xFF0B1740)
        else -> Color(0xFF8E8E8E)
    }
    val borderWidth = if (hinted || selected) 2.dp else 1.dp
    var m = modifier.width(width).height(height)
        .shadow(if (selected || hinted) 7.dp else 2.dp, slotShape, clip = false)
    if (dimmed) m = m.alpha(0.35f)
    m = m.clip(slotShape)
    if (onClick != null) m = m.noRipple(onClick)
    Box(
        m.background(
            if (card.faceUp) Brush.verticalGradient(listOf(Color.White, Color(0xFFEDEDED)))
            else Brush.verticalGradient(listOf(Color(0xFF25439B), Color(0xFF15295F))),
            slotShape
        ).border(borderWidth, border, slotShape)
    ) {
        if (!card.faceUp) {
            Box(
                Modifier.padding(width * 0.10f).fillMaxSize().clip(slotShape)
                    .border(1.dp, Color(0x6660A5FA), slotShape)
            )
        } else {
            CardFace(card, width, height)
        }
    }
}

@Composable
private fun CardFace(card: Card, w: Dp, h: Dp) {
    val color = if (card.red) CardRed else CardBlack
    val corner = (w.value * 0.27f).sp
    val pip = (w.value * 0.46f).sp
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopStart).padding(start = w * 0.07f, top = h * 0.03f)) {
            Text(card.rankLabel, color = color, fontSize = corner, fontWeight = FontWeight.Bold)
            Text(card.suit.symbol, color = color, fontSize = corner, lineHeight = corner * 0.9f)
        }
        Text(
            card.suit.symbol,
            color = color,
            fontSize = pip,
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
