package dev.kyeq.poc.feature.player

import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Host runs prepare, force-stops the app, then runs restore in a fresh process. */
class LibraryCacheRestartTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val library get()=KyEqGraph.library
    private val path="Music/kyEQ-CacheProof"
    private val proof get()=compose.activity.getSharedPreferences("library_cache_fixture",0)
    @Test fun prepareCached120SongIndex() {
        check(android.os.Build.MODEL.contains("sdk"))
        compose.waitUntil(30000) {library.state.value.loaded&&!library.state.value.scanning}
        compose.runOnIdle {KyEqGraph.player.command("stop");KyEqGraph.player.selectSource(PlaybackSource.INTERNAL_PLAYER)}
        runBlocking {KyEqGraph.playbackPersistence.imports(emptyList())}
        library.state.value.folders.forEach {runBlocking {library.removeFolder(it.folder.id)}}
        val folder=SafTestFolders.select(compose,path)
        assertEquals(120,library.state.value.songs.size)
        val root=library.state.value.folders.single()
        assertTrue(proof.edit().putString("root",folder.id).putLong("last_scan",root.lastScanMs!!)
            .putStringSet("songs",library.state.value.songs.map {it.id}.toSet()).commit())
    }
    @Test fun coldReopenLoadsPersistentIndexWithoutAnyScanAndResumeStaysIdle() {
        check(android.os.Build.MODEL.contains("sdk"))
        compose.waitUntil(10000) {library.state.value.loaded}
        val state=library.state.value
        assertEquals(120,state.songs.size);assertFalse(state.scanning);assertEquals(0,state.startedScans)
        assertEquals(proof.getStringSet("songs",emptySet()),state.songs.map {it.id}.toSet())
        assertEquals(proof.getString("root",null),state.folders.single().folder.id)
        assertEquals(proof.getLong("last_scan",-1),state.folders.single().lastScanMs)
        assertEquals(FolderScanState.READY,state.folders.single().scanState)
        assertTrue(state.songs.all {it.title!=null&&it.artworkUri!=null})
        benchmark("cold_cache_load",state)
        compose.onNodeWithText("Library").performScrollTo().performClick()
        compose.onNodeWithTag("manage-music-folders").performClick()
        compose.onNodeWithText("120 tracks · Up to date").assertExists()
        compose.activityRule.scenario.recreate()
        compose.onNodeWithText("120 tracks · Up to date").assertExists()
        SystemClock.sleep(300)
        assertEquals(0,library.state.value.startedScans)
        assertEquals(state.folders.single().lastScanMs,library.state.value.folders.single().lastScanMs)
    }
}
