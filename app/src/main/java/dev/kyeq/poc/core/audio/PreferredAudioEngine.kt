package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

/** One effect at a time; a rejected DP is released before the same-session native fallback. */
class PreferredAudioEngine(private val factory: (EngineKind) -> AudioEngine) : DiagnosticAudioEngine {
    var preference = BackendPreference.PREFER_DYNAMICS
        private set
    private var backend: AudioEngine? = null
    private var target: SessionTarget? = null
    private var generation = 0L
    private var state = EngineSnapshot(engineKind = EngineKind.DYNAMICS_PROCESSING)
    private var failure: EngineFailure? = null

    fun select(next: BackendPreference): EngineSnapshot {
        if (next == preference) return refresh()
        preference = next
        return target?.let { attach(it) } ?: release()
    }
    private fun label(s: EngineSnapshot): EngineSnapshot = s.copy(attachmentGeneration = generation,
        preferredFailure = failure, compatibilityReason = failure?.let {
            "DynamicsProcessing rejected: ${it.reason}. Native compatibility: ${s.capabilities.graphicBandCount ?: 0} actual bands; ten-range presets are not mapped; input preamp unavailable."
        } ?: if (preference == BackendPreference.NATIVE_COMPATIBILITY) "Native compatibility selected explicitly; actual device bands only, no input preamp." else null)
    private fun validDp(s: EngineSnapshot) = s.canProcess && s.architectureVerified &&
        s.capabilities.topology == GraphicTopology.SPECTRAL_RANGES && s.capabilities.graphicBandCount == 10 &&
        s.capabilities.supportsPreamp && s.channels.size in 1..32 &&
        s.capabilities.channelCount == s.channels.size &&
        s.channels.all { it.bands.size == 10 && it.bands.all { b -> b.enabled } }
    private fun create(kind: EngineKind, t: SessionTarget): EngineSnapshot {
        return try {
            backend = factory(kind)
            backend!!.attach(t).copy(engineKind = kind)
        } catch (e: Exception) {
            runCatching { backend?.release() }; backend = null
            EngineSnapshot(target = t, engineKind = kind, error = e.message ?: e.javaClass.simpleName)
        } catch (e: LinkageError) {
            runCatching { backend?.release() }; backend = null
            EngineSnapshot(target = t, engineKind = kind, error = e.message ?: "OEM effect linkage failure.")
        }
    }
    override fun attach(target: SessionTarget): EngineSnapshot {
        runCatching { backend?.release() }; backend = null
        this.target = target.takeIf { it.id > 0 && TargetPlayers.canProcess(it.packageName) }
        failure = null; generation++
        val t = this.target ?: return EngineSnapshot(error = "Positive supported player session required.").also { state = it }
        if (preference == BackendPreference.PREFER_DYNAMICS) {
            val dp = create(EngineKind.DYNAMICS_PROCESSING, t)
            if (validDp(dp)) return label(dp).also { state = it }
            return fallback(dp)
        }
        return label(create(EngineKind.NATIVE_EQUALIZER, t)).also { state = it }
    }
    fun fallback(rejected: EngineSnapshot): EngineSnapshot {
        val t = target ?: return state
        failure = EngineFailure(EngineKind.DYNAMICS_PROCESSING,
            rejected.error ?: rejected.requestError ?: "Required ten-range/channel/control architecture not accepted.",
            rejected.effectName, rejected.implementationUuid, rejected.lastNativeDpReadback)
        runCatching { backend?.release() }; backend = null
        return label(create(EngineKind.NATIVE_EQUALIZER, t)).also { state = it }
    }
    private fun operation(block: (AudioEngine) -> EngineSnapshot): EngineSnapshot {
        val engine = backend ?: return state
        return try { label(block(engine)).also { state = it } }
        catch (e: Exception) {
            runCatching { engine.release() }; backend = null
            label(state.copy(enabled = false, hasControl = false, capabilities = AudioCapabilities(),
                channels = emptyList(), preampDb = null, error = e.message ?: "Effect operation failed.")).also { state = it }
        }
    }
    override fun enable(enabled: Boolean) = operation { it.enable(enabled) }
    override fun refresh() = operation { it.refresh() }
    override fun setGraphicBands(gainsDb: List<Float>) = operation { it.setGraphicBands(gainsDb) }
    override fun setGraphicBand(index: Int, gainDb: Float) = operation { it.setGraphicBand(index, gainDb) }
    override fun setPreamp(gainDb: Float) = operation { it.setPreamp(gainDb) }
    override fun configureGraphic(gainsDb: List<Float>, inputGainDb: Float?) =
        operation { it.configureGraphic(gainsDb, inputGainDb) }
    override fun setTestGain(milliBel: Int) = operation {
        (it as? DiagnosticAudioEngine)?.setTestGain(milliBel) ?: it.unsupported("Proof gain")
    }
    override fun isolatedGraphicTest(index: Int) = operation {
        (it as? DiagnosticAudioEngine)?.isolatedGraphicTest(index) ?: it.unsupported("Isolated proof")
    }
    override fun matchedFlat() = operation {
        (it as? DiagnosticAudioEngine)?.matchedFlat() ?: it.unsupported("Matched flat")
    }
    fun invalidate(snapshot: EngineSnapshot, message: String): EngineSnapshot {
        runCatching { backend?.release() }; backend = null
        state = label(snapshot.copy(enabled = false, hasControl = false, capabilities = AudioCapabilities(),
            channels = emptyList(), preampDb = null, error = message))
        return state
    }
    override fun release(): EngineSnapshot {
        runCatching { backend?.release() }; backend = null; target = null
        state = EngineSnapshot(engineKind = if (preference == BackendPreference.PREFER_DYNAMICS)
            EngineKind.DYNAMICS_PROCESSING else EngineKind.NATIVE_EQUALIZER)
        return state
    }
}
