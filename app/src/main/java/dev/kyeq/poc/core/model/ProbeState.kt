package dev.kyeq.poc.core.model

import android.graphics.Bitmap
import android.os.Build
import android.util.Log
import dev.kyeq.poc.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import kotlin.math.abs

data class PlayerSnapshot(
    val packageName: String = "", val title: String = "No music detected",
    val artist: String = "Play a track in your music app.", val artwork: Bitmap? = null,
    val playing: Boolean = false, val actions: Long = 0,
    val positionMs: Long? = null, val durationMs: Long? = null,
    val playbackState: Int? = null, val remotePlayback: Boolean = false,
    val discoveryReliable: Boolean = false, val discoveryError: String? = null,
)
data class ProbeState(
    val running: Boolean = false,
    val mediaAccess: Boolean = false,
    val player: PlayerSnapshot = PlayerSnapshot(),
    val sessions: List<SessionTarget> = emptyList(),
    val engine: EngineSnapshot = EngineSnapshot(),
    val outputContext: String = "No output devices reported",
    val lastObservation: String = "Not tested",
    val activeComparison: GraphicComparison? = null,
    val listeningResults: List<RangeListeningResult> = emptyList(),
    val log: List<String> = emptyList(),
)
object ProbeStore {
    private val mutable = MutableStateFlow(ProbeState())
    val state = mutable.asStateFlow()
    private val evidence = mutableListOf<JSONObject>()
    // Service worker and diagnostic UI share this bounded evidence store.
    @Synchronized fun update(transform: (ProbeState) -> ProbeState) { mutable.value = transform(mutable.value) }
    @Synchronized fun event(message: String, includeSnapshot: Boolean = true) {
        val line = "${Instant.now()}  $message"
        Log.i("kyEQ-PoC", line)
        update { it.copy(log = (it.log + line).takeLast(120)) }
        val item = JSONObject().put("timestamp", Instant.now().toString()).put("event", message)
        if (includeSnapshot) item.put("snapshot", snapshot())
        evidence.add(item)
        if (evidence.size > 240) evidence.removeAt(0)
    }
    @Synchronized fun beginComparison(rangeIndex: Int) {
        val s = mutable.value
        val e = s.engine
        if (rangeIndex !in 0..9 || !e.canTest || !e.architectureVerified || e.capabilities.graphicBandCount != 10 || !e.enabled || e.engineKind != EngineKind.DYNAMICS_PROCESSING) return
        val correct = e.channels.isNotEmpty() && e.channels.all { channel ->
            abs(channel.inputGainDb + 9f) <= 0.02f && channel.bands.size == 10 && channel.bands.all { band ->
                abs(band.gainDb - if (band.index == rangeIndex) 6f else 0f) <= 0.02f
            }
        }
        if (!correct) return
        update { it.copy(activeComparison = GraphicComparison(rangeIndex, e, s.player.packageName, s.outputContext)) }
    }
    @Synchronized fun observation(value: String, notes: String = "") {
        val s = mutable.value
        val comparison = s.activeComparison?.takeIf {
            it.matchesContext(s.engine, s.player.packageName, s.outputContext)
        }
        val result = comparison?.let {
            RangeListeningResult(Instant.now().toString(), it, value, notes, it.mode(s.engine), s.engine)
        }
        update { it.copy(lastObservation = "$value. $notes".trim(),
            listeningResults = if (result != null) (it.listeningResults + result).takeLast(100) else it.listeningResults) }
        event("MANUAL LISTENING OBSERVATION: $value. $notes (operator supplied, not measured)")
    }
    private fun jsonNumber(value: Float): Any = if (value.isFinite()) value else value.toString()
    private fun channelsJson(channels: List<ChannelReadback>) = JSONArray(channels.map { channel ->
        JSONObject().put("index", channel.index).put("inputGainDb", jsonNumber(channel.inputGainDb))
            .put("actualBandCount", channel.bands.size)
            .put("bands", JSONArray(channel.bands.map { band ->
                JSONObject().put("index", band.index).put("upperCutoffHz", jsonNumber(band.upperCutoffHz))
                    .put("gainDb", jsonNumber(band.gainDb)).put("enabled", band.enabled)
            }))
    })
    private fun dynamicsJson(r: DynamicsReadback) = JSONObject()
        .put("effectName", r.name).put("implementationUuid", r.uuid)
        .put("hasControlAtReadback", r.hasControl).put("enabledAtReadback", r.enabled)
        .put("variant", r.variant).put("preferredFrameMs", jsonNumber(r.preferredFrameMs))
        .put("actualChannelCount", r.channels.size)
        .put("preEqInUse", r.preEqInUse).put("actualPreEqBandCount", r.preEqBandCount)
        .put("preEqEnabledOnAllChannels", r.preEqEnabledOnAllChannels)
        .put("mbcInUse", r.mbcInUse).put("postEqInUse", r.postEqInUse).put("limiterInUse", r.limiterInUse)
        .put("channels", channelsJson(r.channels))
    private fun engineJson(e: EngineSnapshot) = JSONObject()
        .put("sessionId", e.target?.id ?: JSONObject.NULL)
        .put("claimedSessionPackage", e.target?.packageName ?: JSONObject.NULL)
        .put("sessionSource", e.target?.source?.name ?: JSONObject.NULL)
        .put("backend", e.engineKind.name).put("attachmentGeneration", e.attachmentGeneration)
        .put("effectName", e.effectName).put("implementationUuid", e.implementationUuid)
        .put("compatibilityReason", e.compatibilityReason ?: JSONObject.NULL)
        .put("preferredEngineFailure", e.preferredFailure?.let {
            JSONObject().put("backend", it.kind.name).put("reason", it.reason)
                .put("effectName", it.effectName).put("uuid", it.uuid)
                .put("lastReadback", it.readback?.let { r -> dynamicsJson(r) } ?: JSONObject.NULL)
        } ?: JSONObject.NULL)
        .put("hasControl", e.hasControl).put("enabled", e.enabled)
        .put("architectureReadbackVerified", e.architectureVerified)
        .put("preferredFrameMs", e.preferredFrameMs?.let { jsonNumber(it) } ?: JSONObject.NULL)
        .put("preampDb", e.preampDb?.let { jsonNumber(it) } ?: JSONObject.NULL)
        .put("actualChannelCount", e.capabilities.channelCount ?: JSONObject.NULL)
        .put("actualPreEqBandCount", if (e.architectureVerified) e.lastNativeDpReadback?.preEqBandCount ?: JSONObject.NULL else JSONObject.NULL)
        .put("lastNativeDpReadback", e.lastNativeDpReadback?.let { dynamicsJson(it) } ?: JSONObject.NULL)
        .put("lastNativeDpReadbackIsHistorical", e.error != null)
        .put("actualChannels", channelsJson(e.channels))
        .put("capabilities", JSONObject()
            .put("supportsGraphicEq", e.capabilities.supportsGraphicEq)
            .put("graphicBandCount", e.capabilities.graphicBandCount ?: JSONObject.NULL)
            .put("topology", e.capabilities.topology.name)
            .put("gainRangeIsProductLimit", e.capabilities.gainRangeIsProductLimit)
            .put("supportsParametricEq", e.capabilities.supportsParametricEq)
            .put("supportsQ", e.capabilities.supportsQ)
            .put("supportsPeak", e.capabilities.supportsPeak)
            .put("supportsLowShelf", e.capabilities.supportsLowShelf)
            .put("supportsHighShelf", e.capabilities.supportsHighShelf)
            .put("supportsPreamp", e.capabilities.supportsPreamp)
            .put("supportsExactResponseCurve", e.capabilities.supportsExactResponseCurve))
        .put("minMilliBel", e.capabilities.minMilliBel).put("maxMilliBel", e.capabilities.maxMilliBel)
        .put("frequencyLabelsAreNominal", e.capabilities.topology == GraphicTopology.SPECTRAL_RANGES)
        .put("graphicBands", JSONArray(e.capabilities.bands.map { band ->
            JSONObject().put("index", band.index).put("centerMilliHz", band.centerMilliHz).put("levelMilliBel", band.levelMilliBel)
        }))
        .put("unsupportedRequest", e.requestError ?: JSONObject.NULL)
        .put("error", e.error ?: JSONObject.NULL).put("message", e.message)
    private fun snapshot(): JSONObject {
        val s = mutable.value
        return engineJson(s.engine).put("running", s.running).put("mediaAccess", s.mediaAccess)
            .put("activePlayer", s.player.packageName).put("mediaPlaying", s.player.playing)
            .put("playbackPositionMs", s.player.positionMs ?: JSONObject.NULL)
            .put("durationMs", s.player.durationMs ?: JSONObject.NULL)
            .put("remotePlayback", s.player.remotePlayback)
            .put("storedEq", storedSettingsJson())
            .put("outputDeviceInventory", s.outputContext).put("outputRouteAutomaticallyVerified", false)
            .put("selectedRangeIndex", s.activeComparison?.takeIf {
                it.matchesContext(s.engine, s.player.packageName, s.outputContext)
            }?.rangeIndex ?: JSONObject.NULL)
            .put("operatorObservation", s.lastObservation)
    }
    private fun storedSettingsJson(): JSONObject {
        val settings = dev.kyeq.poc.KyEqGraph.repository.state.value.settings
        return JSONObject().put("enabled", settings.enabled).put("backendPreference", settings.backendPreference.name)
            .put("gainsPendingPersistence", dev.kyeq.poc.KyEqGraph.repository.state.value.gainsPendingPersistence)
            .put("nominalGraphicGainsDb", JSONArray(settings.graphic.gainsDb))
            .put("safetyMarginDb", settings.graphic.preamp.safetyMarginDb)
            .put("extraAttenuationDb", settings.graphic.preamp.extraAttenuationDb)
            .put("currentPresetId", settings.currentPresetId ?: JSONObject.NULL)
            .put("customPresetCount", settings.customPresets.size)
    }
    @Synchronized fun report(): String {
        val s = mutable.value
        return JSONObject().put("schemaVersion", 4).put("appVersion", BuildConfig.VERSION_NAME)
            .put("testStage", "PHASE2_FOUNDATION_DIAGNOSTICS").put("generatedAt", Instant.now().toString())
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
            .put("androidApi", Build.VERSION.SDK_INT).put("buildFingerprint", Build.FINGERPRINT)
            .put("audibleProcessingAutomaticallyVerified", false).put("outputRouteAutomaticallyVerified", false)
            .put("note", "Listening outcomes and route notes are operator supplied. Native readback is not audible verification. Historical Phase 1 results are user reported; this export diagnoses the current foundation build.")
            .put("current", snapshot())
            .put("listeningResults", JSONArray(s.listeningResults.map { result ->
                val comparison = result.comparison
                JSONObject().put("timestamp", result.timestamp).put("rangeIndex", comparison.rangeIndex)
                    .put("nominalFrequencyHz", comparison.boostSnapshot.capabilities.bands[comparison.rangeIndex].centerMilliHz / 1000f)
                    .put("isolatedBoostDb", 6).put("matchedPreampDb", -9)
                    .put("observation", result.observation).put("operatorNotes", result.notes)
                    .put("comparisonModeAtObservation", result.mode.name)
                    .put("activePlayerAtSelection", comparison.playerPackage)
                    .put("outputInventoryAtSelection", comparison.outputInventory)
                    .put("isSpotifyPlayerBroadcastPath", comparison.isSpotifyBroadcastPath)
                    .put("actualOutputRouteVerified", false)
                    .put("boostConfiguration", engineJson(comparison.boostSnapshot))
                    .put("observedConfiguration", engineJson(result.observedSnapshot))
            }))
            .put("events", JSONArray(evidence)).toString(2)
    }
}

