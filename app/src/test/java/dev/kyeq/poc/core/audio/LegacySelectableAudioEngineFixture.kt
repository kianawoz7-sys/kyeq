package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

/** Archived Phase 1 test fixture. Production uses PreferredAudioEngine. */
class SelectableAudioEngine(private val factory: (EngineKind) -> AudioEngine) : DiagnosticAudioEngine {
    private var kind = EngineKind.NATIVE_EQUALIZER
    private var backend = factory(kind)
    private var target: SessionTarget? = null
    private fun labeled(state: EngineSnapshot) = state.copy(engineKind = kind)
    fun select(next: EngineKind): EngineSnapshot {
        if (next == kind) return refresh()
        backend.release() // Must happen before constructing/attaching the replacement.
        kind = next
        backend = factory(kind)
        return labeled(target?.let { backend.attach(it) } ?: backend.refresh())
    }
    override fun attach(target: SessionTarget): EngineSnapshot {
        this.target = target.takeIf { it.id > 0 }
        return labeled(backend.attach(target))
    }
    override fun release(): EngineSnapshot {
        target = null
        return labeled(backend.release())
    }
    override fun enable(enabled: Boolean) = labeled(backend.enable(enabled))
    override fun setTestGain(milliBel: Int) = labeled((backend as? DiagnosticAudioEngine)?.setTestGain(milliBel) ?: backend.unsupported("Proof gain"))
    override fun setGraphicBands(gainsDb: List<Float>) = labeled(backend.setGraphicBands(gainsDb))
    override fun setGraphicBand(index: Int, gainDb: Float) = labeled(backend.setGraphicBand(index, gainDb))
    override fun isolatedGraphicTest(index: Int) = labeled((backend as? DiagnosticAudioEngine)?.isolatedGraphicTest(index) ?: backend.unsupported("Isolated proof"))
    override fun setPreamp(gainDb: Float) = labeled(backend.setPreamp(gainDb))
    override fun matchedFlat() = labeled((backend as? DiagnosticAudioEngine)?.matchedFlat() ?: backend.unsupported("Matched flat"))
    override fun refresh() = labeled(backend.refresh())
}
