package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import kotlin.math.abs
import kotlin.math.roundToInt

interface DynamicsPort {
    fun read(): DynamicsReadback
    // Targeted native reads for realtime edits; full architecture verification stays on attach/refresh.
    fun hasControl(): Boolean = read().hasControl
    fun channelCount(): Int = read().channels.size
    fun isEnabled(): Boolean = read().enabled
    fun readBand(channel: Int, band: Int): SpectralBandReadback = read().channels[channel].bands[band]
    fun readInputGain(channel: Int): Float = read().channels[channel].inputGainDb
    fun setEnabled(enabled: Boolean): Int
    fun setInputGain(channel: Int, gainDb: Float)
    fun setBand(channel: Int, band: Int, upperCutoffHz: Float, gainDb: Float)
    fun release()
}

/** Fail closed on unsupported architecture, lost control, channel drift or parameter mismatch. */
class DynamicsProcessingAudioEngine(private val factory: (Int) -> DynamicsPort) : DiagnosticAudioEngine {
    private var effect: DynamicsPort? = null
    private var expectedGains = List(10) { 0f }
    private var expectedPreamp = 0f
    private var attachedChannels = 0
    private var generation = 0L
    private var state = emptyState()
    private fun emptyState() = EngineSnapshot(engineKind = EngineKind.DYNAMICS_PROCESSING,
        message = "Ten-range spectral Graphic EQ; waiting for a player session.")

    override fun attach(target: SessionTarget): EngineSnapshot {
        release()
        if (target.id <= 0) return emptyState().copy(error = "A positive player session ID is required.").also { state = it }
        generation++
        state = emptyState().copy(target = target, attachmentGeneration = generation)
        return operation {
            effect = factory(target.id)
            val port = requireNotNull(effect)
            val initial = readNative(port)
            check(initial.hasControl) { "DP control belongs to another effect controller." }
            verifyArchitecture(initial)
            attachedChannels = initial.channels.size
            check(port.setEnabled(false) == 0 && !readNative(port).enabled) { "DP bypass failed." }
            expectedGains = List(10) { 0f }
            expectedPreamp = 0f
            writeParameters(port)
            state = state.copy(message = "Ten DP ranges attached and read back. Listening result must be supplied manually.")
        }
    }
    override fun enable(enabled: Boolean): EngineSnapshot = operation {
        val port = controlled()
        verifyParameters(readNative(port))
        check(port.setEnabled(enabled) == 0 && readNative(port).enabled == enabled) { "DP enable/bypass readback mismatch." }
        state = state.copy(message = if (enabled) "DP enabled; verify the routed audio." else "DP bypassed, including preamp.")
    }
    override fun setTestGain(milliBel: Int): EngineSnapshot {
        val gains = MutableList(10) { 0f }
        gains[5] = milliBel / 100f
        val result = setGraphicBands(gains)
        return if (result.canTest) enable(true) else result
    }
    override fun setGraphicBands(gainsDb: List<Float>): EngineSnapshot =
        apply(gainsDb, runCatching { AutomaticHeadroom.inputGainDb(gainsDb) }.getOrDefault(Float.NaN))

    override fun configureGraphic(gainsDb: List<Float>, inputGainDb: Float?): EngineSnapshot =
        apply(gainsDb, inputGainDb ?: AutomaticHeadroom.inputGainDb(gainsDb))

