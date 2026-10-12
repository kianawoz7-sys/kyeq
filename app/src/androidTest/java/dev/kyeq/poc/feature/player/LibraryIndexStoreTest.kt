package dev.kyeq.poc.feature.player

import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

class LibraryIndexStoreTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    private val name="library-index-fixture.db"
    private lateinit var store:LibraryIndexStore
    private val folder=MusicFolder("root","content://disk/tree/root","Music","Music")
    private fun entry(id:String)=IndexedAudioFile(FileSignature(id,"$id.flac","audio/flac",2048,1000),
        LocalSong(id,"content://disk/$id","$id.flac","Title","Artist","Album","Album artist",15000,2,1,
            "Music/Album","audio/flac",44100,24,"file:///covers/$id.jpg","album-id"))
    private fun result(files:List<IndexedAudioFile>)=FolderScanResult(files.mapNotNull {it.song},files=files)
    @Before fun start() {context.deleteDatabase(name);store=LibraryIndexStore(context,name)}
    @After fun finish() {store.close();context.deleteDatabase(name)}
    @Test fun allMetadataSignaturesAndRejectedCandidatesSurviveDatabaseReopen()=runBlocking {
        val files=listOf(entry("1"),entry("2").copy(song=null))
        store.save(folder,null,result(files),1234);store.close();store=LibraryIndexStore(context,name)
        val saved=store.load(setOf(folder.id)).getValue(folder.id)
        assertEquals(files,saved.files);assertEquals(1234L,saved.lastScanMs);assertTrue(saved.recursive)
        assertEquals(1,saved.songs.size)
    }
    @Test fun deltaCommitKeepsUnchangedRowsAndRemovesOnlyMissingDocuments()=runBlocking {
        val original=listOf(entry("1"),entry("2"));store.save(folder,null,result(original),1000)
        val before=store.load(setOf(folder.id)).getValue(folder.id)
        val changed=entry("2").copy(signature=entry("2").signature.copy(size=4000),song=entry("2").song!!.copy(title="Changed"))
        store.save(folder,before,result(listOf(original[0],changed,entry("3"))),2000)
        val refreshed=store.load(setOf(folder.id)).getValue(folder.id)
        assertEquals(listOf(original[0],changed,entry("3")),refreshed.files)
        store.save(folder,refreshed,result(listOf(original[0],entry("3"))),3000)
        assertEquals(listOf(original[0],entry("3")),store.load(setOf(folder.id)).getValue(folder.id).files)
    }
    @Test fun noChangeCommitDoesNotCascadeDeleteRowsAndFailureKeepsCachedLibrary()=runBlocking {
        val files=List(120) {entry("%03d".format(it))};store.save(folder,null,result(files),1000)
        val before=store.load(setOf(folder.id)).getValue(folder.id)
        store.save(folder,before,result(files),2000);store.failure(folder,"Storage disconnected")
        val saved=store.load(setOf(folder.id)).getValue(folder.id)
        assertEquals(files,saved.files);assertEquals(2000L,saved.lastScanMs);assertEquals("Storage disconnected",saved.error)
    }
    @Test fun removingOneRootLeavesOverlappingSourceAndItsIndexIntact()=runBlocking {
        val child=folder.copy(id="child",treeUri="content://disk/tree/child",scanSubfolders=false)
        store.save(folder,null,result(listOf(entry("1"))),1000)
        store.save(child,null,result(listOf(entry("1"),entry("2"))),2000)
        store.remove(folder.id)
        val cached=store.load(setOf(folder.id,child.id))
        assertFalse(cached.containsKey(folder.id));assertEquals(2,cached.getValue(child.id).songs.size)
        assertFalse(cached.getValue(child.id).recursive)
    }
}
