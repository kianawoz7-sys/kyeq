package dev.kyeq.poc.core.player

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import java.io.*
import java.util.Base64
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Bounded versioned queue payload, no artwork blobs or player session IDs. */
object PlaybackCodec {
    fun encode(saved: SavedPlayback): String {
        require(saved.queue.size <= 1000)
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(5); out.writeInt(saved.index); out.writeLong(saved.positionMs)
            out.writeBoolean(saved.shuffle); out.writeUTF(saved.repeat.name); out.writeInt(saved.queue.size)
            saved.queue.forEach { s ->
                listOf(s.id,s.uri,s.fileName,s.title,s.artist,s.album,s.albumArtist,s.folder,s.mimeType,s.artworkUri,s.albumKey)
                    .forEach { out.writeBoolean(it != null); if(it != null) { require(it.length<=8000); out.writeUTF(it) } }
                out.writeLong(s.durationMs ?: -1); out.writeInt(s.trackNumber ?: -1); out.writeInt(s.discNumber ?: -1)
                out.writeInt(s.sampleRateHz ?: -1); out.writeInt(s.bitDepth ?: -1); out.writeInt(s.bitrateKbps ?: -1)
            }
            val order = saved.originalOrder.take(1000).filter { it.length <= 8000 }
            out.writeInt(order.size); order.forEach { out.writeUTF(it) }
            out.writeBoolean(saved.smartShuffle)
            val recs = saved.recommendedIds.take(1000).filter { it.length <= 8000 }
            out.writeInt(recs.size); recs.forEach { out.writeUTF(it) }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray()).also { require(it.length<=4_000_000) }
    }
    fun decode(value: String?): SavedPlayback {
        if (value == null) return SavedPlayback()
        require(value.length <= 4_000_000)
        return DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(value))).use { input ->
            val version=input.readInt(); require(version in 1..5)
            val index=input.readInt(); val position=input.readLong(); val shuffle=input.readBoolean()
            val repeat=RepeatMode.valueOf(input.readUTF()); val count=input.readInt(); require(count in 0..1000)
            val songs=List(count) {
                val fields=List(if(version==1)10 else 11) { if(input.readBoolean()) input.readUTF() else null }
                val duration=input.readLong().takeIf { it > 0 }; val track=input.readInt().takeIf { it > 0 }
                val disc=input.readInt().takeIf { it > 0 }; val rate=input.readInt().takeIf { it > 0 }
                val bits=input.readInt().takeIf { it > 0 }
                val bitrate=if(version>=3) input.readInt().takeIf { it > 0 } else null
                LocalSong(requireNotNull(fields[0]),requireNotNull(fields[1]),requireNotNull(fields[2]),
                    fields[3],fields[4],fields[5],fields[6],duration,track,disc,fields[7],fields[8],rate,bits,fields[9],fields.getOrNull(10),bitrateKbps=bitrate)
            }
            val order=if(version>=4) {
                val n=input.readInt(); require(n in 0..1000); List(n) { input.readUTF() }
            } else emptyList()
            val smart=version>=5 && input.readBoolean()
            val recs=if(version>=5) {
                val n=input.readInt(); require(n in 0..1000); List(n) { input.readUTF() }
            } else emptyList()
            require(songs.isEmpty() || QueueRules.validate(songs, index.coerceIn(songs.indices)))
            require(input.available() == 0)
            QueueRules.restored(SavedPlayback(songs,index,position,shuffle,repeat,order,smart,recs))
        }
    }
}

private val Context.playerDataStore by preferencesDataStore("kyeq_local_player")
class PlaybackPersistence(context: Context) {
    private val store=context.applicationContext.playerDataStore
    private val queueKey=stringPreferencesKey("queue_v1")
    private val sourceKey=stringPreferencesKey("source_v1")
    private val importsKey=stringPreferencesKey("imports_v1")
    suspend fun imports(): List<LocalSong> = PlaybackCodec.decode(store.data.first()[importsKey]).queue
    suspend fun imports(songs: List<LocalSong>) { store.edit { it[importsKey]=PlaybackCodec.encode(SavedPlayback(songs)) } }
    suspend fun load(): SavedPlayback = PlaybackCodec.decode(store.data.first()[queueKey])
    suspend fun save(saved: SavedPlayback) { store.edit { it[queueKey]=PlaybackCodec.encode(saved) } }
    suspend fun source(): PlaybackSource = store.data.first()[sourceKey]?.let {
        PlaybackSource.entries.firstOrNull { s -> s.name == it }
    } ?: PlaybackSource.INTERNAL_PLAYER
    suspend fun source(source: PlaybackSource) { store.edit { it[sourceKey]=source.name } }
}
