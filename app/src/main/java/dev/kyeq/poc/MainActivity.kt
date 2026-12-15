package dev.kyeq.poc

import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.player.PlayerScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val snap = KyEqGraph.appearanceRepository.state.value
        val bgArgb = when (snap.theme) {
            ThemePreference.LIGHT -> 0xFFF6F5F2.toInt()
            ThemePreference.AMOLED, ThemePreference.PITCH_BLACK -> 0xFF000000.toInt()
            ThemePreference.CUSTOM -> snap.ui.customBgArgb.toInt()
            ThemePreference.DARK, ThemePreference.SYSTEM -> 0xFF0E1311.toInt()
        }
        window.setBackgroundDrawable(ColorDrawable(bgArgb))
        enableEdgeToEdge()
        handleSpotifyRedirect(intent)
        setContent { PlayerScreen() }
    }

    override fun onResume() {
        super.onResume()
        KyEqGraph.mediaCompanion.refresh()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSpotifyRedirect(intent)
    }

    private fun handleSpotifyRedirect(intent: Intent?) {
        val uri = intent?.data ?: return
        if (uri.scheme == "kyeq" && uri.host == "spotify-callback") {
            KyEqGraph.spotifyAuth.handleRedirect(uri)
        }
    }
}
