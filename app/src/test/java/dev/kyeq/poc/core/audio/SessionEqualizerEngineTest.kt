package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import org.junit.Assert.*
import org.junit.Test

class SessionEqualizerEngineTest {
    private val target = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST)
    private class FakePort : EqualizerPort {
        override val name = "test backend"
        override var hasControl = true
        override var enabled = false
        override val range = -600..600
        var released = false
        var failWrite = false
        var failEnable = false
        private val levels = mutableListOf(0, 0, 0)
        override fun bands() = levels.mapIndexed { index, value ->
            EqBand(index, listOf(100_000, 1_200_000, 8_000_000)[index], value)
        }
        override fun bandFor(milliHz: Int) = 1
        override fun setEnabled(enabled: Boolean): Int {
            if (failEnable) return -5
            this.enabled = enabled
            return 0
        }
        override fun setBand(index: Int, milliBel: Int) {
            if (failWrite) throw IllegalStateException("write failed")
            levels[index] = milliBel
        }
        override fun release() { released = true }
    }
    @Test fun globalSessionIsNeverCreated() {
        var calls = 0
        val engine = NativeEqualizerAudioEngine { calls++; FakePort() }
        assertNotNull(engine.attach(target.copy(id = 0)).error)
        assertNotNull(engine.attach(target.copy(id = -1)).error)
        assertEquals(0, calls)
    }
    @Test fun boostUsesNativeBandAndClampsToDeviceRange() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        val state = engine.setTestGain(1000)
        assertTrue(state.enabled)
        assertEquals(1000, state.requestedMilliBel ?: -1)
        assertEquals(listOf(0, 600, 0), state.capabilities.bands.map { it.levelMilliBel })
        assertEquals(1_200_000, state.capabilities.bands[1].centerMilliHz)
    }
    @Test fun bypassPreservesGainAndReleaseResetsIt() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        engine.setTestGain(600)
        assertFalse(engine.enable(false).enabled)
        assertEquals(600, port.bands()[1].levelMilliBel)
        assertTrue(engine.enable(true).enabled)
        engine.release()
        assertFalse(port.enabled)
        assertEquals(listOf(0, 0, 0), port.bands().map { it.levelMilliBel })
        assertTrue(port.released)
    }
    @Test fun lostControlCannotPretendGainWasApplied() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        port.hasControl = false
        val state = engine.setTestGain(1000)
        assertNotNull(state.error)
        assertFalse(state.canTest)
        assertTrue(port.released)
    }
    @Test fun nativeFailureReleasesEffectAndRequiresReattach() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        port.failWrite = true
        val state = engine.setTestGain(1000)
        assertNotNull(state.error)
        assertFalse(state.enabled)
        assertFalse(engine.refresh().canTest)
        assertTrue(port.released)
    }
    @Test fun enableFailureIsNotReportedAsEnabled() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        port.failEnable = true
        val state = engine.setTestGain(600)
        assertNotNull(state.error)
        assertFalse(state.enabled)
        assertTrue(port.released)
    }
    @Test fun flatResetsAllNativeBands() {
        val port = FakePort()
        val engine = NativeEqualizerAudioEngine { port }
        engine.attach(target)
        engine.setTestGain(600)
        assertEquals(listOf(0, 0, 0), engine.setTestGain(0).capabilities.bands.map { it.levelMilliBel })
    }
    @Test fun wrongOwnerCannotCloseSessionAndReusedIdReplacesOwner() {
        val registry = SessionRegistry()
        assertFalse(registry.open(target.copy(id = 0)))
        assertTrue(registry.open(target))
        assertFalse(registry.close(42, "com.aspiro.tidal"))
        assertTrue(registry.open(target.copy(packageName = "com.aspiro.tidal")))
        assertFalse(registry.close(42, "com.spotify.music"))
        assertTrue(registry.close(42, "com.aspiro.tidal"))
        assertTrue(registry.all().isEmpty())
    }
}

