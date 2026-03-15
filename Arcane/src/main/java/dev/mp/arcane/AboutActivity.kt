package dev.mp.arcane

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.mp.arcane.ui.ArcaneTheme
import dev.mp.arcane.ui.about.AboutScreen

class AboutActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            ArcaneTheme {
                AboutScreen(
                    onBackPressed = { finish() }
                )
            }
        }
    }
}
