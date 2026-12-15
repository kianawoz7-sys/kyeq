package dev.kyeq.poc.core.player

import kotlinx.coroutines.flow.StateFlow

enum class PlaybackSource { INTERNAL_PLAYER, EXTERNAL_SESSION }
enum class RepeatMode { OFF, ALL, ONE }
/** OFF → ON (plain shuffle) → SMART (shuffle + songs recommended from the user's own library). */
enum class ShuffleMode { OFF, ON, SMART }

/** In-process switch shared by the controller and the playback service (single-process app). */
object SmartShuffleState {
    val enabled = kotlinx.coroutines.flow.MutableStateFlow(false)
}

/** Source metadata. Null means unknown; container extension is not a codec or bit-depth claim. */
data class LocalSong(
    val id: String, val uri: String, val fileName: String,
    val title: String? = null, val artist: String? = null, val album: String? = null,
    val albumArtist: String? = null, val durationMs: Long? = null, val trackNumber: Int? = null,
    val discNumber: Int? = null, val folder: String? = null, val mimeType: String? = null,
    val sampleRateHz: Int? = null, val bitDepth: Int? = null, val artworkUri: String? = null,
    val albumKey: String? = null,
    val genre: String? = null, val year: Int? = null,
    val bitrateKbps: Int? = null,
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

    fun folderSegments(folder: String?): List<String> =
        folder?.replace(" / ", "/")?.split('/')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()

    fun folderChildren(songs: List<LocalSong>, currentPrefix: String?): Pair<List<FolderEntry>, List<LocalSong>> {
        val withSegments = songs.map { it to folderSegments(it.folder) }
        val nonEmpty = withSegments.mapNotNull { (_, segs) -> segs.takeIf { it.isNotEmpty() } }
        val base: List<String> = if (currentPrefix != null) {
            folderSegments(currentPrefix)
        } else if (nonEmpty.isEmpty()) {
            emptyList()
        } else {
            val minLen = nonEmpty.minOf { it.size }
            var commonLen = 0
            while (commonLen < minLen && nonEmpty.all { it[commonLen] == nonEmpty.first()[commonLen] }) {
                commonLen++
            }
            val common = nonEmpty.first().take(commonLen)
            if (common.isNotEmpty() && nonEmpty.none { it.size > common.size }) common.dropLast(1) else common
        }
        val directSongs = withSegments
            .filter { (_, segs) -> if (base.isEmpty()) segs.isEmpty() else segs == base }
            .map { it.first }
            .sortedBy { it.displayTitle.lowercase() }
        val childGroups = linkedMapOf<String, MutableList<Pair<LocalSong, List<String>>>>()
        for ((song, segs) in withSegments) {
            if (segs.size > base.size && segs.take(base.size) == base) {
                childGroups.getOrPut(segs[base.size]) { mutableListOf() }.add(song to segs)
            }
        }
        val folders = childGroups.map { (name, items) ->
            val childPrefix = (base + name).joinToString("/")
            val nestedFolders = items.mapNotNull { (_, segs) ->
                if (segs.size > base.size + 1) segs.drop(base.size + 1).joinToString("/") else null
            }.distinct().size
            FolderEntry(
                path = childPrefix,
                name = name,
                songCount = items.size,
                subfolderCount = nestedFolders,
                coverUri = items.firstNotNullOfOrNull { it.first.artworkUri },
            )
        }.sortedBy { it.name.lowercase() }
        return folders to directSongs
    }

    fun genres(songs: List<LocalSong>): List<LibraryGroup> =
        songs.filter { !it.genre.isNullOrBlank() }
            .groupBy { it.genre!!.trim() }
            .map { (name, items) -> LibraryGroup("genre:$name", name, items.sortedBy { it.displayTitle.lowercase() }) }
            .sortedWith(compareByDescending<LibraryGroup> { it.songs.size }.thenBy { it.label.lowercase() })

    fun releases(songs: List<LocalSong>): List<LibraryGroup> =
        songs.filter { it.year != null }
            .groupBy { it.year!! }
            .map { (year, items) -> LibraryGroup("year:$year", year.toString(), items.sortedBy { it.displayTitle.lowercase() }) }
            .sortedByDescending { it.label.toIntOrNull() ?: 0 }
}

data class FolderEntry(
    val path: String,
    val name: String,
    val songCount: Int,
    val subfolderCount: Int,
    val coverUri: String?,
)

data class LocalPlaylist(val id: Long, val name: String, val songIds: List<String>, val coverUri: String? = null)

data class PlaybackStatsState(
    val totalPlayTimeMs: Long = 0L,
    val totalPlays: Int = 0,
    val playCounts: Map<String, Int> = emptyMap(),
    val recentSongIds: List<String> = emptyList(),
    val favoriteIds: Set<String> = emptySet(),
    val playlists: List<LocalPlaylist> = emptyList(),
)

data class LibraryState(val songs: List<LocalSong> = emptyList(), val scanning: Boolean = false,
    val error: String? = null,val folders:List<MusicFolderState> = emptyList(),val loaded:Boolean=false,
    val cacheLoadMs:Long?=null,val startedScans:Int=0,val totalSizeBytes:Long=0L)
data class PlayerSnapshot(
    val connected: Boolean = false, val ready: Boolean = false,
    val queue: List<LocalSong> = emptyList(), val index: Int = -1,
    val playing: Boolean = false, val buffering: Boolean = false,
    val positionMs: Long = 0, val positionUpdatedAtMs: Long = 0L, val durationMs: Long? = null,
    val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.OFF,
    val canPlayPause: Boolean = false, val canPrevious: Boolean = false,
    val canNext: Boolean = false, val canSeek: Boolean = false,
    val error: String? = null,
    val smartShuffle: Boolean = false,
    /** Songs Smart Shuffle added to the queue (shown with a "Rekomendasi" badge). */
    val recommendedIds: Set<String> = emptySet(),
) {
    val current: LocalSong? get() = queue.getOrNull(index)
    val shuffleMode: ShuffleMode get() = when {
        !shuffle -> ShuffleMode.OFF
        smartShuffle -> ShuffleMode.SMART
        else -> ShuffleMode.ON
    }
}

/** [originalOrder]: media ids in the pre-shuffle order, so turning shuffle off restores it even after a restart. */
data class SavedPlayback(val queue: List<LocalSong> = emptyList(), val index: Int = 0,
    val positionMs: Long = 0, val shuffle: Boolean = false, val repeat: RepeatMode = RepeatMode.OFF,
    val originalOrder: List<String> = emptyList(),
    val smartShuffle: Boolean = false, val recommendedIds: List<String> = emptyList())

/** No playback handle or third-party media token lives in presentation state. */
interface PlayerController {
    val state: StateFlow<PlayerSnapshot>
    val source: StateFlow<PlaybackSource>
    fun connect()
    fun play(songs: List<LocalSong>, index: Int)
    fun command(command: String)
    fun seek(positionMs: Long)
    fun enqueue(song: LocalSong)
    /** Plays right after the current song; several Play Next picks keep the order they were added in. */
    fun playNext(song: LocalSong)
    fun remove(index: Int)
    fun playQueueIndex(index: Int)
    fun shuffle(enabled: Boolean)
    fun shuffleMode(mode: ShuffleMode)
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
