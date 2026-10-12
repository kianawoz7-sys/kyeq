package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

/** Session-targeted DSP only. Metadata tokens and global session 0 are not audio inputs. */
interface AudioEngine {
    fun attach(target: SessionTarget): EngineSnapshot
    fun enable(enabled: Boolean): EngineSnapshot
    fun refresh(): EngineSnapshot
    fun release(): EngineSnapshot
    fun getCapabilities(): AudioCapabilities = refresh().capabilities
    fun setGraphicBands(gainsDb: List<Float>): EngineSnapshot = unsupported("Graphic vector")
    fun setGraphicBand(index: Int, gainDb: Float): EngineSnapshot = unsupported("Graphic band")
    fun setPreamp(gainDb: Float): EngineSnapshot = unsupported("Preamp")
    fun configureGraphic(gainsDb: List<Float>, inputGainDb: Float?): EngineSnapshot {
        if (inputGainDb != null) return unsupported("Atomic upstream preamp")
        return setGraphicBands(gainsDb)
    }
    fun unsupported(feature: String) = refresh().copy(requestError = "$feature unavailable on this backend; no parameters changed.")
}
/** Legacy proof commands stay out of the application/domain AudioEngine contract. */
interface DiagnosticAudioEngine : AudioEngine {
    fun setTestGain(milliBel: Int): EngineSnapshot = unsupported("Native proof gain")
    fun isolatedGraphicTest(index: Int): EngineSnapshot = unsupported("Isolated ten-range proof")
    fun matchedFlat(): EngineSnapshot = unsupported("Matched flat")
}
interface EqualizerPort {
    val name: String
    val uuid: String get() = ""
    val hasControl: Boolean
    val enabled: Boolean
    val range: IntRange
    fun bands(): List<EqBand>
    fun bandFor(milliHz: Int): Int
    fun setEnabled(enabled: Boolean): Int
    fun setBand(index: Int, milliBel: Int)
    fun release()
}
