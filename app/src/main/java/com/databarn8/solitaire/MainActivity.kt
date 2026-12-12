package com.databarn8.solitaire

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import com.databarn8.solitaire.ui.GameController
import com.databarn8.solitaire.ui.SolitaireScreen
import com.databarn8.solitaire.ui.SolitaireTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val seeds = loadWinnableSeeds()
        setContent {
            SolitaireTheme {
                val scope = rememberCoroutineScope()
                val prefs = remember { getSharedPreferences("solitaire", Context.MODE_PRIVATE) }
                val controller = remember { GameController(scope, seeds, prefs) }
                LaunchedEffect(Unit) { controller.startFirstGame() }
                SolitaireScreen(controller)
            }
        }
    }

    private fun loadWinnableSeeds(): LongArray = runCatching {
        assets.open("winnable_seeds.txt").bufferedReader().useLines { lines ->
            lines.mapNotNull { it.trim().toLongOrNull() }.toList().toLongArray()
        }
    }.getOrElse { LongArray(0) }
}
