package dev.kyeq.poc.feature.player

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import java.io.File

/** Dedicated emulator only: fixture files live in Music/kyEQ-Proof, never user recordings. */
class LocalPlayerIntegrationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val controller get()=KyEqGraph.player
    private fun emulatorOnly() { check(Build.MODEL.contains("sdk") || Build.FINGERPRINT.contains("generic")) }
    private fun fixtures():List<LocalSong> {
        emulatorOnly()
        SafTestFolders.select(compose,"Music/kyEQ-Proof")
        compose.waitUntil(30000) { !KyEqGraph.library.state.value.scanning && KyEqGraph.library.state.value.songs.any {it.folder?.contains("kyEQ-Proof")==true} }
        return KyEqGraph.library.state.value.songs.filter {it.folder?.contains("kyEQ-Proof")==true}.sortedBy {it.fileName}
    }
    private fun start(songs:List<LocalSong>,index:Int=0) {
        compose.runOnIdle { controller.play(songs,index) }
        compose.waitUntil(15000) { controller.state.value.current?.id==songs[index].id && (controller.state.value.playing || controller.state.value.error!=null) }
    }
    @After fun stop() { compose.runOnIdle { controller.command("stop") } }
    private fun capture(name:String) {
        compose.waitForIdle()
        val directory=File(compose.activity.getExternalFilesDir(null),"phase5-screenshots").apply {mkdirs()}
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().let { bitmap ->
            File(directory,"$name.png").outputStream().use {bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG,100,it)}
        }
    }
    @Test fun decoderMatrixReportsActualPlaybackAndTechnicalMetadata() {
        val songs=fixtures(); assertTrue("Fixtures missing",songs.size>=9)
        val results=mutableListOf<String>()
        for(song in songs) {
            start(listOf(song))
            val s=controller.state.value
            if(song.fileName.contains("alac")) {
                // Stock Android does not promise ALAC; record the decoder result without claiming support.
                results+="${song.fileName}: ${if(s.playing)"PASS" else "UNSUPPORTED: ${s.error}"}"
            } else {
                assertTrue("${song.fileName}: ${s.error}",s.playing)
                compose.waitUntil(8000) {controller.state.value.positionMs>1000}
                results+="${song.fileName}: PASS"
            }
            val detail=runBlocking { KyEqGraph.library.details(song) }
            assertNotNull(detail.sampleRateHz)
            if(song.fileName.contains("flac24")) assertEquals(24,detail.bitDepth)
            if(song.fileName.contains("flac16")) assertEquals(16,detail.bitDepth)
            if(song.fileName.endsWith("flac")) assertEquals("FLAC",detail.formatLabel)
            if(song.fileName.endsWith("flac") || song.fileName.endsWith("mp3")) assertNotNull(detail.artworkUri)
        }
        File(compose.activity.filesDir,"phase5-decoder-results.txt").writeText(results.joinToString("\n"))
    }
    @Test fun queueTransportSourceAndActivityLifecycleUseRealService() {
        val songs=fixtures().filter {it.fileName.endsWith("flac")}.take(3)
        compose.runOnIdle {controller.shuffle(false);controller.repeat(RepeatMode.OFF)}
        start(songs)
        assertEquals(PlaybackSource.INTERNAL_PLAYER,controller.source.value)
        compose.onNodeWithTag("local-player").assertExists()
        compose.waitUntil(5000) {compose.onAllNodesWithContentDescription("Album artwork").fetchSemanticsNodes().isNotEmpty()}
        capture("local-now-playing")
        compose.onNodeWithText("Queue · 3").performScrollTo().performClick()
        compose.onNodeWithText("Queue").assertExists()
        compose.onNodeWithText("Done").performClick()
        compose.waitForIdle()
        compose.runOnIdle {controller.seek(5000)}
        compose.waitUntil(5000) {controller.state.value.positionMs>=5000}
        compose.runOnIdle {controller.command("next")}
        compose.waitUntil(5000) {controller.state.value.index==1}
        compose.runOnIdle {controller.command("previous")}
        compose.waitUntil(5000) {controller.state.value.index==0}
        compose.runOnIdle {controller.enqueue(songs[0]);controller.shuffle(true);controller.repeat(RepeatMode.ALL)}
        compose.waitUntil(5000) {controller.state.value.queue.size==4&&controller.state.value.shuffle&&controller.state.value.repeat==RepeatMode.ALL}
        compose.activityRule.scenario.recreate()
        compose.waitUntil(5000) {controller.state.value.playing}
        compose.runOnIdle {controller.selectSource(PlaybackSource.EXTERNAL_SESSION)}
        compose.waitUntil(5000) {controller.source.value==PlaybackSource.EXTERNAL_SESSION&&!controller.state.value.playing}
        compose.onNodeWithTag("eq-panel").assertExists()
        compose.runOnIdle {controller.playQueueIndex(1)}
        compose.waitUntil(10000) {controller.source.value==PlaybackSource.INTERNAL_PLAYER&&controller.state.value.playing&&controller.state.value.index==1}
        compose.onNodeWithTag("local-player").assertExists()
        compose.runOnIdle {controller.remove(3);controller.shuffle(false);controller.repeat(RepeatMode.ONE)}
        compose.waitUntil(5000) {controller.state.value.queue.size==3&&controller.state.value.repeat==RepeatMode.ONE}
        compose.runOnIdle {controller.command("toggle")}
        compose.waitUntil(5000) {!controller.state.value.playing}
        // Pause/seek state is durable, with no autoplay bit persisted.
        compose.waitUntil(5000) {runBlocking {KyEqGraph.playbackPersistence.load().let {
            it.repeat==RepeatMode.ONE&&it.index==1&&it.queue.size==3&&!it.shuffle
        }}}
        val saved=runBlocking {KyEqGraph.playbackPersistence.load()}
        assertEquals(3,saved.queue.size); assertEquals(1,saved.index)
    }
    @Test fun selectedFoldersAlbumsAndLibraryUiAreUsable() {
        val songs=fixtures()
        assertTrue(LibraryMapping.groups(songs,LibrarySection.FOLDERS).any {it.label.contains("kyEQ-Proof")})
        compose.runOnIdle {controller.selectSource(PlaybackSource.INTERNAL_PLAYER)}
        compose.waitUntil(5000) {controller.source.value==PlaybackSource.INTERNAL_PLAYER}
        compose.onNodeWithText("Library").performScrollTo().performClick()
        compose.onNodeWithTag("library-sheet").assertExists()
        compose.onNodeWithText("Albums").performClick()
        compose.onNode(hasText("Local Player Proof") and hasAnyAncestor(hasTestTag("library-sheet"))).assertExists()
        compose.onNodeWithText("Folders").performClick()
        compose.onNodeWithText("Internal storage / Music/kyEQ-Proof").performClick()
        compose.onNodeWithTag("library-list").performScrollToNode(hasText(songs.first().displayTitle))
        compose.onNode(hasText(songs.first().displayTitle) and hasAnyAncestor(hasTestTag("library-sheet"))).assertExists()
        capture("local-library-folder")
    }
    @Test fun backgroundPlaybackPublishesNotificationAndSystemTransport() {
        val song=fixtures().first {it.fileName.contains("flac16")}
        start(listOf(song))
        val position=controller.state.value.positionMs
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        android.os.SystemClock.sleep(1500)
        assertTrue(controller.state.value.playing)
        assertTrue(controller.state.value.positionMs>position)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        assertTrue(context.getSystemService(android.app.NotificationManager::class.java).activeNotifications.isNotEmpty())
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.adoptShellPermissionIdentity(android.Manifest.permission.MEDIA_CONTENT_CONTROL)
        try {
            val session=context.getSystemService(android.media.session.MediaSessionManager::class.java)
                .getActiveSessions(null).first {it.packageName==context.packageName}
            session.transportControls.pause()
            compose.waitUntil(5000) {!controller.state.value.playing}
            session.transportControls.play()
            compose.waitUntil(5000) {controller.state.value.playing}
        } finally {automation.dropShellPermissionIdentity()}
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    }
}
