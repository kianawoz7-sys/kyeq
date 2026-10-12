package dev.kyeq.poc.feature.player

import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.espresso.Espresso.pressBack
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.junit.*
import org.junit.Assert.*

/** Synthetic 120-song tree only. Measures actual SAF/extractor/artwork work, not a mocked file list. */
class LibraryScanPerformanceTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val library get()=KyEqGraph.library
    private val path="Music/kyEQ-CacheProof"
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    @Before fun prepare() {
        check(Build.MODEL.contains("sdk")||Build.FINGERPRINT.contains("generic"))
        compose.runOnIdle {KyEqGraph.player.command("stop");KyEqGraph.player.selectSource(PlaybackSource.INTERNAL_PLAYER)}
        compose.waitUntil(30000) {library.state.value.loaded&&!library.state.value.scanning}
        runBlocking {KyEqGraph.playbackPersistence.imports(emptyList())}
        library.state.value.folders.forEach {runBlocking {library.removeFolder(it.folder.id)}}
        library.scan();compose.waitUntil(10000) {library.state.value.songs.isEmpty()&&!library.state.value.scanning}
        shell("rm -f /sdcard/$path/added.mp3")
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/Album-C/118.mp3")
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/Album-C/119.mp3")
    }
    private fun shell(command:String)=ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use {it.readText()}
    private fun rescan(folder:MusicFolder,label:String):ScanStatistics {
        val before=library.state.value.startedScans;val started=SystemClock.elapsedRealtime()
        runBlocking {library.rescanFolder(folder.id)}
        compose.waitUntil(30000) {!library.state.value.scanning}
        assertEquals(before+1,library.state.value.startedScans)
        val stats=library.state.value.folders.first {it.folder.id==folder.id}.lastScan!!
        benchmark(label,library.state.value,stats,SystemClock.elapsedRealtime()-started)
        return stats
    }
    @Test fun initial120AndIncrementalRescansReuseIndexWithoutLifecycleScans() {
        val folder=SafTestFolders.select(compose,path)
        val initial=library.state.value.folders.single().lastScan!!
        assertEquals(120,library.state.value.songs.size);assertEquals(120,initial.probedFiles)
        assertEquals(4,initial.directoryQueries)
        benchmark("initial_120",library.state.value,initial)
        val original=library.state.value.songs.associateBy {it.id}

        val noChange=rescan(folder,"no_change")
        assertEquals(0,noChange.probedFiles);assertEquals(120,noChange.reusedFiles)
        assertEquals(original,library.state.value.songs.associateBy {it.id})

        val requests=library.state.value.startedScans;val time=library.state.value.folders.single().lastScanMs
        compose.onNodeWithText("Library").performScrollTo().performClick()
        compose.onNodeWithTag("manage-music-folders").performClick()
        compose.onNodeWithText("120 tracks · Up to date").assertExists()
        compose.onAllNodes(hasText("Last scanned:",substring=true)).assertCountEquals(1)
        compose.activityRule.scenario.recreate()
        compose.onNodeWithTag("music-folders-sheet").assertExists()
        compose.onNodeWithText("Done").performClick()
        pressBack()
        compose.waitForIdle();SystemClock.sleep(200)
        assertEquals(requests,library.state.value.startedScans);assertEquals(time,library.state.value.folders.single().lastScanMs)

        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/added.mp3")
        val added=rescan(folder,"plus_one")
        assertEquals(121,library.state.value.songs.size);assertEquals(1,added.probedFiles)
        assertEquals(1,added.newFiles);assertEquals(120,added.reusedFiles)
        original.forEach {(id,song)->assertEquals(song,library.state.value.songs.first {it.id==id})}

        val old=library.state.value.songs.first {it.fileName=="118.mp3"}
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/changed.mp3 /sdcard/$path/Album-C/118.mp3")
        val modified=rescan(folder,"modify_one")
        val updated=library.state.value.songs.first {it.id==old.id}
        assertEquals(1,modified.probedFiles);assertEquals(1,modified.changedFiles)
        assertEquals("Changed Folder Metadata",updated.title);assertNotEquals(old.artworkUri,updated.artworkUri)

        val queued=library.state.value.songs.first {it.fileName=="119.mp3"}
        val queueSize=KyEqGraph.player.state.value.queue.size
        compose.runOnIdle {KyEqGraph.player.enqueue(queued)}
        compose.waitUntil(10000) {KyEqGraph.player.state.value.queue.size==queueSize+1}
        val queueIds=KyEqGraph.player.state.value.queue.map {it.id}
        shell("rm /sdcard/$path/Album-C/119.mp3")
        val removed=rescan(folder,"delete_one")
        assertEquals(120,library.state.value.songs.size);assertEquals(0,removed.probedFiles);assertEquals(1,removed.removedFiles)
        assertFalse(library.state.value.songs.any {it.id==queued.id});assertEquals(queueIds,KyEqGraph.player.state.value.queue.map {it.id})

        // Restore fixture files. The next explicit rescan detects these edits; no startup refresh is needed.
        shell("rm /sdcard/$path/added.mp3")
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/Album-C/118.mp3")
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/Album-C/119.mp3")
    }
    @Test fun repeatedRequestsCoalesceAndRemovalCancelsAnActive120FileScan() {
        val folder=SafTestFolders.select(compose,path) // Establish a real persisted grant first.
        runBlocking {library.removeFolder(folder.id)}
        val before=library.state.value.startedScans
        runBlocking {
            library.addFolder(folder.treeUri)
            assertTrue(library.state.value.scanning)
            repeat(40) {library.rescanFolder(folder.id);library.scan()}
        }
        compose.waitUntil(30000) {!library.state.value.scanning}
        assertEquals("Repeated requests must not restart or schedule a second scan",before+1,library.state.value.startedScans)
        assertEquals(120,library.state.value.folders.single().lastScan!!.probedFiles)
        runBlocking {
            library.removeFolder(folder.id)
            library.addFolder(folder.treeUri)
            assertTrue(library.state.value.scanning)
            library.removeFolder(folder.id)
        }
        compose.waitUntil(10000) {!library.state.value.scanning}
        SystemClock.sleep(300)
        assertTrue(library.state.value.folders.isEmpty());assertTrue(library.state.value.songs.isEmpty())
        val database=LibraryIndexStore(compose.activity)
        try {assertTrue(runBlocking {database.load(setOf(folder.id))}.isEmpty())} finally {database.close()}
    }
}

internal fun benchmark(label:String,state:LibraryState,stats:ScanStatistics?=null,wallMs:Long?=null) {
    val json=JSONObject().put("case",label).put("tracks",state.songs.size)
        .put("cacheLoadMs",state.cacheLoadMs).put("startedScansInProcess",state.startedScans)
    stats?.let {json.put("scanMs",it.elapsedMs).put("probed",it.probedFiles).put("reused",it.reusedFiles)
        .put("new",it.newFiles).put("changed",it.changedFiles).put("removed",it.removedFiles).put("childQueries",it.directoryQueries)}
    wallMs?.let {json.put("requestToPublishedMs",it)}
    InstrumentationRegistry.getInstrumentation().sendStatus(0,Bundle().apply {putString("stream","\nKYEQ_LIBRARY_BENCHMARK $json\n")})
}
