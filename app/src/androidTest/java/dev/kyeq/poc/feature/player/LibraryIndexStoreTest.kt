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

    @Test fun upgradesV1SchemaWithoutDataLossAndPersistsStatsFavoritesAndPlaylists()=runBlocking {
        val v1Name="library-v1-upgrade.db"
        context.deleteDatabase(v1Name)
        val v1Helper=object:android.database.sqlite.SQLiteOpenHelper(context,v1Name,null,1) {
            override fun onCreate(db:android.database.sqlite.SQLiteDatabase) {
                db.execSQL("CREATE TABLE roots (id TEXT PRIMARY KEY, last_scan INTEGER, error TEXT, recursive INTEGER NOT NULL)")
                db.execSQL("""CREATE TABLE files (
                    root_id TEXT NOT NULL REFERENCES roots(id) ON DELETE CASCADE, document_id TEXT NOT NULL,
                    file_name TEXT NOT NULL, source_mime TEXT, file_size INTEGER, modified INTEGER,
                    song_id TEXT, uri TEXT, title TEXT, artist TEXT, album TEXT, album_artist TEXT,
                    duration INTEGER, track_number INTEGER, disc_number INTEGER, folder_path TEXT,
                    audio_mime TEXT, sample_rate INTEGER, bit_depth INTEGER, artwork_uri TEXT, album_key TEXT,
                    PRIMARY KEY (root_id, document_id))""")
            }
            override fun onUpgrade(db:android.database.sqlite.SQLiteDatabase,o:Int,n:Int) {}
        }
        v1Helper.writableDatabase.use { db ->
            db.execSQL("INSERT INTO roots VALUES ('root', 999, NULL, 1)")
            db.execSQL("INSERT INTO files VALUES ('root','doc1','a.flac','audio/flac',1024,500,'s1','content://disk/s1','Song A','Art','Alb',NULL,1000,1,1,'Music','audio/flac',44100,16,NULL,NULL)")
        }
        v1Helper.close()

        val upgraded=LibraryIndexStore(context,v1Name)
        try {
            val loaded=upgraded.load(setOf("root"))
            assertEquals("Song A",loaded.getValue("root").songs.single().title)
            upgraded.recordPlay("s1",100L)
            upgraded.addPlayTime("s1",5000L,200L)
            upgraded.toggleFavorite("s1",300L)
            val pid=upgraded.createPlaylist("Mix",400L)
            upgraded.addToPlaylist(pid,"s1")
            val stats=upgraded.loadStats()
            assertEquals(1,stats.totalPlays)
            assertEquals(5000L,stats.totalPlayTimeMs)
            assertTrue("s1" in stats.favoriteIds)
            assertEquals(listOf("s1"),stats.playlists.single().songIds)
            upgraded.removeFromPlaylist(pid,"s1")
            upgraded.deletePlaylist(pid)
            assertTrue(upgraded.loadStats().playlists.isEmpty())
        } finally {
            upgraded.close()
            context.deleteDatabase(v1Name)
        }
    }
}
