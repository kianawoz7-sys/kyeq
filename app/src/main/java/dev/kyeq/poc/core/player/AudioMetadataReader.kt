package dev.kyeq.poc.core.player

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.InputStream

/** Off-thread probing. The incremental scanner calls index only for new/changed file signatures. */
class AudioMetadataReader(private val context:Context) {
    private data class ProbedSong(val song:LocalSong,val supportedAudio:Boolean)
    private val detailMutex=Mutex()
    private val detailCache=object:LinkedHashMap<String,ProbedSong>(32,.75f,true) {
        override fun removeEldestEntry(eldest:MutableMap.MutableEntry<String,ProbedSong>?)=size>100
    }
    suspend fun details(song:LocalSong):LocalSong=probe(song,false).song
    suspend fun index(song:LocalSong):LocalSong?=probe(song,true).takeIf {it.supportedAudio}?.song
    private suspend fun probe(song:LocalSong,refresh:Boolean):ProbedSong = withContext(Dispatchers.IO) {
        detailMutex.withLock {
            detailCache[song.uri]?.takeIf { !refresh && (it.song.artworkUri==null || File(Uri.parse(it.song.artworkUri).path ?: "").exists()) }
                ?.let { return@withLock it }
            val retriever=MediaMetadataRetriever()
            var enriched=song
            try {
                retriever.setDataSource(context,Uri.parse(song.uri))
                fun meta(key:Int)=LibraryMapping.clean(retriever.extractMetadata(key))
                val title=meta(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val track=meta(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull()
                val artwork=retriever.embeddedPicture?.takeIf { it.size<=8_000_000 }?.let { bytes ->
                    val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
                    var sample=1
                    while(maxOf(bounds.outWidth,bounds.outHeight)/sample>600) sample*=2
                    BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample })?.let { bmp ->
                        val dir=File(context.cacheDir,"covers").apply { mkdirs() }
                        val digest=java.security.MessageDigest.getInstance("SHA-256").apply {update(song.uri.toByteArray())}
                        val file=File(dir,"${digest.digest(bytes).joinToString("") { "%02x".format(it) }}.jpg")
                        if(!file.exists())file.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG,88,it) }
                        dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(100)?.forEach { it.delete() }
                        bmp.recycle(); Uri.fromFile(file).toString()
                    }
                }
                enriched=song.copy(title=title ?: song.title,artist=meta(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: song.artist,
                    album=meta(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: song.album,
                    albumArtist=meta(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: song.albumArtist,
                    trackNumber=track?.takeIf { it>0 } ?: song.trackNumber,
                    durationMs=meta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it>0 } ?: song.durationMs,
                    artworkUri=artwork ?: song.artworkUri)
            } catch (e:Exception) {
                if(e is CancellationException) throw e
                // Missing/revoked files, unsupported metadata and cache I/O do not crash playback.
            } finally { runCatching { retriever.release() } }
            var audioMime:String?=null; var hasVideo=false
            val extractor=MediaExtractor()
            try {
                extractor.setDataSource(context,Uri.parse(song.uri),null)
                for(i in 0 until extractor.trackCount) {
                    val f=extractor.getTrackFormat(i)
                    val mime=f.getString(MediaFormat.KEY_MIME)
                    if(mime?.startsWith("video/")==true)hasVideo=true
                    if(mime?.startsWith("audio/")==true) {
                        audioMime=mime
                        enriched=enriched.copy(mimeType=SourceMetadata.codecMime(mime,song.mimeType),sampleRateHz=if(f.containsKey(MediaFormat.KEY_SAMPLE_RATE))
                            f.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it>0 } else null)
                    }
                }
            } catch(e:Exception) { if(e is CancellationException) throw e }
            finally { runCatching { extractor.release() } }
            // Source depth only from file headers; decoder/output PCM encoding does not establish source depth.
            runCatching { context.contentResolver.openInputStream(Uri.parse(song.uri))?.use { AudioHeader.read(it) } }
                .getOrNull()?.let { header -> enriched=enriched.copy(sampleRateHz=header.first ?: enriched.sampleRateHz,bitDepth=header.second) }
            val result=ProbedSong(enriched.copy(albumKey=if(refresh)enriched.album?.let {
                "safAlbum:$it\u0000${enriched.albumArtist ?: song.folder ?: ""}"
            } else song.albumKey),AudioFilePolicy.supportedStream(audioMime)&&!hasVideo)
            detailCache[song.uri]=result
            result
        }
    }
}

/** Exact FLAC STREAMINFO / PCM WAV fields, bounded read; unknown compressed depth stays null. */
object AudioHeader {
    fun read(input:InputStream):Pair<Int?,Int?> {
        val bytes=ByteArray(65536); var used=0
        while(used<bytes.size) { val n=input.read(bytes,used,bytes.size-used); if(n<=0) break; used+=n }
        fun label(offset:Int,length:Int)=String(bytes,offset,length,Charsets.US_ASCII)
        fun le(offset:Int,length:Int):Int=(0 until length).fold(0) { acc,i -> acc or ((bytes[offset+i].toInt() and 255) shl (i*8)) }
        if(used>=42 && label(0,4)=="fLaC" && (bytes[4].toInt() and 127)==0) {
            val rate=((bytes[18].toInt() and 255) shl 12) or ((bytes[19].toInt() and 255) shl 4) or ((bytes[20].toInt() and 240) shr 4)
            val bits=(((bytes[20].toInt() and 1) shl 4) or ((bytes[21].toInt() and 240) shr 4))+1
            return rate.takeIf { it>0 } to bits
        }
        if(used>=12 && label(0,4)=="RIFF" && label(8,4)=="WAVE") {
            var offset=12
            while(offset+8<=used) {
                val size=le(offset+4,4); if(size<0 || size>used-offset-8) break
                if(label(offset,4)=="fmt " && size>=16) {
                    val kind=le(offset+8,2)
                    val depth=le(offset+22,2)
                    val valid=if(kind==0xfffe && size>=40) le(offset+26,2).takeIf { it>0 } ?: depth else depth
                    val subtype=if(kind==0xfffe && size>=40) le(offset+32,2) else kind
                    return le(offset+12,4).takeIf { it>0 } to valid.takeIf { subtype==1 && it in 1..64 }
                }
                offset+=8+size+(size and 1)
            }
        }
        return null to null
    }
}
