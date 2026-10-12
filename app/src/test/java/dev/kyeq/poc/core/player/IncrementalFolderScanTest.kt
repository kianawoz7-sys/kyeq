package dev.kyeq.poc.core.player

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class IncrementalFolderScanTest {
    private val folder=MusicFolder("root","content://disk/tree/root","Music","Music")
    private fun file(id:String)=FolderDocument(id,"$id.mp3","audio/mpeg",size=2048,lastModifiedMs=1000)
    private class Reader:FolderDocumentReader {
        var files=List(120) {FolderDocument("$it","$it.mp3","audio/mpeg",size=2048,lastModifiedMs=1000)}
        val probes=mutableListOf<String>()
        var failedDirectory=false;var failedFile:String?=null;var reject:String?=null;var cancelled=false
        override suspend fun root(folder:MusicFolder)=FolderDocument("root","Music",null,directory=true)
        override suspend fun children(folder:MusicFolder,directory:FolderDocument):List<FolderDocument> {
            if(cancelled)throw CancellationException("Stopped")
            if(failedDirectory)error("Disconnected")
            return files
        }
        override suspend fun audio(folder:MusicFolder,file:FolderDocument,parent:FolderDocument):LocalSong? {
            probes+=file.id
            if(file.id==failedFile)error("Unreadable")
            if(file.id==reject)return null
            return LocalSong(file.id,"content://disk/${file.id}",file.name,title="Track ${file.lastModifiedMs}",
                artworkUri="file:///cache/${file.id}-${file.lastModifiedMs}.jpg")
        }
    }
    @Test fun initial120TrackScanProbesEachButNoChangeRescanOpensNone()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r)
        val initial=scanner.scan(folder)
        assertEquals(120,initial.songs.size);assertEquals(120,initial.statistics.probedFiles)
        r.probes.clear()
        val refreshed=scanner.scan(folder,initial.files)
        assertTrue(r.probes.isEmpty());assertEquals(initial.songs,refreshed.songs)
        assertEquals(120,refreshed.statistics.reusedFiles);assertEquals(0,refreshed.statistics.probedFiles)
        assertEquals(1,refreshed.statistics.directoryQueries)
    }
    @Test fun oneAddedFileProbesOnlyThatFileAndPreservesCachedArtwork()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        r.probes.clear();r.files=r.files+file("added")
        val result=scanner.scan(folder,initial.files)
        assertEquals(listOf("added"),r.probes);assertEquals(121,result.songs.size)
        assertEquals(initial.songs,result.songs.filterNot {it.id=="added"})
        assertEquals(1,result.statistics.newFiles);assertEquals(120,result.statistics.reusedFiles)
    }
    @Test fun modifiedTimestampWithSameSizeReprobesOnlyChangedSong()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        r.probes.clear();r.files=r.files.map {if(it.id=="45")it.copy(lastModifiedMs=2000) else it}
        val result=scanner.scan(folder,initial.files)
        assertEquals(listOf("45"),r.probes);assertEquals(1,result.statistics.changedFiles)
        assertEquals("Track 2000",result.songs.first {it.id=="45"}.title)
        assertNotEquals(initial.songs[45].artworkUri,result.songs.first {it.id=="45"}.artworkUri)
    }
    @Test fun changedSizeWithoutTimestampChangeStillReprobes()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        r.probes.clear();r.files=r.files.map {if(it.id=="3")it.copy(size=2050) else it}
        scanner.scan(folder,initial.files);assertEquals(listOf("3"),r.probes)
    }
    @Test fun missingTrackRemovesOnlyItsEntryWithZeroAudioReads()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        val retainedQueue=initial.songs.toList()
        r.probes.clear();r.files=r.files.filterNot {it.id=="8"}
        val result=scanner.scan(folder,initial.files)
        assertTrue(r.probes.isEmpty());assertEquals(119,result.songs.size)
        assertEquals(1,result.statistics.removedFiles);assertEquals(120,retainedQueue.size)
        assertEquals(initial.songs.filterNot {it.id=="8"},result.songs)
    }
    @Test fun rejectedAudioCandidateIsNegativelyCachedUntilItsSignatureChanges()=runBlocking {
        val r=Reader().apply {files=listOf(file("fake"));reject="fake"};val scanner=MusicFolderScanner(r)
        val initial=scanner.scan(folder);assertTrue(initial.songs.isEmpty());assertEquals(1,initial.files.size)
        r.probes.clear();assertTrue(scanner.scan(folder,initial.files).songs.isEmpty());assertTrue(r.probes.isEmpty())
        r.files=r.files.map {it.copy(size=4096)};r.reject=null
        assertEquals(1,scanner.scan(folder,initial.files).songs.size);assertEquals(listOf("fake"),r.probes)
    }
    @Test fun unknownOrZeroModifiedTimeCannotSilentlyHideChanges()=runBlocking {
        for(unknown in listOf<Long?>(null,0)) {
            val r=Reader().apply {files=listOf(file("a").copy(lastModifiedMs=unknown))};val scanner=MusicFolderScanner(r)
            val initial=scanner.scan(folder);r.probes.clear();scanner.scan(folder,initial.files)
            assertEquals(listOf("a"),r.probes)
        }
        assertFalse(FileSignature("x","x.mp3","audio/mpeg",null,1000).unchanged(
            FileSignature("x","x.mp3","audio/mpeg",null,1000)))
    }
    @Test fun mimeAndFilenameChangesInvalidateSignature() {
        val signature=FileSignature.of(file("x"))
        assertFalse(signature.unchanged(signature.copy(name="renamed.mp3")))
        assertFalse(signature.unchanged(signature.copy(mime="audio/flac")))
        assertFalse(signature.unchanged(signature.copy(documentId="other")))
        assertTrue(signature.unchanged(signature.copy()))
    }
    @Test fun partialDirectoryFailurePreservesLastIndexInsteadOfInferringDeletion()=runBlocking {
        val r=Reader();val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        r.failedDirectory=true;r.probes.clear()
        val result=scanner.scan(folder,initial.files)
        assertEquals(initial.songs,result.songs);assertFalse(result.errors.isEmpty())
        assertTrue(r.probes.isEmpty());assertEquals(0,result.statistics.removedFiles)
    }
    @Test fun failedChangedFileKeepsOldSignatureSoNextScanRetriesIt()=runBlocking {
        val r=Reader().apply {files=listOf(file("a"))};val scanner=MusicFolderScanner(r);val initial=scanner.scan(folder)
        r.files=r.files.map {it.copy(lastModifiedMs=2000)};r.failedFile="a"
        val failed=scanner.scan(folder,initial.files)
        assertEquals(initial.songs,failed.songs);assertFalse(failed.errors.isEmpty())
        r.failedFile=null;r.probes.clear()
        scanner.scan(folder,failed.files);assertEquals(listOf("a"),r.probes)
    }
    @Test fun cancellationNeverReturnsAnEmptyReplacementSnapshot() {
        val r=Reader().apply {cancelled=true}
        assertThrows(CancellationException::class.java) {runBlocking {MusicFolderScanner(r).scan(folder)}}
    }
    @Test fun scanRequestsCoalesceBothQueuedAndActiveRoots() {
        val queue=RootScanQueue()
        assertTrue(queue.offer("music"));repeat(100) {assertFalse(queue.offer("music"))}
        assertEquals("music",queue.next());repeat(100) {assertFalse(queue.offer("music"))}
        assertTrue(queue.offer("card"));assertFalse(queue.offer("card"))
        queue.finish("music");assertEquals("card",queue.next());queue.finish("card")
        assertFalse(queue.busy);assertNull(queue.next())
    }
    @Test fun cancelledRootCannotResurfaceAndOtherRootsRemainQueued() {
        val queue=RootScanQueue();queue.offer("music");queue.offer("card");queue.next()
        queue.cancel("music");assertEquals("card",queue.next());queue.cancel("card")
        assertFalse(queue.busy);assertNull(queue.next());assertTrue(queue.offer("music"))
    }
}
