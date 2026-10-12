package dev.kyeq.poc.feature.foundation

import android.Manifest
import android.content.pm.PackageManager
import android.media.session.PlaybackState
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.BuildConfig
import dev.kyeq.poc.core.model.*
import java.util.Locale

/** Verification shell only; final Home, preset sheets, curves and artwork design are deferred. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FoundationScreen(
    onMediaAccess: () -> Unit,
    onDiagnostics: () -> Unit,
    vm: FoundationViewModel = viewModel(),
) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(background = Color(0xFF111110), surface = Color(0xFF212120),
        primary = Color(0xFFB7AD93)) else lightColorScheme(background = Color(0xFFF6F5F2),
        primary = Color(0xFF807A68))
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start() }
    var presetName by remember { mutableStateOf("") }
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize(), color = scheme.background) {
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("kyEQ", style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.combinedClickable(onClick = {}, onLongClick = {
                        if (BuildConfig.DEBUG) onDiagnostics()
                    }))
                Text("Phase 2 foundation", style = MaterialTheme.typography.titleMedium)
                val settings = state.settings
                val engine = state.audio.session.engine
                if (!state.stored.loaded) Text("Loading local EQ settings...")
                state.stored.warning?.let { Text(it) }
                state.stored.error?.let { Text(it) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else vm.start()
                    }, enabled = state.stored.loaded && !state.audio.running) { Text("Start audio") }
                    OutlinedButton(onClick = vm::stop, enabled = state.audio.running) { Text("Stop & release") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("EQ ${if (settings.enabled) "ON" else "bypass"}")
                    Switch(settings.enabled, vm::enabled, enabled = state.stored.loaded)
                }
                Text("Actual engine: ${engine.engineKind} | enabled: ${engine.enabled} | control: ${engine.hasControl}")
                Text("Session: ${engine.target?.id ?: "waiting"} | ${engine.target?.source ?: "none"}")
                Text("Capabilities: ${engine.capabilities.graphicBandCount ?: 0} actual bands | ${engine.capabilities.topology}")
                engine.compatibilityReason?.let { Text(it) }
                engine.error?.let { Text("Audio error: $it") }
                Text(state.audio.session.message)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.backend(BackendPreference.PREFER_DYNAMICS) }, enabled = state.stored.loaded) {
                        Text(if (settings.backendPreference == BackendPreference.PREFER_DYNAMICS) "DP preferred *" else "DP preferred")
                    }
                    OutlinedButton(onClick = { vm.backend(BackendPreference.NATIVE_COMPATIBILITY) }, enabled = state.stored.loaded) {
                        Text(if (settings.backendPreference == BackendPreference.NATIVE_COMPATIBILITY) "Native *" else "Native")
                    }
                }
                if (!state.audio.mediaAccess) TextButton(onClick = onMediaAccess) { Text("Enable media access") }
                val player = state.audio.player
                player.artwork?.let { Image(it.asImageBitmap(), "Current artwork", Modifier.size(64.dp)) }
                player.discoveryError?.let { Text(it) }
                Text(player.title); Text(player.artist)
                Text(TargetPlayers.names[player.packageName] ?: "No current player")
                Text("Playback: ${player.playbackState ?: "unavailable"} | position: ${player.positionMs?.div(1000) ?: "?"} s | duration: ${player.durationMs?.div(1000) ?: "?"} s")
                if (player.remotePlayback) Text("Player reports remote playback; local audio processing is not confirmed.")
                fun supports(action: Long) = state.audio.running && player.actions and action != 0L
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.transport("previous") }, enabled = supports(PlaybackState.ACTION_SKIP_TO_PREVIOUS)) { Text("Previous") }
                    OutlinedButton(onClick = { vm.transport("toggle") }, enabled = supports(if (player.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY) || supports(PlaybackState.ACTION_PLAY_PAUSE)) { Text(if (player.playing) "Pause" else "Play") }
                    OutlinedButton(onClick = { vm.transport("next") }, enabled = supports(PlaybackState.ACTION_SKIP_TO_NEXT)) { Text("Next") }
                }
                val duration = player.durationMs
                if (duration != null && duration > 0 && player.positionMs != null) {
                    var seek by remember(player.packageName, player.title, duration) { mutableFloatStateOf(player.positionMs.toFloat()) }
                    var seeking by remember { mutableStateOf(false) }
                    LaunchedEffect(player.positionMs, duration, seeking) {
                        if (!seeking) seek = player.positionMs.toFloat().coerceIn(0f, duration.toFloat())
                    }
                    Slider(seek, { seeking = true; seek = it },
                        onValueChangeFinished = { vm.transport("seek", seek.toLong()); seeking = false },
                        valueRange = 0f..duration.toFloat(), enabled = supports(PlaybackState.ACTION_SEEK_TO))
                }
                state.audio.transportError?.let { Text(it) }
                Text("Output inventory: ${state.audio.outputs.description()}")
                Text(state.audio.outputs.note)
                val native = engine.engineKind == EngineKind.NATIVE_EQUALIZER &&
                    (engine.target != null || settings.backendPreference == BackendPreference.NATIVE_COMPATIBILITY)
                if (native) {
                    Text("Native compatibility controls: actual bands only")
                    Text("Upstream preamp unavailable. Ten-range settings and presets are retained separately.")
                    val centers = engine.capabilities.bands.map { it.centerMilliHz }
                    engine.capabilities.bands.forEachIndexed { index, band ->
                        val gain = if (settings.native.centersMilliHz == centers) settings.native.gainsDb[index] else band.levelMilliBel / 100f
                        Text("Actual readback: ${db(band.levelMilliBel / 100f)} dB")
                        GainRow(label(band.centerMilliHz / 1000f), gain,
                            maxOf(-12f, engine.capabilities.minMilliBel / 100f), minOf(12f, engine.capabilities.maxMilliBel / 100f),
                            state.stored.loaded && engine.canProcess) { vm.nativeGain(index, it) }
                    }
                } else {
                    Text("Ten spectral ranges (-12..+12 dB)")
                    if (!engine.canProcess) Text("Saved configuration only; audio is waiting for a verified player session.")
                    GraphicEqDefinition.nominalHz.forEachIndexed { index, hz ->
                        GainRow(label(hz), settings.graphic.gainsDb[index], -12f, 12f, state.stored.loaded) { vm.graphicGain(index, it) }
                    }
                    Text("Automatic input gain: ${db(AutomaticHeadroom.inputGainDb(settings.graphic.gainsDb, settings.graphic.preamp))} dB")
                    Text("Actual input gain: ${engine.preampDb?.let(::db) ?: "unavailable"} dB | margin: ${settings.graphic.preamp.safetyMarginDb} dB")
                    GainRow("Additional attenuation", settings.graphic.preamp.extraAttenuationDb, 0f, 12f, state.stored.loaded, vm::extraAttenuation)
                }
                Text("${if (native) "Stored ten-range preset" else "Preset"}: ${state.currentPreset?.name ?: "Custom settings"}")
                Text("Local preset verification")
                val canUseTen = state.stored.loaded && !native
                PresetCatalog.builtIns.forEach { preset ->
                    TextButton(onClick = { vm.loadPreset(preset.id) }, enabled = canUseTen) { Text("Load ${preset.name}") }
                }
                OutlinedTextField(presetName, { presetName = it.take(64) }, label = { Text("Custom preset name / new name") })
                OutlinedButton(onClick = { vm.savePreset(presetName) }, enabled = canUseTen && presetName.isNotBlank()) { Text("Save current") }
                settings.customPresets.forEach { preset ->
                    Text(preset.name)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.loadPreset(preset.id) }, enabled = canUseTen) { Text("Load") }
                        TextButton(onClick = { vm.renamePreset(preset.id, presetName) }, enabled = state.stored.loaded && presetName.isNotBlank()) { Text("Rename") }
                        TextButton(onClick = { vm.deletePreset(preset.id) }, enabled = state.stored.loaded) { Text("Delete") }
                    }
                }
                Text("Offline storage. Final UI is deferred.")
            }
        }
    }
}
@Composable
private fun GainRow(label: String, gain: Float, min: Float, max: Float, enabled: Boolean, change: (Float) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("$label: ${db(gain)} dB", Modifier.weight(1f))
        TextButton(onClick = { change((gain - 1f).coerceIn(min, max)) }, enabled = enabled && gain > min) { Text("-") }
        TextButton(onClick = { change((gain + 1f).coerceIn(min, max)) }, enabled = enabled && gain < max) { Text("+") }
    }
}
private fun db(gain: Float) = String.format(Locale.US, "%+.1f", gain)
private fun label(hz: Float) = if (hz >= 1000) "${hz / 1000} kHz" else "${hz.toInt()} Hz"
