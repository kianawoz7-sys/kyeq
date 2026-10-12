package dev.kyeq.poc.core.player

import kotlinx.coroutines.flow.StateFlow

enum class PlaybackSource { INTERNAL_PLAYER, EXTERNAL_SESSION }
enum class RepeatMode { OFF, ALL, ONE }

/** Source metadata. Null means unknown; container extension is not a codec or bit-depth claim. */
data class LocalSong(
    val id: String, val uri: String, val fileName: String,
    val title: String? = null, val artist: String? = null, val album: String? = null,
    val albumArtist: String? = null, val durationMs: Long? = null, val trackNumber: Int? = null,
    val discNumber: Int? = null, val folder: String? = null, val mimeType: String? = null,
    val sampleRateHz: Int? = null, val bitDepth: Int? = null, val artworkUri: String? = null,
    val albumKey: String? = null,
) {
    val displayTitle: String get() = title ?: fileName
    val formatLabel: String? get() = when (mimeType) {
        "audio/flac" -> "FLAC"
        "audio/mpeg" -> "MP3"
        "audio/alac" -> "ALAC"
        "audio/aac", "audio/mp4a-latm" -> "AAC"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/wav", "audio/x-wav" -> "WAV"
        else -> fileName.substringAfterLast('.', "").uppercase().takeIf { it.isNotBlank() }
    }
}

object SourceMetadata {
    /** Android's extractor may expose decoded FLAC PCM. Raw PCM does not identify a WAV source. */
    fun codecMime(extractorMime:String?,sourceMime:String?):String? =
        if(extractorMime=="audio/raw") sourceMime else extractorMime ?: sourceMime
}

enum class LibrarySection { SONGS, ALBUMS, ARTISTS, FOLDERS }
data class LibraryGroup(val id: String, val label: String, val songs: List<LocalSong>)
object LibraryMapping {
    fun clean(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() && it != "<unknown>" }
    fun track(encoded: Int?): Pair<Int?, Int?> = when {
        encoded == null || encoded <= 0 -> null to null
        encoded >= 1000 -> (encoded % 1000).takeIf { it > 0 } to (encoded / 1000)
        else -> encoded to null
    }
    fun groups(songs: List<LocalSong>, section: LibrarySection): List<LibraryGroup> {
        fun key(s: LocalSong) = when (section) {
            LibrarySection.ALBUMS -> s.albumKey ?: ((s.album ?: "") + "\u0000" + (s.albumArtist ?: s.artist ?: ""))
            LibrarySection.ARTISTS -> s.artist ?: ""
            LibrarySection.FOLDERS -> s.folder ?: ""
            LibrarySection.SONGS -> s.id
        }
        return songs.groupBy(::key).map { (id, values) ->
            val first = values.first()
            val label = when (section) {
                LibrarySection.ALBUMS -> first.album ?: "Album unavailable"
                LibrarySection.ARTISTS -> first.artist ?: "Artist unavailable"
                LibrarySection.FOLDERS -> first.folder ?: "Folder unavailable"
                LibrarySection.SONGS -> first.displayTitle
            }
            LibraryGroup(id, label, values.sortedWith(compareBy<LocalSong> { it.discNumber ?: 0 }
                .thenBy { it.trackNumber ?: Int.MAX_VALUE }.thenBy { it.displayTitle.lowercase() }))
        }.sortedBy { it.label.lowercase() }
    }
}

data class LibraryState(val songs: List<LocalSong> = emptyList(), val scanning: Boolean = false,
    val error: String? = null,val folders:List<MusicFolderState> = emptyList(),val loaded:Boolean=false,
    val cacheLoadMs:Long?=null,val startedScans:Int=0)
data class PlayerSnapshot(
    val connected: Boolean = false, val ready: Boolean = false,
    val queue: List<LocalSong> = emptyList(), val index: Int = -1,
    val playing: Boolean = false, val buffering: Boolean = false,
    val positionMs: Long = 0, val durationMs: Long? = null,
    val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.OFF,
    val canPlayPause: Boolean = false, val canPrevious: Boolean = false,
    val canNext: Boolean = false, val canSeek: Boolean = false,
    val error: String? = null,
) { val current: LocalSong? get() = queue.getOrNull(index) }

data class SavedPlayback(val queue: List<LocalSong> = emptyList(), val index: Int = 0,
    val positionMs: Long = 0, val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.OFF)

/** No playback handle or third-party media token lives in presentation state. */
interface PlayerController {
    val state: StateFlow<PlayerSnapshot>
    val source: StateFlow<PlaybackSource>
    fun connect()
    fun play(songs: List<LocalSong>, index: Int)
    fun command(command: String)
    fun seek(positionMs: Long)
    fun enqueue(song: LocalSong)
    fun remove(index: Int)
    fun playQueueIndex(index: Int)
    fun shuffle(enabled: Boolean)
    fun repeat(mode: RepeatMode)
    fun selectSource(source: PlaybackSource)
}

/** Queue rules independent from the decoder; Media3 owns actual shuffle traversal. */
object QueueRules {
    fun validate(songs: List<LocalSong>, index: Int): Boolean = songs.isNotEmpty() && songs.size <= 1000 &&
        index in songs.indices && songs.all { it.uri.startsWith("content://") || it.uri.startsWith("file://") }
    fun restored(saved: SavedPlayback): SavedPlayback = if (saved.queue.isEmpty()) SavedPlayback()
        else saved.copy(index = saved.index.coerceIn(saved.queue.indices), positionMs = saved.positionMs.coerceAtLeast(0))
}
object SourcePolicy {
    fun select(requested: PlaybackSource, internalPlaying: Boolean): Pair<PlaybackSource, Boolean> =
        requested to (requested == PlaybackSource.EXTERNAL_SESSION && internalPlaying)
    fun onLocalPlayback() = PlaybackSource.INTERNAL_PLAYER
}
