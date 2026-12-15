package dev.kyeq.poc.core.player

import java.io.*
import java.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

data class MusicFolder(val id:String,val treeUri:String,val name:String,val path:String,val scanSubfolders:Boolean=true)
enum class FolderScanState { WAITING, SCANNING, READY, ERROR }
data class MusicFolderState(val folder:MusicFolder,val trackCount:Int=0,val scanState:FolderScanState=FolderScanState.WAITING,
    val error:String?=null,val lastScanMs:Long?=null,val lastScan:ScanStatistics?=null)
data class FolderDocument(val id:String,val name:String,val mime:String?,val directory:Boolean=false,val virtual:Boolean=false,
    val size:Long?=null,val lastModifiedMs:Long?=null)

/** Unknown timestamps/sizes cannot establish that bytes are unchanged. No stream is opened for this comparison. */
data class FileSignature(val documentId:String,val name:String,val mime:String?,val size:Long?,val lastModifiedMs:Long?) {
    fun unchanged(other:FileSignature):Boolean = size!=null && size>=0 && lastModifiedMs!=null && lastModifiedMs>0 && this==other
    companion object {fun of(file:FolderDocument)=FileSignature(file.id,file.name,file.mime,file.size,file.lastModifiedMs)}
}
/** Null song caches a rejected audio candidate, without pretending it is a library track. */
data class IndexedAudioFile(val signature:FileSignature,val song:LocalSong?)
data class ScanStatistics(val elapsedMs:Long=0,val directoryQueries:Int=0,val candidates:Int=0,val probedFiles:Int=0,
    val reusedFiles:Int=0,val newFiles:Int=0,val changedFiles:Int=0,val removedFiles:Int=0)
data class FolderScanResult(val songs:List<LocalSong>,val errors:List<String> = emptyList(),
    val files:List<IndexedAudioFile> = emptyList(),val statistics:ScanStatistics=ScanStatistics())

/** Opaque provider IDs, not display metadata. The same document in overlapping trees has one key. */
object SafIdentity {
    fun key(authority:String,documentId:String) = "saf:${authority.length}:$authority:$documentId"
    fun path(authority:String,documentId:String,name:String):String {
        if(authority=="com.android.externalstorage.documents" && ':' in documentId) {
            val volume=documentId.substringBefore(':')
            val relative=documentId.substringAfter(':').trim('/')
            val label=if(volume=="primary") "Internal storage" else "Storage $volume"
            return if(relative.isEmpty())label else "$label / $relative"
        }
        return "$name · $authority"
    }
}

object AudioFilePolicy {
    val audioMimes=setOf("audio/mpeg","audio/mp3","audio/flac","audio/x-flac","audio/wav","audio/x-wav",
        "audio/wave","audio/vnd.wave","audio/aac","audio/mp4","audio/x-m4a","audio/mp4a-latm",
        "audio/alac","audio/ogg","audio/vorbis","audio/opus","application/ogg")
    private val extensions=setOf("mp3","flac","wav","wave","m4a","mp4","alac","aac","ogg","oga","opus")
    fun ignored(name:String):Boolean = name.startsWith('.') || name.lowercase() in
        setOf("system volume information","\$recycle.bin","lost+found")
    fun candidate(name:String,mime:String?):Boolean {
        val type=mime?.lowercase()?.substringBefore(';')
        if(type?.startsWith("image/")==true || type?.startsWith("text/")==true) return false
        return type in audioMimes || name.substringAfterLast('.',"").lowercase() in extensions
    }
    fun supportedStream(mime:String?):Boolean = mime in audioMimes || mime=="audio/raw"
}

/** Selects the best album cover image file sitting inside the same folder (UAPP / Poweramp convention). */
object FolderCoverPolicy {
    private val IMAGE_EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp")
    private val EXACT_PRIORITY = listOf(
        "cover", "folder", "front", "album", "albumart", "albumartsmall", "jacket", "booklet", "artwork",
    )
    private val CONTAINS_PRIORITY = listOf("cover", "front", "folder", "jacket", "album", "art")

