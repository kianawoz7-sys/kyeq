package dev.kyeq.poc.feature.probe

import android.Manifest
import android.media.session.PlaybackState
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.core.audio.AudioProbeService as Probe
import dev.kyeq.poc.core.model.*
import kotlinx.coroutines.*
import java.util.Locale

@Composable
fun ProbeScreen(onMediaAccess: () -> Unit, vm: ProbeViewModel = viewModel(), onUsbDiagnostics: () -> Unit = {}) {
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = isSystemInDarkTheme()
    val background = if (dark) Color(0xFF111110) else Color(0xFFF6F5F2)
    val text = if (dark) Color(0xFFF4F3F1) else Color(0xFF151515)
    val secondary = if (dark) Color(0xFFAAA9A3) else Color(0xFF68686C)
    val accent = if (dark) Color(0xFFB7AD93) else Color(0xFF807A68)
    var diagnostics by remember { mutableStateOf(false) }
    var manualId by remember { mutableStateOf("") }
    var manualOwner by remember { mutableStateOf(TargetPlayers.names.keys.first()) }
    var pathNote by remember { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { vm.start() }
    var pendingReport by remember { mutableStateOf("") }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch {
            val payload = pendingReport
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    requireNotNull(context.contentResolver.openOutputStream(uri)).use { it.write(payload.toByteArray()) }
                }
            }
            Toast.makeText(context, if (result.isSuccess) "Report saved" else "Could not save report", Toast.LENGTH_SHORT).show()
        }
    }
    val scheme = if (dark) darkColorScheme(primary = accent, background = background, surface = Color(0xFF212120), onSurface = text)
        else lightColorScheme(primary = accent, background = background, surface = Color.White, onSurface = text)
    MaterialTheme(colorScheme = scheme) {
        Surface(color = background, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("kyEQ", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text("HIDDEN AUDIO DIAGNOSTICS", fontSize = 10.sp, color = secondary, letterSpacing = 1.sp)
                    }
                    TextButton(onClick = onUsbDiagnostics) { Text("USB preferred mixer diagnostics") }
                    if (!state.mediaAccess) {
                        Panel {
                            Text("See which player is active", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                            Text("Notification access enables music metadata and remote controls. Audio session discovery is a separate step.", color = secondary, fontSize = 14.sp)
                            TextButton(onClick = onMediaAccess) { Text("Enable media access") }
                        }
                    }
                    val artwork = state.player.artwork
                    Box(Modifier.size(220.dp).align(Alignment.CenterHorizontally).clip(RoundedCornerShape(26.dp))
                        .background(accent.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                        if (artwork != null) Image(artwork.asImageBitmap(), "Current album artwork",
                            Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        else Text("", fontSize = 64.sp, color = accent)
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(state.player.title, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
                        Text(state.player.artist, fontSize = 15.sp, color = secondary)
                        Text(TargetPlayers.names[state.player.packageName] ?: "No target media controller", fontSize = 12.sp, color = secondary)
                        Text("Metadata detected: ${state.player.packageName.isNotBlank()} ? audio session: ${state.engine.target?.id ?: "unavailable"}",
                            fontSize = 11.sp, color = secondary)
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Action("Previous", state.running && supports(state, PlaybackState.ACTION_SKIP_TO_PREVIOUS)) {
                            vm.command(Probe.TRANSPORT, transport = "previous")
                        }
                        val playAction = if (state.player.playing) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
                        Action(if (state.player.playing) "Pause" else "Play", state.running &&
                            (supports(state, playAction) || supports(state, PlaybackState.ACTION_PLAY_PAUSE))) {
                            vm.command(Probe.TRANSPORT, transport = "toggle")
                        }
                        Action("Next", state.running && supports(state, PlaybackState.ACTION_SKIP_TO_NEXT)) {
                            vm.command(Probe.TRANSPORT, transport = "next")
                        }
                    }
                    Panel {
                        Text("Preserved Phase 1 diagnostics", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                !state.running -> "Probe stopped"
                                state.engine.error != null -> state.engine.error!!
                                state.engine.target == null -> "Waiting for a player audio session"
                                !state.engine.hasControl -> "Attached ? control held by another equalizer"
                                state.engine.enabled -> "Effect enabled; listening result unverified"
                                else -> "Effect bypassed"
                            }, fontSize = 14.sp, color = secondary,
                        )
                        if (state.running) {
                            Text("Restart the track after starting the probe. If your player offers an Equalizer menu, choose kyEQ there.", fontSize = 12.sp, color = secondary)
                        }
                        Button(onClick = {
                            if (state.running) vm.command(Probe.STOP)
                            else if (Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            else vm.start()
                        }, shape = RoundedCornerShape(14.dp)) { Text(if (state.running) "Stop & release" else "Start audio probe") }
                        Text("Diagnostic controls; saved production settings are restored on Back.", fontSize = 12.sp)
                        Text("Confirm the actual listening output in your notes. Connected devices do not prove the route.", fontSize = 11.sp, color = secondary)
                        Text("Backend: ${state.engine.engineKind}", fontSize = 12.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Action("Native EQ backend", state.running) { vm.command(Probe.SELECT_NATIVE) }
                            Action("DP 10-band backend", state.running && state.engine.target?.source == SessionSource.PLAYER_BROADCAST) {
                                vm.command(Probe.SELECT_DP)
                            }
                        }
                        Text(state.engine.message, fontSize = 12.sp, color = secondary)
                        state.engine.compatibilityReason?.let { Text(it, fontSize = 12.sp, color = secondary) }
                        state.engine.preferredFailure?.let { failure ->
                            Text("Preferred DP failure: ${failure.reason}; historical UUID: ${failure.uuid}", fontSize = 11.sp)
                            failure.readback?.let { rejected ->
                                Text("Rejected DP readback: ${rejected.channels.size} channels; ${rejected.preEqBandCount} PreEQ ranges", fontSize = 11.sp)
                            }
                        }
                        state.engine.requestError?.let { Text(it, fontSize = 12.sp, color = secondary) }
                        state.engine.target?.let {
                            Text("Session ID: ${it.id} | player: ${TargetPlayers.names[it.packageName] ?: it.packageName}", fontSize = 12.sp)
                            Text("Session source: ${it.source}", fontSize = 11.sp, color = secondary)
                        }
                        Text("Effect enabled: ${state.engine.enabled} | hasControl: ${state.engine.hasControl}", fontSize = 12.sp)
                        val c = state.engine.capabilities
                        val dp = state.engine.engineKind == EngineKind.DYNAMICS_PROCESSING
                        if (dp) {
                            Text("Ten-range spectral Graphic EQ diagnostics", fontSize = 12.sp)
                            Text("Preamp: ${state.engine.preampDb?.let { db((it * 100).toInt()) + " dB" } ?: "unavailable"}", fontSize = 12.sp)
                            Text("Architecture readback verified: ${state.engine.architectureVerified}; sound is not automatically verified.",
                                fontSize = 11.sp, color = secondary)
                            val raw = state.engine.lastNativeDpReadback
                            Text("Actual channels: ${raw?.channels?.size ?: "unavailable"} | actual PreEQ bands: ${raw?.preEqBandCount ?: "unavailable"}",
                                fontSize = 12.sp)
                            Text("Implementation UUID: ${state.engine.implementationUuid.ifBlank { "unavailable" }}", fontSize = 11.sp)
                            if (state.engine.error != null && raw != null) {
                                Text("The following native readback was captured before release. DP is now unavailable.",
                                    fontSize = 11.sp, color = secondary)
                            }
                            if (c.topology == GraphicTopology.SPECTRAL_RANGES && c.graphicBandCount == 10) {
                                Text("Each button enables DP, boosts only that range +6 dB and resets the other nine to zero; input gain is -9 dB.",
                                    fontSize = 11.sp, color = secondary)
                                c.bands.forEach { band ->
                                    Action("${freq(band.centerMilliHz)} +6 dB", state.running && state.engine.canTest) {
                                        vm.command(Probe.GRAPHIC_SINGLE, band = band.index)
                                    }
                                }
                                Action("Matched Flat", state.running && state.engine.canTest) { vm.command(Probe.MATCHED_FLAT) }
                                Action("DP Bypass", state.running && state.engine.canTest && state.engine.enabled) { vm.command(Probe.DP_BYPASS) }
                                Text("Matched Flat enables processing with zero range gains and the same preamp. Re-select the same range to alternate.",
                                    fontSize = 11.sp, color = secondary)
                                Text("DP Bypass also bypasses input attenuation, so it is not a level-matched reference.", fontSize = 11.sp, color = secondary)
                            }
                            raw?.let {
                                Text("PreEQ in use: ${it.preEqInUse} | MBC: ${it.mbcInUse} | PostEQ: ${it.postEqInUse} | limiter: ${it.limiterInUse}",
                                    fontSize = 11.sp, color = secondary)
                                Text("Preferred frame: ${it.preferredFrameMs} ms (not measured latency)", fontSize = 11.sp, color = secondary)
                                it.channels.forEach { channel ->
                                    Text("Channel ${channel.index}: input ${channel.inputGainDb} dB | ${channel.bands.size} actual ranges",
                                        fontSize = 12.sp)
                                    channel.bands.forEach { band ->
                                        val nominal = c.bands.getOrNull(band.index)?.let { value -> freq(value.centerMilliHz) }
                                        Text("B${band.index}${nominal?.let { label -> " nominal $label" } ?: ""}: upper cutoff ${band.upperCutoffHz} Hz | gain ${band.gainDb} dB | enabled ${band.enabled}",
                                            fontSize = 11.sp, color = secondary)
                                    }
                                }
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Action("1 kHz +10 dB", state.running && state.engine.canTest) { vm.command(Probe.BOOST) }
                                Action("Flat 0 dB", state.running && state.engine.canTest) { vm.command(Probe.FLAT) }
                            }
                            Action(if (state.engine.enabled) "Bypass native EQ" else "Enable native EQ", state.running && state.engine.canTest) {
                                vm.command(Probe.TOGGLE)
                            }
                            if (c.bands.isNotEmpty()) {
                                Text("${c.bands.size} actual native bands | ${db(c.minMilliBel)} to ${db(c.maxMilliBel)} dB", fontSize = 12.sp)
                                c.bands.forEach { band ->
                                    Text("${freq(band.centerMilliHz)}: ${db(band.levelMilliBel)} dB", fontSize = 12.sp, color = secondary)
                                }
                            }
                            Text("Native uses actual device bands and has no exposed input preamp. Use low listening volume for the boost test.",
                                fontSize = 11.sp, color = secondary)
                        }
                        Text("Public backends have no PEQ or exact response curve.", fontSize = 11.sp, color = secondary)
                    }
                    Panel {
                        Text("Listening result", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Operator observation: ${state.lastObservation}", fontSize = 13.sp, color = secondary)
                        val comparison = state.activeComparison?.takeIf {
                            it.matchesContext(state.engine, state.player.packageName, state.outputContext)
                        }
                        comparison?.let {
                            val band = it.boostSnapshot.capabilities.bands[it.rangeIndex]
                            Text("Selected comparison: ${freq(band.centerMilliHz)} +6 dB vs Matched Flat | now: ${it.mode(state.engine)}",
                                fontSize = 12.sp)
                            Text("Spotify PLAYER_BROADCAST path: ${it.isSpotifyBroadcastPath}. Actual output must be reported by you.",
                                fontSize = 11.sp, color = secondary)
                        }
                        val canObserve = state.running && state.engine.canTest &&
                            (state.engine.engineKind != EngineKind.DYNAMICS_PROCESSING || comparison != null)
                        Text("Listening results are supplied manually. Compare the selected range with Matched Flat before recording.", fontSize = 12.sp, color = secondary)
                        OutlinedTextField(pathNote, { pathNote = it }, label = { Text("Actual output / Spotify version / notes") },
                            placeholder = { Text("e.g. internal speaker; Spotify version; same song passage") }, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Action("Heard change", canObserve) { vm.observation("Heard change", pathNote) }
                            Action("No change", canObserve) { vm.observation("No change", pathNote) }
                        }
                        Action("Inconclusive", canObserve) { vm.observation("Inconclusive", pathNote) }
                        state.listeningResults.groupBy { it.comparison.rangeIndex }.values.map { it.last() }.sortedBy {
                            it.comparison.rangeIndex
                        }.forEach { result ->
                            val band = result.comparison.boostSnapshot.capabilities.bands[result.comparison.rangeIndex]
                            Text("${freq(band.centerMilliHz)}: ${result.observation} (manual, session ${result.observedSnapshot.target?.id})",
                                fontSize = 12.sp, color = secondary)
                        }
                        Text("Diagnostic listening observations are manual. Export JSON for compatibility investigation.",
                            fontSize = 12.sp, color = secondary)
                        TextButton(onClick = {
                            pendingReport = ProbeStore.report()
                            export.launch("kyEQ-audio-probe-${System.currentTimeMillis()}.json")
                        }) { Text("Export local test report") }
                    }
                    TextButton(onClick = { diagnostics = !diagnostics }) { Text(if (diagnostics) "Hide diagnostics" else "Session diagnostics") }
                    if (diagnostics) Panel {
                        Text("Session diagnostics", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                        Text("Native implementation: ${state.engine.effectName.ifBlank { "unavailable" }}", fontSize = 12.sp)
                        Text("Control: ${state.engine.hasControl} ? enabled: ${state.engine.enabled}", fontSize = 12.sp)
                        Text("Connected output inventory (active route unconfirmed): ${state.outputContext}", fontSize = 12.sp, color = secondary)
                        Text("Received player sessions", fontSize = 14.sp)
                        state.sessions.forEach { target ->
                            TextButton(onClick = { vm.command(Probe.ATTACH, session = target.id) }) {
                                Text("${TargetPlayers.names[target.packageName]} ? session ${target.id}")
                            }
                        }
                        if (state.sessions.isEmpty()) Text("None received. Media metadata does not expose audio session IDs.", color = secondary, fontSize = 12.sp)
                        Action("Seek +10s", state.running && supports(state, PlaybackState.ACTION_SEEK_TO)) { vm.command(Probe.TRANSPORT, transport = "seek") }
                        Text("Manual diagnostic attach", fontSize = 14.sp)
                        Text("Use only a current session ID identified with ADB. Manual ownership is unverified; session 0 is rejected.", fontSize = 12.sp, color = secondary)
                        TargetPlayers.names.forEach { (pkg, name) ->
                            TextButton(onClick = { manualOwner = pkg }) { Text("${if (pkg == manualOwner) " " else ""}$name") }
                        }
                        OutlinedTextField(manualId, { manualId = it.filter(Char::isDigit).take(10) },
                            label = { Text("Positive audio session ID") }, modifier = Modifier.fillMaxWidth())
                        Action("Attach diagnostic session", state.running && (manualId.toIntOrNull() ?: 0) > 0) {
                            vm.manual(requireNotNull(manualId.toIntOrNull()), manualOwner)
                        }
                        state.log.takeLast(16).forEach { Text(it, fontSize = 10.sp, color = secondary) }
                    }
                    Text("Offline ? no account ? no network permission", fontSize = 11.sp, color = secondary)
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}
@Composable
private fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.62f))
        .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(26.dp))
        .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}
@Composable
private fun Action(label: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, shape = RoundedCornerShape(14.dp),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)) { Text(label, fontSize = 12.sp) }
}
private fun supports(state: ProbeState, action: Long) = state.player.actions and action != 0L
private fun db(value: Int) = String.format(Locale.US, "%+.1f", value / 100f)
private fun freq(milliHz: Int): String {
    val hz = milliHz / 1000f
    return if (hz >= 1000f) String.format(Locale.US, "%.2f kHz", hz / 1000f)
    else String.format(Locale.US, "%.0f Hz", hz)
}

