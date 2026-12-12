package com.databarn8.solitaire.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Felt = Color(0xFF0B6B3A)
val FeltDark = Color(0xFF06432A)
val FeltLight = Color(0xFF12854A)
val Gold = Color(0xFFFFC107)
val CardRed = Color(0xFFC62828)
val CardBlack = Color(0xFF1A1A1A)

private val colors = darkColorScheme(
    primary = Gold,
    onPrimary = Color(0xFF2A1E00),
    secondary = FeltLight,
    background = Felt,
    onBackground = Color.White,
    surface = Color(0xFF0E5A33),
    onSurface = Color.White
)

private val typography = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp),
    bodyMedium = TextStyle(fontSize = 14.sp)
)

@Composable
fun SolitaireTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colors, typography = typography, content = content)
}
