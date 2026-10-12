package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import org.junit.Assert.*
import org.junit.Test

class DynamicsAudioEngineTest {
    private val mixedTestDb = listOf(6f, 0f, 0f, -6f, 0f, 6f, 0f, -6f, 0f, 6f)
    private val target = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST)
    private class FakePort : DynamicsPort {
        var control = true
        var enabled = false
        var count = 2
        var bands = 10
        var variant = 0
        var frame = 80f
        var limiter = false
        var corruptReadback = false
        var failWrite = false
        var released = false
        var fullReads = 0
        val events = mutableListOf<String>()
        val gains = Array(2) { MutableList(10) { 0f } }
        val cutoffs = Array(2) { GraphicExperiment.upperCutoffsHz.toMutableList() }
        val inputs = MutableList(2) { 0f }
        override fun read(): DynamicsReadback {
            fullReads++
            return DynamicsReadback(
            "fake DP", "fake UUID", control, enabled, variant, frame, true, bands, false, false,
            limiter, (0 until count).map { ch ->
                ChannelReadback(ch, inputs[ch], (0 until bands).map { b ->
                    SpectralBandReadback(b, cutoffs[ch][b], gains[ch][b] + if (corruptReadback && ch == 1 && b == 9) 1f else 0f, true)
                })
            }, true,
            )
        }
        override fun hasControl() = control
        override fun channelCount() = count
        override fun isEnabled() = enabled
        override fun readInputGain(channel: Int) = inputs[channel]
        override fun readBand(channel: Int, band: Int) = SpectralBandReadback(band, cutoffs[channel][band],
            gains[channel][band] + if (corruptReadback && channel == 1 && band == 9) 1f else 0f, true)
        override fun setEnabled(enabled: Boolean): Int {
            events += "enabled:$enabled"
            this.enabled = enabled
            return 0
        }
        override fun setInputGain(channel: Int, gainDb: Float) {
            events += "input:$channel:$gainDb"
            inputs[channel] = gainDb
        }
        override fun setBand(channel: Int, band: Int, upperCutoffHz: Float, gainDb: Float) {
            if (failWrite) throw IllegalStateException("native write failure")
            events += "band:$channel:$band:$gainDb"
            gains[channel][band] = gainDb
            cutoffs[channel][band] = upperCutoffHz
        }
        override fun release() { released = true }
    }
    @Test fun positiveForeignSessionIsPassedUnchangedAndZeroIsRejected() {
        val ids = mutableListOf<Int>()
        val engine = DynamicsProcessingAudioEngine { ids += it; FakePort() }
        assertNotNull(engine.attach(target.copy(id = 0)).error)
        assertNotNull(engine.attach(target.copy(id = -1)).error)
        assertTrue(ids.isEmpty())
        assertTrue(engine.attach(target).canTest)
        assertEquals(listOf(42), ids)
    }
    @Test fun vectorUsesTenIndependentBandsOnBothChannelsAndAttenuatesFirst() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target)
        engine.enable(true)
        port.events.clear()
        val result = engine.setGraphicBands(mixedTestDb)
        assertNull(result.error)
        assertTrue(result.enabled)
        assertEquals(10, result.capabilities.graphicBandCount)
        assertEquals(2, result.capabilities.channelCount)
        assertEquals(-9f, result.preampDb!!, 0.001f)
        result.channels.forEach { ch ->
            assertEquals(mixedTestDb, ch.bands.map { it.gainDb })
            assertEquals(GraphicExperiment.upperCutoffsHz, ch.bands.map { it.upperCutoffHz })
        }
        assertEquals("input:0:-9.0", port.events.first())
        assertTrue(port.events.indexOf("input:1:-9.0") < port.events.indexOfFirst { it.startsWith("band:") })
        assertFalse(port.events.any { it.startsWith("enabled:") })
    }
    @Test fun changingOneRealBandDoesNotRemapTheOtherNine() {
        val engine = DynamicsProcessingAudioEngine { FakePort() }
        engine.attach(target)
        engine.setGraphicBands(mixedTestDb)
        val result = engine.setGraphicBand(1, -3f)
        val expected = mixedTestDb.toMutableList().also { it[1] = -3f }
        result.channels.forEach { assertEquals(expected, it.bands.map { b -> b.gainDb }) }
    }
    @Test fun continuousEditsTouchOnlyRequestedStereoBandWithoutFullReadsBypassOrRecreation() {
        val port = FakePort()
        var constructions = 0
        val engine = DynamicsProcessingAudioEngine { constructions++; port }
        val first = engine.attach(target)
        engine.enable(true)
        port.events.clear()
        val reads = port.fullReads
        for (index in listOf(5, 1, 8)) {
            for (gain in listOf(-6f, 0f, 6f, 10f, 3f, -3f)) {
                port.events.clear()
                val result = engine.setGraphicBand(index, gain)
                assertTrue(result.enabled && result.canProcess)
                assertEquals(first.attachmentGeneration, result.attachmentGeneration)
                assertEquals(target, result.target)
                assertEquals(listOf("band:0:$index:$gain", "band:1:$index:$gain"),
                    port.events.filter { it.startsWith("band:") })
                assertFalse(port.events.any { it.startsWith("enabled:") })
                assertFalse(port.released)
                result.channels.forEach { assertEquals(gain, it.bands[index].gainDb, 0f) }
            }
        }
        assertEquals(1, constructions)
        assertEquals(reads, port.fullReads)
        port.events.clear()
        engine.configureGraphic(engine.refresh().channels.first().bands.map { it.gainDb }, engine.refresh().preampDb)
        assertTrue(port.events.isEmpty())
    }
    @Test fun headroomRelaxationHappensAfterReducingBoostAndCustomExtraAttenuationIsPreserved() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target); engine.enable(true)
        val gains = MutableList(10) { 0f }.also { it[5] = 10f }
        engine.configureGraphic(gains, -15f)
        port.events.clear()
        gains[5] = 3f
        val result = engine.configureGraphic(gains, -8f)
        assertEquals("band:0:5:3.0", port.events.first())
        assertEquals("input:1:-8.0", port.events.last())
        assertEquals(-8f, result.preampDb!!, 0f)
        assertFalse(port.events.any { it.startsWith("enabled:") })
    }
    @Test fun bypassedRealtimeEditsNeverEnableTheEffect() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target)
        port.events.clear()
        assertFalse(engine.setGraphicBand(8, 6f).enabled)
        assertFalse(port.events.any { it.startsWith("enabled:") })
    }
    @Test fun matchedFlatPreservesUpstreamGainAndBypassPreservesSettings() {
        val engine = DynamicsProcessingAudioEngine { FakePort() }
        engine.attach(target)
        assertTrue(engine.isolatedGraphicTest(5).enabled)
        assertFalse(engine.enable(false).enabled)
        assertEquals(6f, engine.refresh().channels[0].bands[5].gainDb, 0.001f)
        val flat = engine.matchedFlat()
        assertEquals(-9f, flat.preampDb!!, 0.001f)
        assertTrue(flat.channels.all { it.bands.all { b -> b.gainDb == 0f } })
        assertTrue(flat.enabled)
    }
    @Test fun everyIsolatedControlEnablesOnlyItsRangeAndMatchedFlatKeepsMinusNine() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        val attached = engine.attach(target)
        assertFalse(attached.enabled)
        assertEquals(0f, attached.preampDb!!, 0.001f)
        for (index in 0..9) {
            val boosted = engine.isolatedGraphicTest(index)
            assertTrue(boosted.enabled)
            assertEquals(-9f, boosted.preampDb!!, 0.001f)
            boosted.channels.forEach { channel ->
                assertEquals(10, channel.bands.size)
                assertEquals(listOf(index), channel.bands.filter { it.gainDb != 0f }.map { it.index })
                assertEquals(6f, channel.bands.single { it.index == index }.gainDb, 0.001f)
                assertTrue(channel.bands.filter { it.index != index }.all { it.gainDb == 0f })
            }
            engine.enable(false)
            val flat = engine.matchedFlat()
            assertTrue(flat.enabled)
            assertEquals(-9f, flat.preampDb!!, 0.001f)
            assertTrue(flat.channels.all { it.bands.all { band -> band.gainDb == 0f } })
            engine.enable(false)
        }
    }
    @Test fun invalidIsolatedRangeDoesNotReplaceTheWorkingBoost() {
        val engine = DynamicsProcessingAudioEngine { FakePort() }
        engine.attach(target)
        val boosted = engine.isolatedGraphicTest(3)
        val rejected = engine.isolatedGraphicTest(10)
        assertNotNull(rejected.requestError)
        assertEquals(boosted.channels, rejected.channels)
        assertTrue(rejected.enabled)
    }
    @Test fun unsupportedOemArchitectureKeepsRawCountAndUuidAsHistoricalEvidence() {
        val result = DynamicsProcessingAudioEngine { FakePort().apply { bands = 5 } }.attach(target)
        assertFalse(result.canTest)
        assertEquals(5, result.lastNativeDpReadback!!.preEqBandCount)
        assertEquals("fake UUID", result.implementationUuid)
        assertNotNull(result.error)
    }
    @Test fun reattachingAReusedIdCreatesANewComparisonGeneration() {
        val ports = mutableListOf<FakePort>()
        val engine = DynamicsProcessingAudioEngine { FakePort().also { ports += it } }
        val first = engine.attach(target)
        val next = engine.attach(target)
        assertTrue(ports.first().released)
        assertTrue(next.attachmentGeneration > first.attachmentGeneration)
        assertEquals(first.target, next.target)
    }
    @Test fun nativeReleaseRestoresNeutralOnEveryChannel() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target)
        engine.setTestGain(1000)
        engine.release()
        assertTrue(port.released)
        assertFalse(port.enabled)
        assertTrue(port.inputs.all { it == 0f })
        assertTrue(port.gains.all { channel -> channel.all { it == 0f } })
        assertNull(engine.refresh().target)
    }
    @Test fun fiveBandOrExtraStageArchitectureIsUnavailableWithoutFallback() {
        listOf(FakePort().apply { bands = 5 }, FakePort().apply { limiter = true },
            FakePort().apply { variant = 1 }, FakePort().apply { frame = 10f }).forEach { port ->
            val result = DynamicsProcessingAudioEngine { port }.attach(target)
            assertNotNull(result.error)
            assertFalse(result.capabilities.supportsGraphicEq)
            assertEquals(EngineKind.DYNAMICS_PROCESSING, result.engineKind)
            assertTrue(port.released)
        }
    }
    @Test fun controlLossAndChannelDriftReleaseTheEffect() {
        val lost = FakePort()
        val engine = DynamicsProcessingAudioEngine { lost }
        engine.attach(target)
        lost.control = false
        assertFalse(engine.refresh().canTest)
        assertTrue(lost.released)
        val drift = FakePort()
        val another = DynamicsProcessingAudioEngine { drift }
        another.attach(target)
        drift.count = 1
        assertNotNull(another.refresh().error)
        assertTrue(drift.released)
    }
    @Test fun readbackMismatchOnSecondChannelCannotPassAsSuccess() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target)
        port.corruptReadback = true
        val result = engine.setGraphicBands(mixedTestDb)
        assertNotNull(result.error)
        assertFalse(result.enabled)
        assertFalse(result.architectureVerified)
        assertTrue(port.released)
    }
    @Test fun partialNativeWriteFailureFailsClosed() {
        val port = FakePort()
        val engine = DynamicsProcessingAudioEngine { port }
        engine.attach(target)
        engine.enable(true)
        port.failWrite = true
        val result = engine.setGraphicBand(5, 6f)
        assertNotNull(result.error)
        assertTrue(port.released)
        assertFalse(port.enabled)
    }
    @Test fun unavailableFactoryAndInvalidGainsAreContained() {
        assertNotNull(DynamicsProcessingAudioEngine { throw UnsupportedOperationException("OEM unavailable") }.attach(target).error)
        listOf(listOf(6f), List(10) { Float.NaN }, List(10) { 13f }).forEach { gains ->
            val engine = DynamicsProcessingAudioEngine { FakePort() }
            engine.attach(target)
            assertNotNull(engine.setGraphicBands(gains).error)
        }
    }
    @Test fun preampCannotReduceRequiredHeadroomAndCapabilitiesExcludePeq() {
        val engine = DynamicsProcessingAudioEngine { FakePort() }
        engine.attach(target)
        val unsupported = engine.refresh()
        assertFalse(unsupported.capabilities.supportsParametricEq)
        assertFalse(unsupported.capabilities.supportsQ)
        assertFalse(unsupported.capabilities.supportsPeak)
        assertFalse(unsupported.capabilities.supportsLowShelf)
        assertFalse(unsupported.capabilities.supportsHighShelf)
        assertFalse(unsupported.capabilities.supportsExactResponseCurve)
        engine.setGraphicBands(mixedTestDb)
        assertNotNull(engine.setPreamp(0f).error)
    }
}