    fun isImageCandidate(name: String, mime: String?): Boolean {
        if (AudioFilePolicy.ignored(name)) return false
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext in IMAGE_EXTENSIONS) return true
        val type = mime?.lowercase()?.substringBefore(';') ?: return false
        return type.startsWith("image/") && !type.contains("svg") && !type.contains("gif")
    }

    fun pickCover(children: List<FolderDocument>): FolderDocument? {
        val candidates = children.filter { !it.directory && !it.virtual && isImageCandidate(it.name, it.mime) }
        if (candidates.isEmpty()) return null
        return candidates.minWithOrNull(
            compareBy<FolderDocument>(
                { priorityScore(it.name) },
                { -(it.size ?: 0L) },
                { it.name.lowercase() },
            )
        )
    }

    private fun priorityScore(name: String): Int {
        val stem = name.substringBeforeLast('.').lowercase().trim()
        val exactIdx = EXACT_PRIORITY.indexOf(stem)
        if (exactIdx >= 0) return exactIdx
        val containsIdx = CONTAINS_PRIORITY.indexOfFirst { stem.contains(it) }
        if (containsIdx >= 0) return 20 + containsIdx
        return 50
    }
}

/** Android queries/probing are an adapter; traversal rules are exercised with provider fixtures. */
interface FolderDocumentReader {
    suspend fun root(folder:MusicFolder):FolderDocument
    suspend fun children(folder:MusicFolder,directory:FolderDocument):List<FolderDocument>
    suspend fun audio(folder:MusicFolder,file:FolderDocument,parent:FolderDocument):LocalSong?
    /** Resolve a displayable cover image URI for an image file in the same folder, or null if unsupported. */
    fun coverUri(folder:MusicFolder,imageFile:FolderDocument):String? = null
    /** Refresh URI/path using query data only; cached metadata and artwork remain untouched. */
    fun rebind(folder:MusicFolder,file:FolderDocument,parent:FolderDocument,song:LocalSong):LocalSong=song
}
class MusicFolderScanner(private val reader:FolderDocumentReader) {
    suspend fun scan(folder:MusicFolder,cached:List<IndexedAudioFile> = emptyList(),onProgress:(Int)->Unit={}):FolderScanResult {
        val started=System.nanoTime()
        val previous=cached.associateBy {it.signature.documentId}
        val root=reader.root(folder)
        require(root.directory) { "The selected source is not a folder." }
        val pending=ArrayDeque<FolderDocument>().apply {add(root)}
        val visitedDirectories=mutableSetOf<String>(); val visitedFiles=mutableSetOf<String>()
        val files=linkedMapOf<String,IndexedAudioFile>(); val errors=mutableListOf<String>()
        var queries=0;var probes=0;var reused=0;var added=0;var changed=0;var indexedCount=0;var incomplete=false
        while(pending.isNotEmpty()) {
            currentCoroutineContext().ensureActive()
            val directory=pending.removeFirst()
            if(!visitedDirectories.add(directory.id))continue
            val children=try {queries++;reader.children(folder,directory)} catch(e:Exception) {
                if(e is CancellationException)throw e
                errors+="Couldn't read ${directory.name}.";incomplete=true;continue
            }
            val folderCoverUri = FolderCoverPolicy.pickCover(children)?.let { reader.coverUri(folder, it) }
            val directoryFileIds = mutableListOf<String>()
            for(file in children) {
                currentCoroutineContext().ensureActive()
                if(AudioFilePolicy.ignored(file.name)||file.virtual)continue
                if(file.directory) {
                    if(folder.scanSubfolders)pending.add(file)
                } else if(visitedFiles.add(file.id)&&AudioFilePolicy.candidate(file.name,file.mime)) {
                    val signature=FileSignature.of(file);val old=previous[file.id]
                    try {
                        if(old!=null && old.signature.unchanged(signature)) {
                            reused++
                            files[file.id]=old.copy(song=old.song?.let {reader.rebind(folder,file,directory,it)})
                        } else {
                            probes++;if(old==null)added++ else changed++
                            files[file.id]=IndexedAudioFile(signature,reader.audio(folder,file,directory))
                        }
                        directoryFileIds += file.id
                    } catch(e:Exception) {
                        if(e is CancellationException)throw e
                        errors+="Couldn't read ${file.name}."
                        // Keep the previous signature so this failed probe is retried, not cached as unchanged.
                        if(old!=null) {
                            files[file.id]=old
                            directoryFileIds += file.id
                        }
                    }
                    if(files[file.id]?.song!=null)indexedCount++
                    if(visitedFiles.size%10==0)onProgress(indexedCount)
                }
            }
            if (directoryFileIds.isNotEmpty()) {
                applyDirectoryCoverFallback(files, directoryFileIds, folderCoverUri)
            }
        }
        // A failed directory query is not evidence that its files were deleted.
        if(incomplete)previous.forEach {(id,entry)->files.putIfAbsent(id,entry)}
        val songs=files.values.mapNotNull {it.song}.distinctBy {it.id}
        onProgress(songs.size)
        return FolderScanResult(songs,errors.distinct(),files.values.toList(),ScanStatistics(
            elapsedMs=(System.nanoTime()-started)/1_000_000,directoryQueries=queries,candidates=probes+reused,
            probedFiles=probes,reusedFiles=reused,newFiles=added,changedFiles=changed,
            removedFiles=previous.count {(id,entry)->entry.song!=null && files[id]?.song==null}))
    }

