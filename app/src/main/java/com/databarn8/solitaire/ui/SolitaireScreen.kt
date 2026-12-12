package com.databarn8.solitaire.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.databarn8.solitaire.game.Card
import com.databarn8.solitaire.game.Move

private val slotShape = RoundedCornerShape(6.dp)

@Composable
private fun Modifier.noRipple(onClick: () -> Unit): Modifier = this.clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick
)

@Composable
fun SolitaireScreen(controller: GameController) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Felt)) {
        val sidePad = 6.dp
        val gap = 4.dp
        val cardW = (maxWidth - sidePad * 2 - gap * 6) / 7
        val cardH = cardW * 1.42f
        val topGap = 10.dp
        val headerH = 48.dp
        val tableauH = (maxHeight - headerH - cardH - topGap - 8.dp).coerceAtLeast(120.dp)

        Column(Modifier.fillMaxSize()) {
            Header(controller)
            Spacer(Modifier.height(topGap))

            Row(
                Modifier.fillMaxWidth().padding(horizontal = sidePad),
                horizontalArrangement = Arrangement.spacedBy(gap)
            ) {
                StockSlot(controller, cardW, cardH)
                WasteSlot(controller, cardW, cardH)
                Spacer(Modifier.width(cardW))
                for (f in 0 until 4) {
                    FoundationSlot(controller, f, cardW, cardH)
                }
            }

            Spacer(Modifier.height(topGap))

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
                        hintMove = hintMove
                    )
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
        Modifier.fillMaxWidth().background(FeltDark).padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Solitaire", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
            Text(
                controller.hintText ?: subtitle(controller),
                fontSize = 10.sp,
                color = when {
                    controller.hintText != null -> Gold
                    controller.dealVerdict == DealVerdict.UNWINNABLE -> Color(0xFFFF8A80)
                    else -> Color(0xFFB9E3C8)
                },
                maxLines = 1
            )
        }
        IconButton(onClick = { controller.undo() }, enabled = controller.canUndo, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Default.Undo,
                contentDescription = "Undo",
                tint = if (controller.canUndo) Color.White else Color(0x66FFFFFF)
            )
        }
        IconButton(onClick = { controller.showHint() }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Default.Lightbulb, contentDescription = "Hint", tint = Color.White)
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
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
            CardBack(w, h, Modifier.noRipple { controller.tapStock() })
            Badge("${stock.size}", Modifier.align(Alignment.BottomEnd))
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
    Box(Modifier.width(w).height(h)) {
        if (waste.isEmpty()) {
            EmptySlot(w, h, label = "", highlighted = false, onClick = { })
        } else {
            val show = waste.takeLast(3)
            show.forEachIndexed { i, card ->
                val dx = w * 0.20f * i
                if (i == show.lastIndex) {
                    PlayingCard(
                        card = card,
                        width = w,
                        height = h,
                        modifier = Modifier.offset(x = dx).noRipple { controller.tapWaste() },
                        selected = controller.selection is Selection.Waste,
                        hinted = controller.hint is Move.WasteToTableau ||
                            controller.hint is Move.WasteToFoundation
                    )
                } else {
                    PlayingCard(
                        card = card,
                        width = w,
                        height = h,
                        modifier = Modifier.offset(x = dx)
                    )
                }
            }
        }
    }
}

@Composable
private fun FoundationSlot(controller: GameController, index: Int, w: Dp, h: Dp) {
    val pile = controller.state.foundations[index]
    val hinted = when (val m = controller.hint) {
        is Move.TableauToFoundation -> m.foundation == index
        is Move.WasteToFoundation -> m.foundation == index
        else -> false
    }
    Box(Modifier.width(w).height(h)) {
        if (pile.isEmpty()) {
            EmptySlot(w, h, label = "A", highlighted = hinted) { controller.tapFoundation(index) }
        } else {
            PlayingCard(
                card = pile.last(),
                width = w,
                height = h,
                modifier = Modifier.noRipple { controller.tapFoundation(index) },
                selected = controller.selection is Selection.Foundation &&
                    (controller.selection as Selection.Foundation).pile == index,
                hinted = hinted
            )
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
    hintMove: Move?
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
            EmptySlot(cardW, cardH, label = "K", highlighted = destHint) {
                controller.tapPile(pileIndex)
            }
        } else {
            pile.forEachIndexed { i, card ->
                val isSel = selected is Selection.Tableau &&
                    selected.pile == pileIndex && i >= selected.index
                val isHint = sourceHintRange != null && i in sourceHintRange
                PlayingCard(
                    card = card,
                    width = cardW,
                    height = cardH,
                    modifier = Modifier.offset(y = offsets[i]).noRipple { controller.tapCard(pileIndex, i) },
                    selected = isSel,
                    hinted = isHint
                )
            }
            if (destHint) {
                val dropY = if (offsets.isEmpty()) 0.dp else offsets.last() + cardH * 0.27f
                Box(
                    Modifier
                        .offset(y = dropY)
                        .width(cardW)
                        .height(cardH)
                        .border(2.dp, Gold, slotShape)
                )
            }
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
        modifier.width(w).height(h).clip(slotShape)
            .background(Brush.verticalGradient(listOf(Color(0xFF1E3A8A), Color(0xFF1E40AF))))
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
    onClick: (() -> Unit)? = null
) {
    val border = when {
        hinted -> Gold
        selected -> Color(0xFFFFD54F)
        !card.faceUp -> Color(0xFF0B1740)
        else -> Color(0xFF7A7A7A)
    }
    val borderWidth = if (hinted || selected) 2.dp else 1.dp
    var m = modifier.width(width).height(height).clip(slotShape)
    if (onClick != null) m = m.noRipple(onClick)
    Box(m.background(Color.White, slotShape).border(borderWidth, border, slotShape)) {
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
    val corner = (w.value * 0.26f).sp
    val pip = (w.value * 0.44f).sp
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.align(Alignment.TopStart).padding(start = w * 0.07f, top = h * 0.04f)) {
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
            Text(text, color = Color.White, textAlign = TextAlign.Center, fontSize = 14.sp)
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
