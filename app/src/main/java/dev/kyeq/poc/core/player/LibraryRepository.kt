package dev.kyeq.poc.core.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*

interface LibraryRepository {
    val state:StateFlow<LibraryState>
    val stats:StateFlow<PlaybackStatsState>
    /** Explicit user refresh, never called from presentation lifecycle. */
    fun scan()
    suspend fun addFolder(treeUri:String)
    suspend fun removeFolder(id:String)
    suspend fun rescanFolder(id:String)
    suspend fun scanSubfolders(id:String,enabled:Boolean)
    suspend fun importFiles(uris:List<String>)
    suspend fun details(song:LocalSong):LocalSong
    suspend fun recordPlay(songId:String) {}
    suspend fun addPlayTime(songId:String,deltaMs:Long) {}
    suspend fun toggleFavorite(songId:String) {}
    suspend fun createPlaylist(name:String):Long = -1L
    suspend fun deletePlaylist(id:Long) {}
    suspend fun renamePlaylist(id:Long,name:String) {}
    suspend fun updatePlaylistCover(id:Long,coverUri:String?) {}
    suspend fun addToPlaylist(playlistId:Long,songId:String) {}
    suspend fun removeFromPlaylist(playlistId:Long,songId:String) {}
}

/** Cache-first library. One actor owns registry/index mutations; one worker probes a reserved root. */
class AndroidLibraryRepository(context:Context,private val scope:CoroutineScope,
    private val persistence:PlaybackPersistence):LibraryRepository {
    private val context=context.applicationContext
    private val store=MusicFolderStore(this.context)
    private val indexStore=LibraryIndexStore(this.context)
    private val metadata=AudioMetadataReader(this.context)
    private val reader=SafFolderReader(this.context,metadata)
    private val scanner=MusicFolderScanner(reader)
    private val mutable=MutableStateFlow(LibraryState())
    override val state=mutable.asStateFlow()
    private val mutableStats=MutableStateFlow(PlaybackStatsState())
    override val stats=mutableStats.asStateFlow()
    private data class Command(val action:suspend ()->Unit,val reply:CompletableDeferred<Unit>?=null)
    private data class Scan(val token:Long,val folder:MusicFolder,val previous:CachedFolderIndex?)
    private val commands=Channel<Command>(Channel.UNLIMITED)
    private val scans=RootScanQueue()
    private var scanJob:Job?=null
    private var active:Scan?=null
    private var nextToken=0L
    private var folders=emptyList<MusicFolder>()
    private val indexed=linkedMapOf<String,CachedFolderIndex>()
    private var imports=emptyList<LocalSong>()

    init {
        scope.launch(Dispatchers.IO) {
            var loaded=false
            suspend fun load() {
                val started=System.nanoTime()
                val configured=store.load()
                val cached=indexStore.load(configured.map {it.id}.toSet())
                val imported=persistence.imports()
                val loadedStats=runCatching { indexStore.loadStats() }.getOrDefault(PlaybackStatsState())
                folders=configured;indexed.clear();indexed.putAll(cached);imports=imported
                mutableStats.value=loadedStats
                mutable.update {it.copy(songs=mergedSongs(),folders=folders.map {folder ->
                    val saved=cached[folder.id]
                    MusicFolderState(folder,trackCount=saved?.songs?.size ?: 0,
                        scanState=when {
                            saved?.error!=null->FolderScanState.ERROR
                            saved?.lastScanMs!=null && saved.recursive==folder.scanSubfolders->FolderScanState.READY
                            else->FolderScanState.WAITING
                        },error=saved?.error,lastScanMs=saved?.lastScanMs)
                },loaded=true,scanning=false,error=null,cacheLoadMs=(System.nanoTime()-started)/1_000_000,
                    totalSizeBytes=computedSizeBytes())}
                loaded=true
            }
            try {load()} catch(e:Exception) {
                if(e is CancellationException)throw e
                mutable.update {it.copy(error="Couldn't load the cached library. Retry before editing folders.")}
            }
            // No scan is scheduled by construction, collection, resume or ViewModel recreation.
            for(command in commands) {
                try {
                    if(!loaded)load()
                    command.action()
                    command.reply?.complete(Unit)
                } catch(e:Exception) {
                    if(e is CancellationException)throw e
                    mutable.update {it.copy(error=e.message ?: "Couldn't update music sources.")}
                    command.reply?.completeExceptionally(e)
                    if(active==null)startNext()
                }
            }
        }
    }
    private suspend fun request(action:suspend ()->Unit) {
        val reply=CompletableDeferred<Unit>()
        commands.send(Command(action,reply));reply.await()
    }
    override fun scan() {
        commands.trySend(Command(action={
            // Imports already contain persisted metadata. Refresh their registry without reopening audio.
            imports=persistence.imports();publishSongs();enqueue(folders.map {it.id})
        }))
    }
    override suspend fun addFolder(treeUri:String)=request {
        val folder=reader.selection(treeUri)
        val previous=folders.firstOrNull {it.id==folder.id}
        val added=folder.copy(scanSubfolders=previous?.scanSubfolders ?: true)
        val updated=folders.filterNot {it.id==added.id}+added
        require(updated.size<=64) {"Up to 64 music folders can be selected."}
        store.save(updated);folders=updated
        publishRegistry();enqueue(listOf(added.id))
    }
    override suspend fun removeFolder(id:String)=request {
        cancelRoot(id)
        val updated=folders.filterNot {it.id==id}
        store.save(updated);folders=updated
        indexStore.remove(id);indexed.remove(id)
        // Read grants, actual files and existing playback queues are deliberately preserved.
        publishRegistry();publishSongs();startNext()
    }
    override suspend fun rescanFolder(id:String)=request {
        require(folders.any {it.id==id}) {"This folder is no longer configured."}
        enqueue(listOf(id))
    }
    override suspend fun scanSubfolders(id:String,enabled:Boolean)=request {
        require(folders.any {it.id==id}) {"This folder is no longer configured."}
        if(folders.first {it.id==id}.scanSubfolders!=enabled) {
            cancelRoot(id)
            val updated=folders.map {if(it.id==id)it.copy(scanSubfolders=enabled) else it}
            store.save(updated);folders=updated
            // Retain reusable signatures; the new traversal determines which entries remain in scope.
            publishRegistry();enqueue(listOf(id))
        }
    }
    override suspend fun importFiles(uris:List<String>)=request {
        val added=uris.distinct().map {value ->
            context.contentResolver.takePersistableUriPermission(Uri.parse(value),Intent.FLAG_GRANT_READ_URI_PERMISSION)
            reader.imported(value) ?: error("A selected file is not a supported audio file.")
        }
        val updated=(persistence.imports().filterNot {old->added.any {it.id==old.id}}+added).distinctBy {it.id}
        require(updated.size<=1000) {"Up to 1,000 individual imports are supported. Use music folders for larger libraries."}
        persistence.imports(updated);imports=updated;publishSongs()
    }
    override suspend fun details(song:LocalSong)=metadata.details(song)
    override suspend fun recordPlay(songId:String) { indexStore.recordPlay(songId); mutableStats.value=indexStore.loadStats() }
    override suspend fun addPlayTime(songId:String,deltaMs:Long) { indexStore.addPlayTime(songId,deltaMs); mutableStats.value=indexStore.loadStats() }
    override suspend fun toggleFavorite(songId:String) { indexStore.toggleFavorite(songId); mutableStats.value=indexStore.loadStats() }
    override suspend fun createPlaylist(name:String):Long { val id=indexStore.createPlaylist(name); mutableStats.value=indexStore.loadStats(); return id }
    override suspend fun deletePlaylist(id:Long) { indexStore.deletePlaylist(id); mutableStats.value=indexStore.loadStats() }
    override suspend fun renamePlaylist(id:Long,name:String) { indexStore.renamePlaylist(id,name); mutableStats.value=indexStore.loadStats() }
    override suspend fun updatePlaylistCover(id:Long,coverUri:String?) { indexStore.updatePlaylistCover(id,coverUri); mutableStats.value=indexStore.loadStats() }
    override suspend fun addToPlaylist(playlistId:Long,songId:String) { indexStore.addToPlaylist(playlistId,songId); mutableStats.value=indexStore.loadStats() }
    override suspend fun removeFromPlaylist(playlistId:Long,songId:String) { indexStore.removeFromPlaylist(playlistId,songId); mutableStats.value=indexStore.loadStats() }
    private fun computedSizeBytes():Long =
        indexed.values.flatMap { it.files }.filter { it.song!=null }.distinctBy { it.song!!.id }.sumOf { it.signature.size ?: 0L }
    private fun mergedSongs()=ScopedLibrary.merge(indexed.mapValues {it.value.songs},imports)
    private fun publishSongs() {mutable.update {it.copy(songs=mergedSongs(),totalSizeBytes=computedSizeBytes())}}
    private fun publishRegistry() {
        mutable.update {state -> state.copy(folders=folders.map {folder ->
            state.folders.firstOrNull {it.folder.id==folder.id}?.copy(folder=folder) ?: MusicFolderState(folder)
        },error=null)}
    }
    private fun updateFolder(id:String,transform:(MusicFolderState)->MusicFolderState) {
        mutable.update {state -> state.copy(folders=state.folders.map {if(it.folder.id==id)transform(it) else it})}
    }
    private fun enqueue(ids:List<String>) {
        ids.filter {id->folders.any {it.id==id}}.forEach {scans.offer(it)}
        startNext()
    }
    private suspend fun cancelRoot(id:String) {
        scans.cancel(id)
        if(active?.folder?.id==id) {
            active=null
            scanJob?.cancelAndJoin();scanJob=null
            updateFolder(id) {it.copy(scanState=if(it.lastScanMs!=null)FolderScanState.READY else FolderScanState.WAITING)}
        }
    }
    private fun startNext() {
        if(active!=null)return
        val id=scans.next()
        val folder=folders.firstOrNull {it.id==id}
        if(id==null) {mutable.update {it.copy(scanning=false)};return}
        if(folder==null) {scans.finish(id);startNext();return}
        val scan=Scan(++nextToken,folder,indexed[id]);active=scan
        updateFolder(id) {it.copy(scanState=FolderScanState.SCANNING,error=null)}
        mutable.update {it.copy(scanning=true,error=null,startedScans=it.startedScans+1)}
        scanJob=scope.launch(Dispatchers.IO) {
            try {
                val result=scanner.scan(folder,scan.previous?.files.orEmpty()) {count ->
                    commands.trySend(Command(action={
                        if(active?.token==scan.token && scan.previous?.lastScanMs==null)
                            updateFolder(id) {it.copy(trackCount=count)}
                    }))
                }
                ensureActive()
                commands.send(Command(action={complete(scan,result,null)}))
            } catch(e:Exception) {
                ensureActive()
                if(e is CancellationException)throw e
                commands.send(Command(action={complete(scan,null,e)}))
            }
        }
    }
    private suspend fun complete(scan:Scan,result:FolderScanResult?,failure:Exception?) {
        // A result queued before Remove/cancellation can never resurrect an old library root.
        if(active?.token!=scan.token)return
        val folder=scan.folder
        try {
            if(result!=null) {
                val now=System.currentTimeMillis()
                indexStore.save(folder,scan.previous,result,now)
                val error=result.errors.take(3).joinToString("\n").ifEmpty {null}
                indexed[folder.id]=CachedFolderIndex(result.files,now,error,folder.scanSubfolders)
                updateFolder(folder.id) {it.copy(trackCount=result.songs.size,
                    scanState=if(error==null)FolderScanState.READY else FolderScanState.ERROR,
                    error=error,lastScanMs=now,lastScan=result.statistics)}
            } else {
                val message=if(failure is SecurityException)"Read access was lost. Use Add folder to select it again."
                    else "Folder unavailable. Re-select it or reconnect its storage."
                indexStore.failure(folder,message)
                indexed[folder.id]?.let {indexed[folder.id]=it.copy(error=message)}
                updateFolder(folder.id) {it.copy(trackCount=scan.previous?.songs?.size ?: 0,
                    scanState=FolderScanState.ERROR,error=message)}
            }
            publishSongs()
        } catch(e:Exception) {
            if(e is CancellationException)throw e
            updateFolder(folder.id) {it.copy(scanState=FolderScanState.ERROR,error="Couldn't save the library index. Try Rescan again.")}
            mutable.update {it.copy(error=e.message ?: "Couldn't save the library index.")}
        } finally {
            scans.finish(folder.id);active=null;scanJob=null;startNext()
        }
    }
}
