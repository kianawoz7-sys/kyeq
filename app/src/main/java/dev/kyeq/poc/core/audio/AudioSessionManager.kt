package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

data class SessionState(
    val engine: EngineSnapshot = EngineSnapshot(engineKind = EngineKind.DYNAMICS_PROCESSING),
    val sessions: List<SessionTarget> = emptyList(),
    val message: String = "Waiting for a positive player audio session.",
)
/** Serialized by the service worker. Media metadata never becomes an audio-session identifier. */
class AudioSessionManager(
    private val engine: PreferredAudioEngine,
    private val event: (String) -> Unit = {},
    private val headroom: HeadroomPolicy = AutomaticHeadroom,
) {
    private val registry = SessionRegistry()
    private var player = ""
    private var playing = false
    private var lastConfirmedPlayer = ""
    private var settings = FoundationSettings()
    var state = SessionState()
        private set
    private fun publish(snapshot: EngineSnapshot, message: String = state.message): SessionState {
        state = SessionState(snapshot, registry.all(), message)
        return state
    }
    fun settingsChanged(next: FoundationSettings): SessionState {
        val backendChanged = next.backendPreference != settings.backendPreference
        val audioChanged = next.enabled != settings.enabled || next.backendPreference != settings.backendPreference ||
            next.graphic != settings.graphic || next.native != settings.native
        settings = next
        if (!audioChanged) return state
        // Gain edits keep the same handle/session. Avoid select()->refresh()->getConfig on every edit.
        val selected = if (backendChanged) engine.select(settings.backendPreference) else state.engine
        return if (selected.target != null) applySettings(selected) else publish(selected)
    }
    fun restoreSettings(): SessionState {
        val selected = engine.select(settings.backendPreference)
        return if (selected.target != null) applySettings(selected) else publish(selected)
    }
    fun metadataUnavailable(): SessionState {
        // No permission or a transient metadata read failure is not an audio CLOSE.
        player = ""; playing = false
        return state
    }
    fun playerChanged(packageName: String, isPlaying: Boolean): SessionState {
        val changed = packageName != player
        val restarted = isPlaying && !playing
        val previous = player
        player = packageName; playing = isPlaying
        if (player.isBlank() && lastConfirmedPlayer.isNotBlank()) {
            val gone = lastConfirmedPlayer
            lastConfirmedPlayer = ""
            registry.removePackage(gone)
            if (state.engine.target?.packageName == gone) publish(engine.release(), "Media controller ended; waiting for fresh OPEN.")
        } else if (player.isNotBlank()) lastConfirmedPlayer = player
        if (changed) {
            event("Media player changed to ${player.ifBlank { "none" }}; token is not an audio session ID.")
            if (player.isNotBlank() && state.engine.target?.packageName != player) publish(engine.release())
            if (player.isBlank() && previous.isNotBlank()) registry.removePackage(previous)
            if (player.isNotBlank() && !TargetPlayers.canProcess(player))
                return publish(engine.release(), "This player's private audio path is unsupported.")
            val candidate = registry.all().firstOrNull { it.packageName == player }
            if (candidate != null && (state.engine.target != candidate || !state.engine.canProcess)) return attach(candidate)
        } else if (restarted && !state.engine.canProcess) {
            registry.all().firstOrNull { it.packageName == player }?.let { return attach(it) }
        }
        return publish(state.engine)
    }
    fun open(target: SessionTarget): SessionState {
        // Extras are claimed ownership; Android broadcasts do not authenticate that claim.
        if (!TargetPlayers.canProcess(target.packageName) || !registry.open(target)) {
            event("Ignored unknown/unsupported player or non-positive audio session.")
            return state
        }
        event("OPEN ${target.id} ${target.packageName} ${target.source}")
        return if (player.isBlank() || player == target.packageName) attach(target) else publish(state.engine)
    }
    private fun attach(target: SessionTarget): SessionState {
        engine.select(settings.backendPreference)
        return applySettings(engine.attach(target))
    }
    fun close(id: Int, owner: String): SessionState {
        if (!registry.close(id, owner)) { event("Ignored stale or wrong-owner CLOSE $id $owner"); return state }
        event("CLOSE $id $owner")
        return if (state.engine.target?.let { it.id == id && it.packageName == owner } == true)
            publish(engine.release(), "Player closed its audio session; waiting for fresh OPEN.")
        else publish(state.engine)
    }
    private fun applySettings(attached: EngineSnapshot): SessionState {
        if (!attached.canProcess) return publish(attached)
        var configured = if (attached.engineKind == EngineKind.DYNAMICS_PROCESSING) {
            engine.configureGraphic(settings.graphic.gainsDb, headroom.inputGainDb(settings.graphic.gainsDb, settings.graphic.preamp))
        } else {
            val centers = attached.capabilities.bands.map { it.centerMilliHz }
            val gains = if (settings.native.centersMilliHz == centers) settings.native.gainsDb else List(centers.size) { 0f }
            val range = attached.capabilities.gainRangeDb
            engine.configureGraphic(gains.map { it.coerceIn(range.start, range.endInclusive) }, null)
        }
        if (configured.engineKind == EngineKind.DYNAMICS_PROCESSING && !configured.canProcess) {
            val fallback = engine.fallback(configured)
            event(fallback.compatibilityReason ?: "DP parameters failed; native fallback requested.")
            return applySettings(fallback)
        }
        if (configured.canProcess && configured.enabled != settings.enabled) configured = engine.enable(settings.enabled)
        configured.compatibilityReason?.let(event)
        return publish(configured, if (configured.canProcess)
            "Attached to ${configured.target?.packageName}, positive session ${configured.target?.id}."
            else configured.error ?: "Waiting for a usable effect.")
    }
    fun refresh(): SessionState {
        val snapshot = engine.refresh()
        // Native ports may report control loss without throwing. Release that foreign handle too.
        if (snapshot.target != null && !snapshot.hasControl && snapshot.error == null) {
            return publish(engine.invalidate(snapshot,
                "Audio-effect control lost; waiting for playback restart or fresh OPEN."))
        }
        return publish(snapshot)
    }
    fun diagnosticSelect(preference: BackendPreference): SessionState = publish(engine.select(preference))
    fun diagnosticAttach(id: Int): SessionState =
        registry.all().firstOrNull { it.id == id }?.let { publish(engine.attach(it)) } ?: state
    fun diagnostic(block: (DiagnosticAudioEngine) -> EngineSnapshot): SessionState = publish(block(engine))
    fun stop(): SessionState {
        registry.clear(); player = ""; playing = false; lastConfirmedPlayer = ""
        return publish(engine.release(), "Audio service stopped; effects released.")
    }
}
