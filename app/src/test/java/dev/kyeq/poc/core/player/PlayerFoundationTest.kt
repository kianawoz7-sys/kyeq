package dev.kyeq.poc.core.player

import java.io.ByteArrayInputStream
import org.junit.Assert.*
import org.junit.Test

class PlayerFoundationTest {
    private fun song(id:String,album:String?="Album",artist:String?="Artist",folder:String?="Music/",track:Int?=null)=
        LocalSong(id,"content://media/external/audio/media/$id","$id.flac",album=album,artist=artist,folder=folder,trackNumber=track)
    @Test fun albumsWithSameNameAndDifferentArtistsStaySeparate() {
        val groups=LibraryMapping.groups(listOf(song("1",artist="A"),song("2",artist="B")),LibrarySection.ALBUMS)
        assertEquals(2,groups.size)
    }
    @Test fun mediaStoreAlbumIdentityKeepsCompilationArtistsTogether() {
        val songs=listOf(song("1",artist="A").copy(albumKey="album:7"),song("2",artist="B").copy(albumKey="album:7"))
        assertEquals(1,LibraryMapping.groups(songs,LibrarySection.ALBUMS).size)
    }
    @Test fun folderMembershipAndAlbumTrackOrderArePreserved() {
        val songs=listOf(song("1",track=8),song("2",track=1),song("3",folder="Podcasts/",track=4))
        val groups=LibraryMapping.groups(songs,LibrarySection.FOLDERS)
        assertEquals(listOf("2","1"),groups.single {it.label=="Music/"}.songs.map {it.id})
        assertEquals(1,groups.single {it.label=="Podcasts/"}.songs.size)
    }
    @Test fun unknownMetadataIsNullAndTitleFallsBackToRealFilename() {
        assertNull(LibraryMapping.clean("<unknown>")); assertNull(LibraryMapping.clean(" "))
        val s=song("1",album=null,artist=null)
        assertEquals("1.flac",s.displayTitle); assertNull(s.sampleRateHz); assertNull(s.bitDepth)
        assertEquals("Album unavailable",LibraryMapping.groups(listOf(s),LibrarySection.ALBUMS).single().label)
    }
    @Test fun trackEncodingSeparatesDiscFromTrack() {
        assertEquals(12 to 2,LibraryMapping.track(2012)); assertEquals(4 to null,LibraryMapping.track(4))
        assertEquals(null to null,LibraryMapping.track(0))
    }
    @Test fun containerDoesNotInventAacOrBitDepth() {
        val s=LocalSong("1","content://test/1","lossless.m4a",mimeType="audio/mp4")
        assertEquals("M4A",s.formatLabel); assertNull(s.bitDepth)
        assertEquals("ALAC",s.copy(mimeType="audio/alac").formatLabel)
    }
    @Test fun platformExtractedRawPcmDoesNotRelabelFlacAsWav() {
        val source=song("1").copy(mimeType="audio/flac")
        val mime=SourceMetadata.codecMime("audio/raw",source.mimeType)
        assertEquals("FLAC",source.copy(mimeType=mime).formatLabel)
        assertEquals("FLAC",source.copy(mimeType="audio/raw").formatLabel)
        assertEquals("audio/alac",SourceMetadata.codecMime("audio/alac","audio/mp4"))
    }
    @Test fun queueAllowsDuplicatesButRejectsNetworkAndOutOfRangeSelection() {
        assertTrue(QueueRules.validate(listOf(song("1"),song("1")),1))
        assertFalse(QueueRules.validate(listOf(song("1")),2))
        assertFalse(QueueRules.validate(listOf(song("1").copy(uri="https://example.org/music")),0))
        assertFalse(QueueRules.validate(emptyList(),0))
    }
    @Test fun restoredQueueKeepsOrderDuplicatesShuffleRepeatAndPosition() {
        val saved=SavedPlayback(listOf(song("2"),song("1"),song("2")),2,42100,true,RepeatMode.ONE)
        assertEquals(saved,PlaybackCodec.decode(PlaybackCodec.encode(saved)))
    }
    @Test fun persistenceRetainsNullableSourceMetadataAndArtworkReference() {
        val song=song("1",album=null,artist=null).copy(sampleRateHz=44100,bitDepth=24,artworkUri="file:///cache/cover.jpg")
        assertEquals(song,PlaybackCodec.decode(PlaybackCodec.encode(SavedPlayback(listOf(song)))).queue.single())
    }
    @Test fun restoreClampsPositionAndSelectionAndDoesNotRepresentAutoplay() {
        val restored=QueueRules.restored(SavedPlayback(listOf(song("1")),index=20,positionMs=-10))
        assertEquals(0,restored.index); assertEquals(0L,restored.positionMs)
        assertFalse(PlayerSnapshot(queue=restored.queue,index=restored.index).playing)
    }
    @Test fun currentTrackIsDerivedOnlyFromQueueIndex() {
        val s=PlayerSnapshot(queue=listOf(song("1"),song("2")),index=1,playing=true)
        assertEquals("2",s.current?.id); assertNull(s.copy(index=-1).current)
        assertEquals("1",s.copy(index=0,playing=false).current?.id)
    }
    @Test fun externalSelectionRequiresStoppingLocalBeforePublishingSource() {
        assertEquals(PlaybackSource.EXTERNAL_SESSION to true,SourcePolicy.select(PlaybackSource.EXTERNAL_SESSION,true))
        assertEquals(PlaybackSource.EXTERNAL_SESSION to false,SourcePolicy.select(PlaybackSource.EXTERNAL_SESSION,false))
        assertEquals(PlaybackSource.INTERNAL_PLAYER,SourcePolicy.onLocalPlayback())
    }
    @Test fun corruptedOrFuturePersistenceFailsExplicitly() {
        assertThrows(Exception::class.java) { PlaybackCodec.decode("bad") }
        assertThrows(IllegalArgumentException::class.java) { PlaybackCodec.decode("a".repeat(4_000_001)) }
    }
    @Test fun flacHeaderReadsSourceRateAndDepthWithoutDecoderGuessing() {
        val b=ByteArray(42); "fLaC".toByteArray().copyInto(b); b[7]=34
        val rate=44100; val bits=24-1
        b[18]=(rate shr 12).toByte(); b[19]=(rate shr 4).toByte()
        b[20]=(((rate and 15) shl 4) or ((bits shr 4) and 1)).toByte(); b[21]=((bits and 15) shl 4).toByte()
        assertEquals(44100 to 24,AudioHeader.read(ByteArrayInputStream(b)))
    }
    @Test fun wavReadsPcmDepthButDoesNotCallFloatDepthIntegerPcm() {
        val b=ByteArray(44); "RIFF".toByteArray().copyInto(b); "WAVEfmt ".toByteArray().copyInto(b,8)
        b[16]=16; b[20]=1; b[24]=0x44; b[25]=0xac.toByte(); b[34]=16
        assertEquals(44100 to 16,AudioHeader.read(ByteArrayInputStream(b)))
        b[20]=3; b[34]=32
        assertEquals(44100 to null,AudioHeader.read(ByteArrayInputStream(b)))
    }
    @Test fun malformedHeaderDoesNotInventTechnicalInformation() {
        assertEquals(null to null,AudioHeader.read(ByteArrayInputStream(byteArrayOf(1,2))))
    }
}