    private fun applyDirectoryCoverFallback(
        files: MutableMap<String, IndexedAudioFile>,
        directoryFileIds: List<String>,
        folderCoverUri: String?,
    ) {
        val byAlbumCover = mutableMapOf<String, String>()
        val distinctSiblingCovers = linkedSetOf<String>()
        if (folderCoverUri == null) {
            for (id in directoryFileIds) {
                val song = files[id]?.song ?: continue
                val art = song.artworkUri ?: continue
                distinctSiblingCovers += art
                val albumKey = song.album?.trim()?.lowercase().orEmpty()
                if (albumKey.isNotEmpty()) byAlbumCover.putIfAbsent(albumKey, art)
            }
        }
        val singleSiblingCover = distinctSiblingCovers.singleOrNull()
        for (id in directoryFileIds) {
            val entry = files[id] ?: continue
            val song = entry.song ?: continue
            if (song.artworkUri != null) continue
            val resolved = folderCoverUri
                ?: song.album?.trim()?.lowercase()?.let { byAlbumCover[it] }
                ?: singleSiblingCover
            if (resolved != null) {
                files[id] = entry.copy(song = song.copy(artworkUri = resolved))
            }
        }
    }
}

/** Accessed only by the repository actor. A root stays reserved from enqueue until completion/cancellation. */
internal class RootScanQueue {
    private val pending=linkedSetOf<String>()
    var active:String?=null
        private set
    fun offer(id:String):Boolean = id!=active && pending.add(id)
    fun next():String? {
        check(active==null)
        return pending.firstOrNull()?.also {pending.remove(it);active=it}
    }
    fun finish(id:String) {if(active==id)active=null}
    fun cancel(id:String) {pending.remove(id);finish(id)}
    val busy:Boolean get()=active!=null || pending.isNotEmpty()
}
object ScopedLibrary {
    fun merge(sources:Map<String,List<LocalSong>>,imports:List<LocalSong>):List<LocalSong> =
        (sources.values.flatten()+imports).distinctBy {it.id}.sortedBy {it.displayTitle.lowercase()}
}

/** Folder configuration has its own payload; existing queue codec/storage remains unchanged. */
object MusicFolderCodec {
    fun encode(folders:List<MusicFolder>):String {
        require(folders.size<=64)
        val bytes=ByteArrayOutputStream()
        DataOutputStream(bytes).use {out ->
            out.writeInt(1);out.writeInt(folders.size)
            folders.forEach {folder ->
                listOf(folder.id,folder.treeUri,folder.name,folder.path).forEach {require(it.length<=8000);out.writeUTF(it)}
                out.writeBoolean(folder.scanSubfolders)
            }
        }
        return Base64.getEncoder().encodeToString(bytes.toByteArray()).also {require(it.length<=3_000_000)}
    }
    fun decode(value:String?):List<MusicFolder> {
        if(value==null)return emptyList()
        require(value.length<=3_000_000)
        return DataInputStream(ByteArrayInputStream(Base64.getDecoder().decode(value))).use {input ->
            require(input.readInt()==1)
            val count=input.readInt();require(count in 0..64)
            List(count) {MusicFolder(input.readUTF(),input.readUTF().also {require(it.startsWith("content://"))},
                input.readUTF(),input.readUTF(),input.readBoolean())}.also {
                require(input.available()==0);require(it.distinctBy {f->f.id}.size==it.size)
            }
        }
    }
}
