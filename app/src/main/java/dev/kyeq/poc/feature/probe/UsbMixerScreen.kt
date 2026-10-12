package dev.kyeq.poc.feature.probe

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.platform.LocalContext
import dev.kyeq.poc.core.player.usb.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable fun UsbMixerScreen(onBack: () -> Unit, vm: UsbMixerViewModel = viewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val playback by vm.playback.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var payload by remember { mutableStateOf("") }
    var observation by rememberSaveable(state.attempt?.timeMs) { mutableStateOf("") }
    var allOutputs by rememberSaveable { mutableStateOf(false) }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val copy = payload
            val result = withContext(Dispatchers.IO) { runCatching {
                requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(copy.toByteArray()) }
            } }
            Toast.makeText(context, if (result.isSuccess) "Report saved" else "Could not save report", Toast.LENGTH_SHORT).show()
        }
    }
    val scheme = if(isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
    MaterialTheme(colorScheme = scheme) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TextButton(onClick = onBack) { Text("Back to audio diagnostics") }
                Text("USB preferred mixer · experimental", style = MaterialTheme.typography.titleLarge)
                Text("Public Android 14 API test. Rate matching is not proof of bit-perfect samples. Hardware display must be recorded manually.")
                Text("API ${state.api} · local service ${if(state.serviceConnected) "connected" else "not connected"}")
                TextButton(onClick = vm::refresh, enabled = !state.refreshing) { Text("Probe output devices") }
                TextButton(onClick = { allOutputs=!allOutputs }) { Text(if(allOutputs) "Show USB outputs only" else "Show all Android outputs (${state.outputs.size})") }
                if(state.outputs.none {it.usb}) Text("No USB audio output connected.")
                state.outputs.filter {it.usb || allOutputs}.forEach { device ->
                    Text("${device.name} · id ${device.id} · type ${device.type}\n${device.address}")
                    Text("Device formats (not mixer proof): rates ${device.rates}; encodings ${device.encodings}; channels ${device.channels}",
                        style = MaterialTheme.typography.bodySmall)
                    if(device.usb) {
                        var expanded by remember(device.id) {mutableStateOf(false)}
                        OutlinedButton(onClick = { vm.device(device.id) }, enabled = !state.transitioning) {
                            Text(if(state.selectedDeviceId==device.id) "Selected USB output" else "Select this USB output")
                        }
                        Text("Supported mixer attributes: ${device.mixers.size} · BIT_PERFECT entries: ${device.mixers.count { it.bitPerfect }}")
                        device.queryError?.let { Text("Query error: $it") }
                        TextButton(onClick={expanded=!expanded}) {Text(if(expanded) "Hide mixer formats" else "Show complete mixer formats")}
                        if(expanded) device.mixers.forEachIndexed { index, mixer -> Text("#$index ${pcm(mixer.pcm)} · ${if(mixer.bitPerfect) "BIT_PERFECT SUPPORTED" else "DEFAULT supported"}",
                            style = MaterialTheme.typography.bodySmall) }
                        if(device.mixers.isEmpty()) Text("No configurable mixer attributes returned. Normal Android playback remains available.")
                    }
                }
                val selected = state.selected
                Text("Active request mode: ${state.mode}")
                if(state.transitioning) Text("Releasing AudioTrack before changing mixer…")
                Button(onClick = { vm.mode(UsbMixerMode.ANDROID) }, enabled = !state.transitioning) { Text("Normal Android output / clear request") }
                OutlinedButton(onClick = { vm.mode(UsbMixerMode.NATIVE_RATE) }, enabled = state.api>=34 &&
                    !state.transitioning && state.serviceConnected && selected?.mixers?.any { it.behavior==0 }==true) { Text("USB Native Rate · DEFAULT request") }
                Text("BIT_PERFECT advertised: ${selected?.mixers?.any { it.bitPerfect } ?: false}. Bit-perfect playback is not implemented/verified; this native-rate prototype retains Media3's PCM ramp.")
                Text("Choose the real file from Library first. Native Rate enables float output/decoder negotiation; the actual decoder and AudioTrack format are shown below. Only an exactly matching advertised mixer is requested. This is native-rate testing, not bit-perfect playback.",
                    style = MaterialTheme.typography.bodySmall)
                Text(playback.current?.let { "${it.displayTitle}\nSource: ${it.sampleRateHz ?: "unknown"} Hz · ${it.bitDepth ?: "unknown"}-bit · ${it.formatLabel ?: "unknown"}" } ?: "No local track selected")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { vm.transport("previous") }, enabled = playback.canPrevious) { Text("Previous") }
                    TextButton(onClick = { vm.transport("toggle") }, enabled = playback.canPlayPause) { Text(if(playback.playing) "Pause" else "Play") }
                    TextButton(onClick = { vm.transport("next") }, enabled = playback.canNext) { Text("Next") }
                }
                state.attempt?.let { a ->
                    Text("Last track attempt: ${a.mode}\nDecoded PCM: ${a.decoded?.let(::pcm) ?: "unknown"}\nPlayback AudioTrack: ${pcm(a.playback)}")
                    Text("Requested mixer: ${a.requested?.let { pcm(it.pcm)+" / behavior "+it.behavior } ?: "none"}\nsetPreferredMixerAttributes: ${a.setResult ?: "not called"}\nPreferred readback: ${a.readback?.let { pcm(it.pcm)+" / behavior "+it.behavior } ?: "none"}")
                    Text("Route request: ${a.routeRequest ?: "not requested"}\nActual routed output: ${a.routed?.let { "${it.name} · id ${it.id} · type ${it.type}" } ?: "unavailable"}\nAudio session: ${a.sessionId ?: "unavailable"}")
                    Text("AudioTrack play state: ${a.audioTrackPlayState ?: "unavailable"} · played frames: ${a.playedFrames ?: "unavailable"}",
                        style = MaterialTheme.typography.bodySmall)
                    a.error?.let { Text("Fallback reason: $it") }
                    OutlinedTextField(observation, { observation=it }, label = { Text("DAC display · manual observation") }, modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = { vm.observed(observation) }) { Text("Record DAC display") }
                    Text("Saved observation: ${a.dacDisplay ?: "not verified"}")
                }
                state.error?.let { Text(it) }
                Text("Last clearPreferredMixerAttributes result: ${state.clearResult ?: "not called"}")
                Button(onClick = { payload=vm.json(); export.launch("kyEQ-usb-mixer-${System.currentTimeMillis()}.json") }) { Text("Export USB JSON") }
            }
        }
    }
}
private fun pcm(f: PcmFormat) = "${f.sampleRate} Hz · ${encoding(f.encoding)} · mask 0x${f.channelMask.toString(16)} · ${f.channelCount} ch · index mask 0x${f.channelIndexMask.toString(16)}"
private fun encoding(value: Int) = when(value) { 2->"PCM16 (2)"; 3->"PCM8 (3)"; 4->"PCM_FLOAT (4)"; 21->"PCM24_PACKED (21)"; 22->"PCM32 (22)"; else->"encoding $value" }
