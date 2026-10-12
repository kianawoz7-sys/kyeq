package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import org.junit.Assert.*
import org.junit.Test

class SelectableAudioEngineTest {
    private class SpyEngine(val kind: EngineKind, val events: MutableList<String>) : DiagnosticAudioEngine {
        var state = EngineSnapshot()
        override fun attach(target: SessionTarget): EngineSnapshot {
            events += "attach:$kind:${target.id}:${target.source}"
            state = EngineSnapshot(target = target)
            return state
        }
        override fun release(): EngineSnapshot {
            events += "release:$kind"
            state = EngineSnapshot()
            return state
        }
        override fun enable(enabled: Boolean) = state
        override fun setTestGain(milliBel: Int) = state
        override fun refresh() = state
    }
    @Test fun switchingReleasesBeforeConstructionAndKeepsExactPlayerSession() {
        val events = mutableListOf<String>()
        val engine = SelectableAudioEngine { kind -> events += "create:$kind"; SpyEngine(kind, events) }
        val target = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST)
        assertEquals(EngineKind.NATIVE_EQUALIZER, engine.attach(target).engineKind)
        events.clear()
        assertEquals(target, engine.select(EngineKind.DYNAMICS_PROCESSING).target)
        assertEquals(listOf("release:NATIVE_EQUALIZER", "create:DYNAMICS_PROCESSING",
            "attach:DYNAMICS_PROCESSING:42:PLAYER_BROADCAST"), events)
    }
    @Test fun closedSessionIsNotReattachedWhenSelectingAnotherBackend() {
        val events = mutableListOf<String>()
        val engine = SelectableAudioEngine { SpyEngine(it, events) }
        engine.attach(SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST))
        engine.release()
        events.clear()
        assertNull(engine.select(EngineKind.DYNAMICS_PROCESSING).target)
        assertTrue(events.none { it.startsWith("attach:") })
    }
    @Test fun subsequentPlayerSessionUsesSelectedBackendAndFreshId() {
        val events = mutableListOf<String>()
        val engine = SelectableAudioEngine { SpyEngine(it, events) }
        engine.select(EngineKind.DYNAMICS_PROCESSING)
        val target = SessionTarget(77, "com.google.android.apps.youtube.music", SessionSource.PLAYER_BROADCAST)
        val result = engine.attach(target)
        assertEquals(target, result.target)
        assertEquals(EngineKind.DYNAMICS_PROCESSING, result.engineKind)
    }
}

