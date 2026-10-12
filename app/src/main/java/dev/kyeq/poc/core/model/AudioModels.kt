package dev.kyeq.poc.core.model

import kotlin.math.abs

enum class EngineKind { NATIVE_EQUALIZER, DYNAMICS_PROCESSING }
enum class GraphicTopology { NONE, NATIVE_FIXED_CENTERS, SPECTRAL_RANGES }
data class SpectralBandReadback(val index: Int, val upperCutoffHz: Float, val gainDb: Float, val enabled: Boolean)
data class ChannelReadback(val index: Int, val inputGainDb: Float, val bands: List<SpectralBandReadback>)

data class DynamicsReadback(
    val name: String, val uuid: String, val hasControl: Boolean, val enabled: Boolean,
    val variant: Int, val preferredFrameMs: Float, val preEqInUse: Boolean,
    val preEqBandCount: Int, val mbcInUse: Boolean, val postEqInUse: Boolean,
    val limiterInUse: Boolean, val channels: List<ChannelReadback>,
    val preEqEnabledOnAllChannels: Boolean,
)

enum class SessionSource { PLAYER_BROADCAST, PLAYER_PANEL, MANUAL_DIAGNOSTIC }
data class SessionTarget(val id: Int, val packageName: String, val source: SessionSource)
data class EqBand(val index: Int, val centerMilliHz: Int, val levelMilliBel: Int)
data class AudioCapabilities(
    val bands: List<EqBand> = emptyList(),
    val minMilliBel: Int = 0,
    val maxMilliBel: Int = 0,
    val supportsPreamp: Boolean = false,
    val supportsExactResponseCurve: Boolean = false,
    val topology: GraphicTopology = GraphicTopology.NONE,
    val gainRangeIsProductLimit: Boolean = false,
    val channelCount: Int? = null,
) {
    val supportsGraphicEq get() = bands.isNotEmpty()
    val graphicBandCount get() = bands.size.takeIf { it > 0 }
    val supportsParametricEq = false
    val supportsPeak = false
    val supportsLowShelf = false
    val supportsHighShelf = false
    val supportsQ = false
    val gainRangeDb get() = minMilliBel / 100f..maxMilliBel / 100f
}
data class EngineFailure(
    val kind: EngineKind, val reason: String, val effectName: String = "",
    val uuid: String = "", val readback: DynamicsReadback? = null,
)
data class EngineSnapshot(
    val target: SessionTarget? = null,
    val engineKind: EngineKind = EngineKind.NATIVE_EQUALIZER,
    val implementationUuid: String = "",
    val attachmentGeneration: Long = 0,
    val lastNativeDpReadback: DynamicsReadback? = null,
    val channels: List<ChannelReadback> = emptyList(),
    val preampDb: Float? = null,
    val preferredFrameMs: Float? = null,
    val architectureVerified: Boolean = false,
    val requestError: String? = null,
    val compatibilityReason: String? = null,
    val preferredFailure: EngineFailure? = null,
    val effectName: String = "",
    val hasControl: Boolean = false,
    val enabled: Boolean = false,
    val capabilities: AudioCapabilities = AudioCapabilities(),
    val testBand: Int? = null,
    val requestedMilliBel: Int? = null,
    val message: String = "Start the probe, then restart playback in your music app.",
    val error: String? = null,
) {
    val canProcess get() = target != null && hasControl && capabilities.bands.isNotEmpty() && error == null
    val canTest get() = canProcess // Diagnostic compatibility only.
}

enum class GraphicComparisonMode { BOOSTED_RANGE, MATCHED_FLAT, BYPASS, OTHER }
data class GraphicComparison(
    val rangeIndex: Int,
    val boostSnapshot: EngineSnapshot,
    val playerPackage: String,
    val outputInventory: String,
) {
    fun matchesContext(engine: EngineSnapshot, player: String, outputs: String): Boolean =
        engine.canTest && engine.architectureVerified && engine.engineKind == EngineKind.DYNAMICS_PROCESSING &&
            engine.target == boostSnapshot.target && engine.attachmentGeneration == boostSnapshot.attachmentGeneration &&
            player == playerPackage && outputs == outputInventory
    fun mode(engine: EngineSnapshot): GraphicComparisonMode {
        if (!engine.enabled) return GraphicComparisonMode.BYPASS
        if (engine.channels.isEmpty() || engine.channels.any { !it.inputGainDb.isFinite() || abs(it.inputGainDb - (boostSnapshot.preampDb ?: Float.NaN)) > 0.02f || boostSnapshot.preampDb == null }) {
            return GraphicComparisonMode.OTHER
        }
        if (engine.channels.all { it.bands.all { band -> abs(band.gainDb) <= 0.02f } }) return GraphicComparisonMode.MATCHED_FLAT
        if (engine.channels.size == boostSnapshot.channels.size && engine.channels.zip(boostSnapshot.channels).all { (a, b) ->
                a.bands.size == b.bands.size && a.bands.zip(b.bands).all { (x, y) ->
                    x.index == y.index && abs(x.gainDb - y.gainDb) <= 0.02f &&
                        abs(x.upperCutoffHz - y.upperCutoffHz) <= 0.02f
                }
            }) return GraphicComparisonMode.BOOSTED_RANGE
        return GraphicComparisonMode.OTHER
    }
    val isSpotifyBroadcastPath get() = boostSnapshot.target?.let {
        it.id > 0 && it.packageName == "com.spotify.music" && it.source == SessionSource.PLAYER_BROADCAST
    } == true && playerPackage == "com.spotify.music"
}
data class RangeListeningResult(
    val timestamp: String, val comparison: GraphicComparison, val observation: String, val notes: String,
    val mode: GraphicComparisonMode, val observedSnapshot: EngineSnapshot,
)

/** Pure ownership checks: late CLOSE broadcasts must not release another player's session. */
class SessionRegistry {
    private val sessions = linkedMapOf<Int, SessionTarget>()
    fun open(target: SessionTarget): Boolean {
        if (target.id <= 0 || target.packageName.isBlank()) return false
        sessions.remove(target.id)
        sessions[target.id] = target
        return true
    }
    fun close(id: Int, owner: String): Boolean =
        if (sessions[id]?.packageName == owner) { sessions.remove(id); true } else false
    fun removePackage(owner: String) { sessions.entries.removeAll { it.value.packageName == owner } }
    fun clear() { sessions.clear() }
    fun all(): List<SessionTarget> = sessions.values.toList().asReversed()
}
object TargetPlayers {
    val names = linkedMapOf(
        "com.spotify.music" to "Spotify",
        "com.google.android.apps.youtube.music" to "YouTube Music",
        "com.apple.android.music" to "Apple Music",
        "com.aspiro.tidal" to "TIDAL",
        "com.extreamsd.usbaudioplayerpro" to "UAPP",
    )
    fun accepts(packageName: String) = packageName in names
    fun canProcess(packageName: String) = accepts(packageName) && packageName != "com.extreamsd.usbaudioplayerpro"
}
