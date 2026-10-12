package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ProductionEngineIntegrationTest {
    private val target = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST)
    private class DpPort : DynamicsPort {
        var enabled = false
        var failBoost = false
        var released = false
        val inputs = MutableList(2) { 0f }
        val gains = List(2) { MutableList(10) { 0f } }
        val events = mutableListOf<String>()
        override fun read() = DynamicsReadback("DP", "uuid-dp", true, enabled, 0, 80f, true, 10, false, false, false,
            List(2) { channel -> ChannelReadback(channel, inputs[channel], gains[channel].mapIndexed { band, gain ->
                SpectralBandReadback(band, GraphicEqDefinition.upperCutoffsHz[band], gain, true)
            }) }, true)
        override fun setEnabled(enabled: Boolean): Int { this.enabled = enabled; return 0 }
        override fun setInputGain(channel: Int, gainDb: Float) { events += "input:$channel:$gainDb"; inputs[channel] = gainDb }
        override fun setBand(channel: Int, band: Int, upperCutoffHz: Float, gainDb: Float) {
            if (failBoost && gainDb != 0f) error("OEM boost write failed")
            events += "band:$channel:$band"; gains[channel][band] = gainDb
        }
        override fun release() { released = true }
    }
    private class NativePort : EqualizerPort {
        override val name = "Native"
        override val hasControl = true
        override var enabled = false
        override val range = -1500..1500
        val levels = MutableList(5) { 0 }
        override fun bands() = levels.mapIndexed { i, level -> EqBand(i, listOf(60_000,230_000,910_000,3_600_000,14_000_000)[i], level) }
        override fun bandFor(milliHz: Int) = 2
        override fun setEnabled(enabled: Boolean): Int { this.enabled = enabled; return 0 }
        override fun setBand(index: Int, milliBel: Int) { levels[index] = milliBel }
        override fun release() {}
    }
    @Test fun actualDpEngineAppliesSavedIndependentGainsAndInputsOnBothChannels() {
        val dp = DpPort()
        val manager = AudioSessionManager(PreferredAudioEngine { DynamicsProcessingAudioEngine { dp } })
        val gains = listOf(6f,0f,-3f,1f,0f,2f,0f,-4f,0f,3f)
        manager.settingsChanged(FoundationSettings(graphic = GraphicEqSettings(gains, PreampSettings(3f,2f)), currentPresetId = null))
        val state = manager.open(target).engine
        assertTrue(state.canProcess && state.enabled && state.architectureVerified)
        assertEquals(listOf(-11f,-11f), dp.inputs)
        assertTrue(dp.gains.all { it == gains })
        val lastInput = dp.events.indexOfLast { it == "input:1:-11.0" }
        assertTrue(lastInput < dp.events.withIndex().first { it.index > lastInput && it.value.startsWith("band:") }.index)
        manager.close(42, target.packageName)
        assertTrue(dp.released); assertTrue(dp.inputs.all { it == 0f }); assertTrue(dp.gains.all { channel -> channel.all { it == 0f } })
    }
    @Test fun validFlatArchitectureButRejectedSavedGainFailsClosedThenFallsBackWithoutMapping() {
        val dp = DpPort().apply { failBoost = true }
        val native = NativePort()
        val manager = AudioSessionManager(PreferredAudioEngine { kind ->
            if (kind == EngineKind.DYNAMICS_PROCESSING) DynamicsProcessingAudioEngine { dp }
            else NativeEqualizerAudioEngine { native }
        })
        manager.settingsChanged(FoundationSettings(graphic = GraphicEqSettings(List(10) { 6f }), currentPresetId = null))
        val state = manager.open(target).engine
        assertTrue(dp.released); assertFalse(dp.enabled)
        assertEquals(EngineKind.NATIVE_EQUALIZER, state.engineKind)
        assertEquals(5, state.capabilities.graphicBandCount)
        assertTrue(native.levels.all { it == 0 }); assertTrue(state.enabled)
        assertTrue(state.preferredFailure!!.reason.contains("OEM boost"))
    }
}
