package dev.kyeq.poc.core.player

import android.content.Context
import android.graphics.Bitmap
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
import java.security.MessageDigest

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
            detailCache[song.uri]?.takeIf { entry ->
                val art = entry.song.artworkUri
                val artValid = art == null || Uri.parse(art).let { u -> u.scheme != "file" || File(u.path ?: "").exists() }
                !refresh && artValid
            }?.let { return@withLock it }
            val uri=Uri.parse(song.uri)
            val retriever=MediaMetadataRetriever()
            var enriched=song
            var embeddedBytes:ByteArray?=null
            var pfdFallback=false
            try {
                try {
                    retriever.setDataSource(context,uri)
                } catch (_:Exception) {
                    pfdFallback=true
                    context.contentResolver.openFileDescriptor(uri,"r")?.use { pfd ->
                        retriever.setDataSource(pfd.fileDescriptor)
                    }
                }
                fun meta(key:Int)=LibraryMapping.clean(retriever.extractMetadata(key))
                val title=meta(MediaMetadataRetriever.METADATA_KEY_TITLE)
                val track=meta(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER)?.substringBefore('/')?.toIntOrNull()
                embeddedBytes=retriever.embeddedPicture
                if(embeddedBytes==null && !pfdFallback) {
                    embeddedBytes=readEmbeddedPicturePfd(context,uri)
                }
                val artwork=embeddedBytes?.takeIf { it.size<=8_000_000 }?.let { bytes -> persistCoverBytes(context,bytes,600) }
                val bitrate=meta(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull()?.let { (it/1000).takeIf { kbps -> kbps>0 } }
                enriched=song.copy(title=title ?: song.title,artist=meta(MediaMetadataRetriever.METADATA_KEY_ARTIST) ?: song.artist,
                    album=meta(MediaMetadataRetriever.METADATA_KEY_ALBUM) ?: song.album,
                    albumArtist=meta(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST) ?: song.albumArtist,
                    trackNumber=track?.takeIf { it>0 } ?: song.trackNumber,
                    durationMs=meta(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it>0 } ?: song.durationMs,
                    artworkUri=artwork ?: song.artworkUri,
                    genre=meta(MediaMetadataRetriever.METADATA_KEY_GENRE) ?: song.genre,
                    year=meta(MediaMetadataRetriever.METADATA_KEY_YEAR)?.take(4)?.toIntOrNull()?.takeIf { it in 1900..2100 } ?: song.year,
                    bitrateKbps=bitrate ?: song.bitrateKbps)
            } catch (e:Exception) {
                if(e is CancellationException) throw e
                // Missing/revoked files, unsupported metadata and cache I/O do not crash playback.
            } finally { runCatching { retriever.release() } }
            var audioMime:String?=null; var hasVideo=false
            val extractor=MediaExtractor()
            try {
                try {
                    extractor.setDataSource(context,uri,null)
                } catch (_:Exception) {
                    context.contentResolver.openFileDescriptor(uri,"r")?.use { pfd ->
                        extractor.setDataSource(pfd.fileDescriptor)
                    }
                }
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
            runCatching { context.contentResolver.openInputStream(uri)?.use { AudioHeader.read(it) } }
                .getOrNull()?.let { header -> enriched=enriched.copy(sampleRateHz=header.first ?: enriched.sampleRateHz,bitDepth=header.second) }
            val result=ProbedSong(enriched.copy(albumKey=if(refresh)enriched.album?.let {
                "safAlbum:$it\u0000${enriched.albumArtist ?: song.folder ?: ""}"
            } else song.albumKey),AudioFilePolicy.supportedStream(audioMime)&&!hasVideo)
            detailCache[song.uri]=result
            result
        }
    }

    companion object {
        private const val MAX_COVERS = 600

        private fun readEmbeddedPicturePfd(context:Context,uri:Uri):ByteArray? = runCatching {
            context.contentResolver.openFileDescriptor(uri,"r")?.use { pfd ->
                val r=MediaMetadataRetriever()
                try {
                    r.setDataSource(pfd.fileDescriptor)
                    r.embeddedPicture
                } finally { runCatching { r.release() } }
            }
        }.getOrNull()

        private fun readEmbeddedPicture(context:Context,uri:Uri):ByteArray? {
            val direct=MediaMetadataRetriever().let { r ->
                try {
                    r.setDataSource(context,uri)
                    r.embeddedPicture
                } catch (_:Exception) { null }
                finally { runCatching { r.release() } }
            }
            return direct ?: readEmbeddedPicturePfd(context,uri)
        }

        private fun decodeBoundedBytes(bytes:ByteArray,maxPx:Int):Bitmap? {
            val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
            BitmapFactory.decodeByteArray(bytes,0,bytes.size,bounds)
            if(bounds.outWidth<=0 || bounds.outHeight<=0) return null
            var sample=1
            while(maxOf(bounds.outWidth,bounds.outHeight)/sample>maxPx) sample*=2
            return BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize=sample })
        }

        private fun coverFile(context:Context,bytes:ByteArray):File {
            val dir=File(context.filesDir,"covers").apply { mkdirs() }
            val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
            return File(dir,"$hash.jpg")
        }

        private fun persistCoverBytes(context:Context,bytes:ByteArray,maxPx:Int=600):String? {
            val file=coverFile(context,bytes)
            if(!file.exists()) {
                val bmp=decodeBoundedBytes(bytes,maxPx) ?: return null
                try {
                    file.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG,90,it) }
                } finally { bmp.recycle() }
                file.parentFile?.listFiles()?.sortedByDescending { it.lastModified() }?.drop(MAX_COVERS)?.forEach { it.delete() }
            }
            return Uri.fromFile(file).toString()
        }

        fun decodeCoverUri(context:Context,artworkUri:String,maxPx:Int=720):Bitmap? = runCatching {
            val uri=Uri.parse(artworkUri)
            if(uri.scheme=="file") {
                val f=uri.path?.let(::File)?.takeIf { it.exists() } ?: return@runCatching null
                val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                BitmapFactory.decodeFile(f.absolutePath,bounds)
                if(bounds.outWidth<=0 || bounds.outHeight<=0) return@runCatching null
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>maxPx) sample*=2
                BitmapFactory.decodeFile(f.absolutePath,BitmapFactory.Options().apply { inSampleSize=sample })
            } else {
                val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
                context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
                if(bounds.outWidth<=0 || bounds.outHeight<=0) return@runCatching null
                var sample=1
                while(maxOf(bounds.outWidth,bounds.outHeight)/sample>maxPx) sample*=2
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it,null,BitmapFactory.Options().apply { inSampleSize=sample })
                }
            }
        }.getOrNull()

        fun loadOrExtractCoverBitmap(context:Context,songUri:String?,artworkUri:String?=null,maxPx:Int=720):Bitmap? {
            if(artworkUri!=null) decodeCoverUri(context,artworkUri,maxPx)?.let { return it }
            val uri=songUri?.let(Uri::parse) ?: return null
            val bytes=readEmbeddedPicture(context,uri)?.takeIf { it.size<=8_000_000 } ?: return null
            persistCoverBytes(context,bytes,600)
            return decodeBoundedBytes(bytes,maxPx)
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
