package dev.kyeq.poc.feature.player

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Also run separately after host force-stop to validate a real fresh-process restoration. */
class PlayerRestoreTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun persistedQueueRestoresPausedWithPositionAndModes() {
        check(android.os.Build.MODEL.contains("sdk"))
        val saved=runBlocking {KyEqGraph.playbackPersistence.load()}
        assertTrue("Run the local player fixture tests first",saved.queue.isNotEmpty())
        compose.waitUntil(10000) {KyEqGraph.player.state.value.let {
            it.ready && it.queue.map {s->s.id}==saved.queue.map {s->s.id} && it.index==saved.index
        }}
        val state=KyEqGraph.player.state.value
        assertFalse(state.playing)
        assertEquals(saved.shuffle,state.shuffle); assertEquals(saved.repeat,state.repeat)
        assertTrue(kotlin.math.abs(saved.positionMs-state.positionMs)<1000)
    }
}
