package dev.kyeq.poc.feature.player

import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*

/** Dedicated emulator fixtures only. No real-device/user-file mutations. */
class FolderLibraryIntegrationTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val library get()=KyEqGraph.library
    private val path="Music/kyEQ-FolderProof"
    @Before fun reset() {
        check(Build.MODEL.contains("sdk")||Build.FINGERPRINT.contains("generic"))
        compose.runOnIdle {KyEqGraph.player.command("stop");KyEqGraph.player.selectSource(PlaybackSource.INTERNAL_PLAYER)}
        compose.waitUntil(10000) {library.state.value.loaded&&!library.state.value.scanning}
        runBlocking {KyEqGraph.playbackPersistence.imports(emptyList())}
        library.scan()
        compose.waitUntil(30000) {!library.state.value.scanning}
        library.state.value.folders.forEach {runBlocking {library.removeFolder(it.folder.id)}}
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/original.mp3 /sdcard/$path/Album/02-tone.mp3")
        shell("rm -f /sdcard/$path/added.flac")
    }
    private fun shell(command:String):String=ParcelFileDescriptor.AutoCloseInputStream(
        InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use {it.readText()}
    private fun selected()=SafTestFolders.select(compose,path)
    private fun idle() {compose.waitUntil(30000) {!library.state.value.scanning}}
    private fun rescan(id:String) {runBlocking {library.rescanFolder(id)};idle()}
    @After fun finish() {compose.runOnIdle {KyEqGraph.player.command("stop")}}

    @Test fun emptyLibraryDoesNotReadGlobalMediaAndRealPickerGrantScopesTheIndex() {
        assertTrue(library.state.value.songs.isEmpty())
        val folder=selected();val state=library.state.value
        assertEquals(3,state.songs.size)
        assertTrue(state.songs.all {it.folder?.contains("kyEQ-FolderProof")==true})
        assertFalse(state.songs.any {it.fileName=="fake.mp3"||it.fileName=="hidden.wav"||it.folder?.contains("Unselected")==true})
        assertTrue(state.songs.first {it.fileName=="01-short.wav"}.durationMs!!<1000)
        assertEquals(3,state.folders.single().trackCount)
        assertEquals(FolderScanState.READY,state.folders.single().scanState)
        assertTrue(compose.activity.contentResolver.persistedUriPermissions.any {it.uri.toString()==folder.treeUri&&it.isReadPermission})
        val durable=runBlocking {MusicFolderStore(compose.activity).load()}
        assertEquals(folder,durable.single())
    }
    @Test fun recursionToggleAndOverlappingSourcesHaveStableDocumentIdentity() {
        val parent=selected();val before=library.state.value.songs.associateBy {it.fileName}
        val child=SafTestFolders.select(compose,"$path/Album")
        assertEquals(3,library.state.value.songs.size)
        assertEquals(2,library.state.value.folders.size)
        runBlocking {library.scanSubfolders(parent.id,false)};idle()
        assertEquals(3,library.state.value.songs.size) // explicit child still supplies its song
        runBlocking {library.removeFolder(child.id)};idle()
        assertEquals(2,library.state.value.songs.size)
        runBlocking {library.scanSubfolders(parent.id,true)};idle()
        assertEquals(before.keys,library.state.value.songs.map {it.fileName}.toSet())
        assertEquals(before["02-tone.mp3"]!!.id,library.state.value.songs.first {it.fileName=="02-tone.mp3"}.id)
        assertTrue(runBlocking {MusicFolderStore(compose.activity).load()}.single().scanSubfolders)
    }
    @Test fun rescanDetectsRealAddedDeletedAndEditedMetadataWithoutStaleProbeCache() {
        val folder=selected();val original=library.state.value.songs.first {it.fileName=="02-tone.mp3"}
        shell("cp /sdcard/Download/kyEQ-FolderProofSources/changed.mp3 /sdcard/$path/Album/02-tone.mp3")
        shell("cp /sdcard/Music/kyEQ-Proof/03-flac16.flac /sdcard/$path/added.flac")
        rescan(folder.id)
        assertEquals(4,library.state.value.songs.size)
        val changed=library.state.value.songs.first {it.id==original.id}
        assertEquals("Changed Folder Metadata",changed.title)
        assertEquals("Rescan Artist",changed.artist)
        assertNotEquals(original.artworkUri,changed.artworkUri)
        shell("rm /sdcard/$path/added.flac")
        rescan(folder.id)
        assertEquals(3,library.state.value.songs.size)
        assertFalse(library.state.value.songs.any {it.fileName=="added.flac"})
    }
    @Test fun removalUnindexesButLeavesFilesPlaybackAndQueueAlone() {
        val folder=selected();val song=library.state.value.songs.first {it.fileName=="01-tone.wav"}
        compose.runOnIdle {KyEqGraph.player.play(listOf(song),0)}
        compose.waitUntil(10000) {KyEqGraph.player.state.value.playing}
        val queue=KyEqGraph.player.state.value.queue
        runBlocking {library.removeFolder(folder.id)};idle()
        assertTrue(library.state.value.songs.isEmpty());assertTrue(library.state.value.folders.isEmpty())
        assertEquals(queue,KyEqGraph.player.state.value.queue)
        assertTrue(KyEqGraph.player.state.value.playing)
        compose.activity.contentResolver.openFileDescriptor(android.net.Uri.parse(song.uri),"r")!!.use {assertTrue(it.statSize>0)}
        assertTrue(runBlocking {MusicFolderStore(compose.activity).load()}.isEmpty())
    }
    @Test fun revokedTreeAccessReportsErrorAndCanRecoverByReselection() {
        val folder=selected()
        compose.activity.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(folder.treeUri),Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // End the Activity's temporary result grant before checking persisted access.
        compose.activityRule.scenario.recreate()
        rescan(folder.id)
        assertEquals(FolderScanState.ERROR,library.state.value.folders.single().scanState)
        assertNotNull(library.state.value.folders.single().error)
        assertEquals("Unavailable storage must preserve the previous cached tracks",3,library.state.value.songs.size)
        selected()
        assertEquals(FolderScanState.READY,library.state.value.folders.single().scanState)
    }
    @Test fun managementSheetExposesRealCountsRecursionAndNonDestructiveRemoval() {
        val folder=selected()
        StoragePickerMonitor().use {monitor ->
            compose.onNodeWithText("Library").performScrollTo().performClick()
            compose.onNodeWithText("Music folders").performClick()
            compose.onNodeWithTag("music-folders-sheet").assertExists()
            compose.onNodeWithText("3 tracks · Up to date").assertExists()
            compose.onNodeWithText("Internal storage / $path").assertExists()
            compose.onNodeWithTag("subfolders:${folder.id}").performClick()
            compose.waitUntil(30000) {!library.state.value.scanning&&library.state.value.songs.size==2}
            compose.onNodeWithText("2 tracks · Up to date").assertExists()
            compose.onNodeWithText("Rescan").performClick();idle()
            compose.onNodeWithText("Remove").performClick()
            compose.waitUntil(10000) {library.state.value.folders.isEmpty()}
            compose.onNodeWithTag("add-music-folder").assertExists()
            assertTrue("Management, Rescan and Remove must never reopen a picker",monitor.intents.isEmpty())
        }
    }
    @Test fun productionAddFolderReceivesAndPersistsTheSystemPickerResult() {
        val folder=selected()
        runBlocking {library.removeFolder(folder.id)};idle()
        StoragePickerMonitor(cancel=false).use {monitor ->
            compose.onNodeWithText("Library").performScrollTo().performClick()
            compose.onNodeWithText("Music folders").performClick()
            assertTrue(monitor.intents.isEmpty())
            compose.onNodeWithTag("add-music-folder").performClick()
            assertTreeOnly(monitor.intents.single())
            SafTestFolders.clickText("Use this folder");SafTestFolders.clickText("Allow")
            compose.waitUntil(30000) {library.state.value.let {it.folders.isNotEmpty()&&!it.scanning}}
            val returned=library.state.value.folders.single()
            assertEquals(FolderScanState.READY,returned.scanState)
            assertEquals(runBlocking {MusicFolderStore(compose.activity).load()}.single(),returned.folder)
            assertTrue(compose.activity.contentResolver.persistedUriPermissions.any {it.uri.toString()==returned.folder.treeUri&&it.isReadPermission})
            compose.onNodeWithTag("music-folders-sheet").assertExists()
            compose.onNodeWithText("${returned.trackCount} tracks · Up to date").assertExists()
        }
    }
    @Test fun queuedRescansAndRemovalCannotRepublishADeletedSource() {
        val folder=selected();val child=SafTestFolders.select(compose,"$path/Album")
        runBlocking {
            listOf(launch {library.scanSubfolders(folder.id,false)},launch {library.rescanFolder(folder.id)},
                launch {library.removeFolder(folder.id)}).joinAll()
        }
        idle();android.os.SystemClock.sleep(300)
        assertEquals(listOf(child.id),library.state.value.folders.map {it.folder.id})
        assertEquals(listOf("02-tone.mp3"),library.state.value.songs.map {it.fileName})
    }
    @Test fun individualImportsRemainSupportedAndDeduplicateAgainstTheSameTreeDocument() {
        val folder=selected()
        val document=SafTestFolders.selectFile(compose,"$path/01-tone.wav")
        runBlocking {library.importFiles(listOf(document))};idle()
        assertEquals(3,library.state.value.songs.size)
        runBlocking {library.removeFolder(folder.id)};idle()
        assertEquals(listOf("01-tone.wav"),library.state.value.songs.map {it.fileName})
        assertEquals("Imported files",library.state.value.songs.single().folder)
        runBlocking {KyEqGraph.playbackPersistence.imports(emptyList())}
        library.scan()
        compose.waitUntil(30000) {!library.state.value.scanning&&library.state.value.songs.isEmpty()}
    }
    @Test fun legacyMediaStoreQueueStillPlaysWithoutPopulatingGlobalLibrary() {
        val permission=if(Build.VERSION.SDK_INT>=33)"android.permission.READ_MEDIA_AUDIO" else "android.permission.READ_EXTERNAL_STORAGE"
        shell("pm grant dev.kyeq.poc $permission") // Simulates an already-granted Phase 5 installation.
        val folder=selected()
        val result=CompletableDeferred<android.net.Uri?>()
        android.media.MediaScannerConnection.scanFile(compose.activity,
            arrayOf("/storage/emulated/0/Music/kyEQ-Proof/01-tone.wav"),arrayOf("audio/wav")) {_,uri ->result.complete(uri)}
        val indexed=runBlocking {withTimeout(10000) {requireNotNull(result.await())}}
        val uri=android.content.ContentUris.withAppendedId(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            android.content.ContentUris.parseId(indexed)).toString()
        val legacy=LocalSong(uri,uri,"01-tone.wav",folder="Music/kyEQ-Proof/")
        compose.runOnIdle {KyEqGraph.player.play(listOf(legacy),0)}
        compose.waitUntil(10000) {KyEqGraph.player.state.value.playing}
        assertEquals(uri,KyEqGraph.player.state.value.current!!.uri)
        rescan(folder.id)
        assertEquals(3,library.state.value.songs.size)
        assertTrue(library.state.value.songs.all {it.folder?.contains("kyEQ-FolderProof")==true})
        // Host revokes the simulated legacy grant after the suite; revoking here would kill the test process.
    }
}
