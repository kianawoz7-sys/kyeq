package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

class NativeEqualizerAudioEngine(private val factory: (Int) -> EqualizerPort) : DiagnosticAudioEngine {
    private var effect: EqualizerPort? = null
    private var state = EngineSnapshot()
    private var generation = 0L

    override fun attach(target: SessionTarget): EngineSnapshot {
        release()
        if (target.id <= 0) {
            state = EngineSnapshot(message = "Invalid audio session.", error = "Session 0 and negative IDs are rejected.")
            return state
        }
        state = EngineSnapshot(target = target, attachmentGeneration = ++generation, message = "Attaching to player audio session.")
        return operation {
            effect = factory(target.id)
            val port = requireNotNull(effect)
            if (port.hasControl) {
                check(port.setEnabled(false) == 0) { "Native bypass request failed." }
                port.bands().forEach { port.setBand(it.index, 0.coerceIn(port.range)) }
            }
            state = state.copy(message = "Attached. Audible processing remains unverified.")
        }
    }

    override fun enable(enabled: Boolean): EngineSnapshot = operation {
        val port = controlled()
        check(port.setEnabled(enabled) == 0) { "Native enable/bypass request failed." }
        check(port.enabled == enabled) { "Enable/bypass readback differs from request." }
        state = state.copy(message = if (enabled) "Effect enabled; listen to confirm." else "Native effect bypassed.")
    }

    override fun setTestGain(milliBel: Int): EngineSnapshot = operation {
        val port = controlled()
        val band = port.bandFor(1_000_000)
        val bands = port.bands()
        check(bands.any { it.index == band }) { "Device did not provide a band for 1 kHz." }
        val actualRequest = milliBel.coerceIn(port.range)
        bands.forEach { port.setBand(it.index, if (it.index == band) actualRequest else 0.coerceIn(port.range)) }
        check(port.bands().all { it.levelMilliBel == if (it.index == band) actualRequest else 0.coerceIn(port.range) }) {
            "Band readback differs from requested gain."
        }
        check(port.setEnabled(true) == 0 && port.enabled) { "Native effect could not be enabled." }
        state = state.copy(
            testBand = band, requestedMilliBel = milliBel,
            message = if (actualRequest == milliBel) "Native band values accepted; audible result unverified."
                else "Requested gain limited to this device's supported range.",
        )
    }


    override fun setGraphicBands(gainsDb: List<Float>): EngineSnapshot = operation {
        val port = controlled()
        val bands = port.bands()
        require(gainsDb.size == bands.size) { "Expected exactly ${bands.size} actual native bands." }
        val levels = gainsDb.map {
            require(it.isFinite()) { "Non-finite gain." }
            val level = kotlin.math.round(it * 100).toInt()
            require(level in port.range) { "Requested gain outside the device range." }
            level
        }
        bands.forEachIndexed { position, band -> port.setBand(band.index, levels[position]) }
        check(port.bands().map { it.levelMilliBel } == levels) { "Native band readback mismatch." }
        state = state.copy(message = "Actual native bands updated.", testBand = null, requestedMilliBel = null)
    }
    override fun setGraphicBand(index: Int, gainDb: Float): EngineSnapshot {
        val gains = refresh().capabilities.bands.map { it.levelMilliBel / 100f }.toMutableList()
        if (index !in gains.indices) return state.copy(requestError = "Invalid native band index.")
        gains[index] = gainDb
        return setGraphicBands(gains)
    }

    override fun refresh(): EngineSnapshot = operation { }
    private fun controlled(): EqualizerPort {
        val port = checkNotNull(effect) { "No player audio session attached." }
        check(port.hasControl) { "Another effect controller owns this session." }
        return port
    }
    private fun operation(block: () -> Unit): EngineSnapshot {
        try {
            block()
            effect?.let {
                state = state.copy(
                    effectName = it.name, implementationUuid = it.uuid, hasControl = it.hasControl, enabled = it.enabled,
                    capabilities = AudioCapabilities(it.bands(), it.range.first, it.range.last,
                        topology = GraphicTopology.NATIVE_FIXED_CENTERS),
                    error = null,
                )
            }
        } catch (e: RuntimeException) {
            // Fail closed; never leave a failed +10 dB operation silently active.
            effect?.let { port ->
                runCatching { if (port.hasControl) port.setEnabled(false) }
                runCatching { port.release() }
            }
            effect = null
            state = state.copy(hasControl = false, enabled = false, capabilities = AudioCapabilities(),
                error = e.message ?: e.javaClass.simpleName, message = "Audio operation failed. Reattach to retry.")
        }
        return state
    }
    override fun release(): EngineSnapshot {
        effect?.let { port ->
            // Restore neutral before release while we still own the shared native effect.
            runCatching {
                if (port.hasControl) {
                    port.setEnabled(false)
                    port.bands().forEach { port.setBand(it.index, 0.coerceIn(port.range)) }
                }
            }
            runCatching { port.release() }
        }
        effect = null
        state = EngineSnapshot()
        return state
    }
}
