package dev.kyeq.poc.core.player

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class MusicFolderTest {
    private fun folder(root:String="root",recursive:Boolean=true,authority:String="disk")=
        MusicFolder(SafIdentity.key(authority,root),"content://$authority/tree/$root",root,root,recursive)
    private fun dir(id:String,name:String=id)=FolderDocument(id,name,"vnd.android.document/directory",true)
    private fun file(id:String,name:String="$id.flac",mime:String?="audio/flac",virtual:Boolean=false)=FolderDocument(id,name,mime,virtual=virtual)
    private class Reader:FolderDocumentReader {
        val children=mutableMapOf<String,List<FolderDocument>>()
        val metadata=mutableMapOf<String,LocalSong>()
        val queried=mutableListOf<String>();val probed=mutableListOf<String>()
        var broken:String?=null;var cancelled=false
        override suspend fun root(folder:MusicFolder):FolderDocument {
            val id=folder.treeUri.substringAfterLast('/')
            if(id==broken)error("Offline")
            return FolderDocument(id,id,"vnd.android.document/directory",true)
        }
        override suspend fun children(folder:MusicFolder,directory:FolderDocument):List<FolderDocument> {
            queried+=directory.id
            if(directory.id==broken)error("Offline")
            if(cancelled)throw CancellationException("Cancelled")
            return children[directory.id].orEmpty()
        }
        override suspend fun audio(folder:MusicFolder,file:FolderDocument,parent:FolderDocument):LocalSong? {
            probed+=file.id
            val authority=folder.treeUri.substringAfter("content://").substringBefore('/')
            return metadata[file.id]?.copy(id=SafIdentity.key(authority,file.id),
                uri="${folder.treeUri}/document/${file.id}",folder=parent.id)
        }
        fun audio(file:FolderDocument,title:String="Same title",duration:Long=50) {
            metadata[file.id]=LocalSong(file.id,"content://disk/${file.id}",file.name,title=title,artist="Same artist",durationMs=duration)
        }
    }
    @Test fun startsWithNoImplicitDeviceSources() {
        assertTrue(MusicFolderCodec.decode(null).isEmpty())
        assertTrue(ScopedLibrary.merge(emptyMap(),emptyList()).isEmpty())
    }
    @Test fun recursionIncludesNestedAudioByDefault()=runBlocking {
        val r=Reader();val a=file("a");val b=file("b")
        r.children["root"]=listOf(a,dir("album"));r.children["album"]=listOf(b)
        r.audio(a);r.audio(b)
        assertEquals(2,MusicFolderScanner(r).scan(folder()).songs.size)
        assertEquals(listOf("root","album"),r.queried)
    }
    @Test fun recursionOffDoesNotEvenEnumerateChildFolders()=runBlocking {
        val r=Reader();val a=file("a");val b=file("b")
        r.children["root"]=listOf(a,dir("album"));r.children["album"]=listOf(b);r.audio(a);r.audio(b)
        assertEquals(listOf("a.flac"),MusicFolderScanner(r).scan(folder(recursive=false)).songs.map {it.fileName})
        assertEquals(listOf("root"),r.queried)
    }
    @Test fun skipsHiddenSystemVirtualAndNonAudioWithoutProbingThem()=runBlocking {
        val r=Reader();val good=file("good")
        r.children["root"]=listOf(good,file("hidden",".track.mp3"),dir("secret",".secret"),
            dir("system","System Volume Information"),dir("trash","\$RECYCLE.BIN"),dir("lost","lost+found"),
            file("cover","cover.jpg","image/jpeg"),file("text","notes.txt","text/plain"),file("virtual",virtual=true))
        r.audio(good)
        assertEquals(1,MusicFolderScanner(r).scan(folder()).songs.size)
        assertEquals(listOf("root"),r.queried);assertEquals(listOf("good"),r.probed)
    }
    @Test fun renamedArbitraryFileIsCandidateButNeverIndexedWithoutAudioProbe()=runBlocking {
        val r=Reader();r.children["root"]=listOf(file("fake","readme.mp3","audio/mpeg"))
        assertTrue(MusicFolderScanner(r).scan(folder()).songs.isEmpty())
        assertEquals(listOf("fake"),r.probed)
    }
    @Test fun legitimateVeryShortTracksRemainSongs()=runBlocking {
        val r=Reader();val tiny=file("tiny");r.children["root"]=listOf(tiny);r.audio(tiny,duration=10)
        assertEquals(10L,MusicFolderScanner(r).scan(folder()).songs.single().durationMs)
    }
    @Test fun providerCyclesAndRepeatedDocumentRowsDoNotDuplicateOrLoop()=runBlocking {
        val r=Reader();val a=file("a");r.audio(a)
        r.children["root"]=listOf(dir("child"),a,a);r.children["child"]=listOf(dir("root"),a)
        assertEquals(1,MusicFolderScanner(r).scan(folder()).songs.size)
        assertEquals(listOf("root","child"),r.queried);assertEquals(listOf("a"),r.probed)
    }
    @Test fun overlappingTreesDeduplicateByAuthorityAndDocumentNotTreeUri()=runBlocking {
        val r=Reader();val a=file("a");r.audio(a);r.children["root"]=listOf(dir("child"));r.children["child"]=listOf(a)
        val parent=MusicFolderScanner(r).scan(folder()).songs;val child=MusicFolderScanner(r).scan(folder("child")).songs
        assertNotEquals(parent.single().uri,child.single().uri)
        assertEquals(1,ScopedLibrary.merge(mapOf("root" to parent,"child" to child),emptyList()).size)
    }
    @Test fun removingOneSourceRetainsOverlapAndDropsExclusiveFiles()=runBlocking {
        val r=Reader();val a=file("a");val b=file("b");r.audio(a);r.audio(b)
        r.children["root"]=listOf(a,dir("child"));r.children["child"]=listOf(b)
        val parent=MusicFolderScanner(r).scan(folder()).songs;val child=MusicFolderScanner(r).scan(folder("child")).songs
        assertEquals(2,ScopedLibrary.merge(mapOf("root" to parent,"child" to child),emptyList()).size)
        assertEquals(listOf("b.flac"),ScopedLibrary.merge(mapOf("child" to child),emptyList()).map {it.fileName})
        assertTrue(ScopedLibrary.merge(emptyMap(),emptyList()).isEmpty())
    }
    @Test fun identicalMetadataNeverDeduplicatesDifferentDocumentsOrAuthorities()=runBlocking {
        val r=Reader();val a=file("a");val b=file("b");r.audio(a);r.audio(b);r.children["root"]=listOf(a,b)
        val primary=MusicFolderScanner(r).scan(folder()).songs
        val removable=MusicFolderScanner(r).scan(folder(authority="card")).songs
        assertEquals(4,ScopedLibrary.merge(mapOf("primary" to primary,"card" to removable),emptyList()).size)
        assertNotEquals(SafIdentity.key("ab","c:d"),SafIdentity.key("a","bc:d"))
    }
    @Test fun individualImportAndTreeDocumentShareIdentity() {
        val key=SafIdentity.key("disk","root/track")
        val song=LocalSong(key,"content://disk/tree/root/document/root%2Ftrack","track.flac")
        assertEquals(1,ScopedLibrary.merge(mapOf("root" to listOf(song)),listOf(song.copy(uri="content://disk/document/root%2Ftrack"))).size)
    }
    @Test fun rescanReplacesSnapshotIncludingDeletedAddedAndChangedMetadata()=runBlocking {
        val r=Reader();val a=file("a");val b=file("b");val c=file("c")
        r.audio(a,title="Before");r.audio(b);r.children["root"]=listOf(a,b)
        val before=MusicFolderScanner(r).scan(folder()).songs
        r.audio(a,title="Changed");r.audio(c);r.children["root"]=listOf(a,c)
        val after=MusicFolderScanner(r).scan(folder()).songs
        assertEquals(before.first().id,after.first().id)
        assertEquals("Changed",after.first().title)
        assertEquals(setOf("a.flac","c.flac"),after.map {it.fileName}.toSet())
    }
    @Test fun inaccessibleSubfolderReportsPartialScanInsteadOfCrashing()=runBlocking {
        val r=Reader();val a=file("a");r.audio(a);r.children["root"]=listOf(a,dir("broken"));r.broken="broken"
        val result=MusicFolderScanner(r).scan(folder())
        assertEquals(1,result.songs.size);assertEquals(listOf("Couldn't read broken."),result.errors)
    }
    @Test fun rootAccessFailureIsNotMisreportedAsEmptySuccessfulScan() {
        val r=Reader();r.broken="root"
        assertThrows(IllegalStateException::class.java) {runBlocking {MusicFolderScanner(r).scan(folder())}}
    }
    @Test fun cancellationStopsTraversalWithoutTurningIntoFolderError() {
        val r=Reader();r.cancelled=true
        assertThrows(CancellationException::class.java) {runBlocking {MusicFolderScanner(r).scan(folder())}}
    }
    @Test fun folderOptionsAndReadableNamesPersistIndependentlyOfQueue() {
        val folders=listOf(folder(),folder("Album",false,"card").copy(name="歌曲",path="Storage 1234-5678 / Music"))
        assertEquals(folders,MusicFolderCodec.decode(MusicFolderCodec.encode(folders)))
        assertEquals("Internal storage / Music/Album",SafIdentity.path("com.android.externalstorage.documents","primary:Music/Album","Album"))
        assertEquals("Storage 1234-5678 / Music",SafIdentity.path("com.android.externalstorage.documents","1234-5678:Music","Music"))
        assertEquals("Music · other.provider",SafIdentity.path("other.provider","opaque","Music"))
    }
    @Test fun folderCodecRejectsCorruptOrDuplicateRegistries() {
        assertThrows(IllegalArgumentException::class.java) {MusicFolderCodec.decode("!")}
        assertThrows(IllegalArgumentException::class.java) {MusicFolderCodec.decode(MusicFolderCodec.encode(listOf(folder(),folder())))}
        assertThrows(IllegalArgumentException::class.java) {MusicFolderCodec.encode(List(65) {folder("$it")})}
    }
    @Test fun saveRejectsOversizedProviderDataThatCouldNotBeLoadedAfterRestart() {
        val longName="音".repeat(7900)
        val folders=List(64) {folder("$it").copy(name=longName,path=longName,treeUri="content://disk/$longName")}
        assertThrows(IllegalArgumentException::class.java) {MusicFolderCodec.encode(folders)}
    }
    @Test fun candidatePolicyRequiresRealSupportedAudioAfterContainerProbe() {
        listOf("MP3","flac","wav","m4a","alac","aac","ogg","opus").forEach {
            assertTrue(AudioFilePolicy.candidate("track.$it","application/octet-stream"))
        }
        assertTrue(AudioFilePolicy.candidate("opaque", "audio/flac"))
        assertFalse(AudioFilePolicy.candidate("cover.mp3","image/jpeg"))
        assertFalse(AudioFilePolicy.candidate("readme.txt","text/plain"))
        assertFalse(AudioFilePolicy.supportedStream("video/mp4"))
        assertTrue(AudioFilePolicy.supportedStream("audio/raw"))
    }
}