    override fun setGraphicBand(index: Int, gainDb: Float): EngineSnapshot {
        if (index !in expectedGains.indices) return state.copy(requestError = "Invalid DP band index.")
        return setGraphicBands(expectedGains.toMutableList().also { it[index] = gainDb })
    }
    override fun setPreamp(gainDb: Float): EngineSnapshot = apply(expectedGains, gainDb)
    override fun isolatedGraphicTest(index: Int): EngineSnapshot {
        if (index !in 0..9) return state.copy(requestError = "Invalid spectral range; no change applied.")
        val result = setGraphicBands(GraphicExperiment.isolatedGains(index))
        return if (result.canTest) enable(true) else result
    }
    override fun matchedFlat(): EngineSnapshot {
        val result = apply(List(10) { 0f }, expectedPreamp)
        return if (result.canTest) enable(true) else result
    }
    private fun apply(gainsDb: List<Float>, preampDb: Float): EngineSnapshot = operation(fullReadback = false) {
        GraphicEqDefinition.validate(gainsDb)
        require(preampDb.isFinite() && preampDb in -36f..0f) { "Preamp must be finite, -36..0 dB." }
        require(preampDb <= GraphicExperiment.headroomDb(gainsDb)) { "Preamp exceeds the product headroom policy." }
        val port = checkNotNull(effect) { "DP has no attached session." }
        check(port.hasControl()) { "DP control lost. Reattach to retry." }
        check(port.channelCount() == attachedChannels) { "DP channel count changed; reattach the session." }
        val changed = expectedGains.indices.filter { expectedGains[it] != gainsDb[it] }
        val inputChanged = expectedPreamp != preampDb
        // More attenuation BEFORE a boost; relax attenuation only AFTER lowering the gains.
        if (inputChanged && preampDb < expectedPreamp)
            repeat(attachedChannels) { port.setInputGain(it, preampDb) }
        repeat(attachedChannels) { channel ->
            changed.forEach { band ->
                port.setBand(channel, band, GraphicEqDefinition.upperCutoffsHz[band], gainsDb[band])
            }
        }
        if (inputChanged && preampDb > expectedPreamp)
            repeat(attachedChannels) { port.setInputGain(it, preampDb) }
        expectedGains = gainsDb.toList()
        expectedPreamp = preampDb
        // Verify only the parameters touched by this edit on every actual channel. No getConfig here.
        val channels = state.channels.map { channel ->
            val input = if (inputChanged) port.readInputGain(channel.index) else channel.inputGainDb
            check(near(input, expectedPreamp)) { "DP input gain readback mismatch." }
            channel.copy(inputGainDb = input, bands = channel.bands.map { band ->
                if (band.index !in changed) band else port.readBand(channel.index, band.index).also {
                    check(it.index == band.index && it.enabled &&
                        near(it.upperCutoffHz, GraphicEqDefinition.upperCutoffsHz[band.index]) &&
                        near(it.gainDb, expectedGains[band.index])) { "DP per-channel band readback mismatch." }
                }
            })
        }
        check(port.hasControl()) { "DP control lost. Reattach to retry." }
        val enabled = port.isEnabled()
        state = state.copy(channels = channels, preampDb = channels.first().inputGainDb, enabled = enabled,
            lastNativeDpReadback = state.lastNativeDpReadback?.copy(channels = channels, enabled = enabled),
            capabilities = state.capabilities.copy(bands = state.capabilities.bands.mapIndexed { index, band ->
                band.copy(levelMilliBel = (channels.first().bands[index].gainDb * 100).roundToInt())
            }),
            message = "Changed gains and input gain read back on every channel; effect state preserved.",
            testBand = null, requestedMilliBel = null, requestError = null)
    }
    private fun writeParameters(port: DynamicsPort) {
        // Attenuate all channels before any boost. No compressor or limiter is configured.
        repeat(attachedChannels) { port.setInputGain(it, expectedPreamp) }
        repeat(attachedChannels) { channel ->
            expectedGains.forEachIndexed { band, gain ->
                port.setBand(channel, band, GraphicEqDefinition.upperCutoffsHz[band], gain)
            }
        }
    }
    private fun readNative(port: DynamicsPort): DynamicsReadback = port.read().also {
        state = state.copy(effectName = it.name, implementationUuid = it.uuid, lastNativeDpReadback = it)
    }
    private fun controlled(): DynamicsPort {
        val port = checkNotNull(effect) { "DP has no attached session." }
        check(readNative(port).hasControl) { "DP control lost. Reattach to retry." }
        return port
    }
    private fun near(a: Float, b: Float) = a.isFinite() && b.isFinite() && abs(a - b) <= 0.02f
    private fun verifyArchitecture(r: DynamicsReadback) {
        check(r.variant == 0 && near(r.preferredFrameMs, GraphicEqDefinition.preferredFrameMs)) {
            "DP variant/frame duration differs from the requested architecture."
        }
        check(r.preEqInUse && r.preEqBandCount == 10 && r.preEqEnabledOnAllChannels) {
            "DP did not expose ten enabled PreEQ ranges."
        }
        check(!r.mbcInUse && !r.postEqInUse && !r.limiterInUse) { "Unexpected extra DP processing stage." }
        check(r.channels.size in 1..32 && r.channels.map { it.index } == r.channels.indices.toList()) {
            "Invalid DP channel layout."
        }
        check(r.channels.all { it.bands.size == 10 && it.bands.map { b -> b.index } == (0..9).toList() }) {
            "DP channel does not contain ten real bands."
        }
    }
    private fun verifyParameters(r: DynamicsReadback) {
        verifyArchitecture(r)
        check(r.channels.size == attachedChannels) { "DP channel count changed; reattach the session." }
        check(r.channels.all { channel ->
            near(channel.inputGainDb, expectedPreamp) && channel.bands.all { band ->
                band.enabled && near(band.upperCutoffHz, GraphicExperiment.upperCutoffsHz[band.index]) &&
                    near(band.gainDb, expectedGains[band.index])
            }
        }) { "DP per-channel cutoff/gain/preamp readback mismatch; requested topology unavailable." }
    }
    override fun refresh(): EngineSnapshot = operation { }
    private fun operation(fullReadback: Boolean = true, block: () -> Unit): EngineSnapshot {
        try {
            block()
            effect?.takeIf { fullReadback }?.let { port ->
                val r = readNative(port)
                check(r.hasControl) { "DP control lost. Reattach to retry." }
                verifyParameters(r)
                state = state.copy(effectName = r.name, implementationUuid = r.uuid, hasControl = r.hasControl,
                    enabled = r.enabled, channels = r.channels, preampDb = r.channels.first().inputGainDb,
                    preferredFrameMs = r.preferredFrameMs, architectureVerified = true, error = null,
                    capabilities = AudioCapabilities(
                        bands = r.channels.first().bands.map { band -> EqBand(band.index,
                            (GraphicEqDefinition.nominalHz[band.index] * 1000).roundToInt(), (band.gainDb * 100).roundToInt()) },
                        minMilliBel = -1200, maxMilliBel = 1200, supportsPreamp = true,
                        topology = GraphicTopology.SPECTRAL_RANGES, gainRangeIsProductLimit = true,
                        channelCount = r.channels.size,
                    ))
            }
        } catch (e: RuntimeException) {
            dispose()
            state = state.copy(hasControl = false, enabled = false, capabilities = AudioCapabilities(),
                channels = emptyList(), preampDb = null, architectureVerified = false,
                error = e.message ?: e.javaClass.simpleName,
                message = "DP unavailable/failed; selection layer must report compatibility mode.")
        }
        return state
    }
    private fun dispose() {
        effect?.let { port ->
            runCatching {
                if (readNative(port).hasControl) {
                    port.setEnabled(false)
                    // Restore a neutral shared effect while we still own it.
                    repeat(attachedChannels) { channel ->
                        repeat(10) { band -> port.setBand(channel, band, GraphicExperiment.upperCutoffsHz[band], 0f) }
                        port.setInputGain(channel, 0f)
                    }
                }
            }
            runCatching { port.release() }
        }
        effect = null
    }
    override fun release(): EngineSnapshot {
        dispose()
        attachedChannels = 0
        expectedGains = List(10) { 0f }
        expectedPreamp = 0f
        state = emptyState()
        return state
    }
}
