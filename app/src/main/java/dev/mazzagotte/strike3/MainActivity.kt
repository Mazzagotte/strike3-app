package dev.mazzagotte.strike3

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.mazzagotte.strike3.ui.AppRoot
import dev.mazzagotte.strike3.ui.Strike3Theme
import dev.mazzagotte.strike3.ui.WithOpening

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the status bar icons are always light
        val dark = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(dark, dark)
        setContent {
            Strike3Theme {
                // Not when Android restores the app after closing it in the background
                WithOpening(fresh = savedInstanceState == null) { AppRoot() }
            }
        }
    }
}
