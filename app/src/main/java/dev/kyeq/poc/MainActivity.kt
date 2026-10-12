package dev.kyeq.poc

import android.content.Intent
import android.media.audiofx.AudioEffect
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.feature.player.PlayerScreen
import dev.kyeq.poc.feature.foundation.FoundationViewModel
import androidx.lifecycle.lifecycleScope
import dev.kyeq.poc.core.audio.AudioProbeService
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.feature.probe.ProbeScreen
import kotlinx.coroutines.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        acceptPanelIntent(intent)
        setContent {
            val vm: FoundationViewModel = viewModel()
            var diagnostics by rememberSaveable { mutableStateOf(false) }
            var usbDiagnostics by rememberSaveable { mutableStateOf(false) }
            val mediaAccess = { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            BackHandler(enabled = diagnostics) {
                if(usbDiagnostics) usbDiagnostics=false
                else {diagnostics = false;vm.restoreAfterDiagnostics()}
            }
            if (diagnostics && BuildConfig.DEBUG) {
                if(usbDiagnostics) dev.kyeq.poc.feature.probe.UsbMixerScreen(onBack={usbDiagnostics=false})
                else ProbeScreen(onMediaAccess = mediaAccess, onUsbDiagnostics={usbDiagnostics=true})
            }
            else PlayerScreen(onMediaAccess = mediaAccess, onDiagnostics = { diagnostics = true }, foundation = vm)
        }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        acceptPanelIntent(intent)
    }
    private fun acceptPanelIntent(intent: Intent) {
        if (intent.action != AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL) return
        // getCallingPackage is available when a real player uses startActivityForResult.
        // Never trust EXTRA_PACKAGE_NAME as an authenticated package identity.
        val owner = callingPackage ?: intent.getStringExtra(AudioEffect.EXTRA_PACKAGE_NAME) ?: ""
        val id = intent.getIntExtra(AudioEffect.EXTRA_AUDIO_SESSION, -1)
        if (id <= 0 || !TargetPlayers.accepts(owner)) {
            ProbeStore.event("Player control panel launched without a usable target audio session.")
            return
        }
        KyEqGraph.player.selectSource(dev.kyeq.poc.core.player.PlaybackSource.EXTERNAL_SESSION)
        startForegroundService(Intent(this, AudioProbeService::class.java).setAction(AudioProbeService.START))
        lifecycleScope.launch {
            repeat(30) {
                if (ProbeStore.state.value.running) {
                    startService(Intent(this@MainActivity, AudioProbeService::class.java)
                        .setAction(AudioProbeService.PANEL).putExtra("session", id).putExtra("owner", owner))
                    return@launch
                }
                delay(100)
            }
            ProbeStore.event("Panel session handoff timed out; restart the probe.")
        }
    }
}

