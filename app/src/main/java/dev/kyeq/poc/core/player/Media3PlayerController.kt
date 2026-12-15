package dev.kyeq.poc.core.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** UI-independent commands; service lifetime and audio ownership remain outside the ViewModel. */
class Media3PlayerController(context:Context,override val state:StateFlow<PlayerSnapshot>,
    private val runtime:MutableStateFlow<PlayerSnapshot>,private val persistence:PlaybackPersistence,
    private val library:LibraryRepository,private val scope:CoroutineScope):PlayerController {
    private val context=context.applicationContext
    private val selected=MutableStateFlow(PlaybackSource.INTERNAL_PLAYER)
    override val source=selected.asStateFlow()
    private val sourceReady=CompletableDeferred<Unit>()
    private var future:ListenableFuture<MediaController>?=null
    private var controller:MediaController?=null
    private var connection=CompletableDeferred<MediaController>()
    private val commands=Mutex()
    init {
        scope.launch(Dispatchers.Main.immediate) {
            runCatching { persistence.source() }.onSuccess { selected.value=it }
                .onFailure { runtime.update { s->s.copy(error="Couldn't restore the playback source.") } }
            sourceReady.complete(Unit)
        }
    }
    override fun connect() {
        if(future!=null || controller!=null) return
        connection=CompletableDeferred()
        val pending=MediaController.Builder(context,SessionToken(context,ComponentName(context,LocalPlaybackService::class.java)))
            .setListener(object:MediaController.Listener {
                override fun onDisconnected(controller:MediaController) {
                    this@Media3PlayerController.controller=null; future=null
                    runtime.update { it.copy(connected=false,ready=false,playing=false) }
                }
            }).buildAsync()
        future=pending
        pending.addListener({
            runCatching { pending.get() }.onSuccess { controller=it; connection.complete(it) }.onFailure {
                connection.completeExceptionally(it)
                future=null; runtime.update { s->s.copy(connected=false,ready=false,error="Couldn't connect to local playback. Try again.") }
            }
        },ContextCompat.getMainExecutor(context))
    }
    private fun execute(action:suspend (MediaController)->Unit) {
        scope.launch(Dispatchers.Main.immediate) {
            commands.withLock {
                try {
                    sourceReady.await(); connect()
                    val connected=withTimeout(10_000) { val p=connection.await(); state.first { it.ready }; p }
                    action(connected)
                } catch(e:Exception) {
                    if(e is CancellationException && e !is TimeoutCancellationException) throw e
                    runtime.update { it.copy(error="The player couldn't complete that action. Check file access and retry.") }
                }
            }
        }
    }
    fun activateInternal() {
        if(selected.value==PlaybackSource.INTERNAL_PLAYER) return
        selected.value=SourcePolicy.onLocalPlayback()
        persistSource(selected.value)
    }
    private fun persistSource(source:PlaybackSource) { scope.launch {
        runCatching { persistence.source(source) }.onFailure { runtime.update { s->s.copy(error="The source preference couldn't be saved.") } }
    } }
    override fun play(songs:List<LocalSong>,index:Int) {
        if(!QueueRules.validate(songs,index)) { runtime.update { it.copy(error="Choose a valid local queue (maximum 1000 songs).") }; return }
        execute { p ->
            val detail=library.details(songs[index])
            val queue=songs.toMutableList().apply { set(index,detail) }
            val shuffled=p.shuffleModeEnabled && queue.size>1
            // With shuffle on, the service re-shuffles the new queue around the tapped song (it plays first,
            // the rest follow in random order) when shuffle is switched back on.
            if(shuffled) p.shuffleModeEnabled=false
            p.setMediaItems(queue.map { it.mediaItem() },index,0L)
            if(shuffled) p.shuffleModeEnabled=true
            upNextAnchorId=null; upNextCount=0
            activateInternal(); p.prepare(); p.play()
        }
    }
    private var upNextAnchorId:String?=null
    private var upNextCount=0
    override fun playNext(song:LocalSong)=execute { p ->
        if(p.mediaItemCount==0) {
            p.setMediaItems(listOf(song.mediaItem()),0,0L); activateInternal(); p.prepare(); p.play()
            return@execute
        }
        if(p.mediaItemCount>=1000) { runtime.update { it.copy(error="The queue is full (maximum 1000 songs).") }; return@execute }
        val currentId=p.currentMediaItem?.mediaId
        if(currentId!=upNextAnchorId) { upNextAnchorId=currentId; upNextCount=0 }
        val at=(p.currentMediaItemIndex+1+upNextCount).coerceIn(0,p.mediaItemCount)
        p.addMediaItem(at,song.mediaItem())
        upNextCount++
    }
    override fun command(command:String)=execute { p ->
        when(command) {
            "toggle" -> if(p.playWhenReady) p.pause() else { activateInternal(); p.prepare(); p.play() }
            "previous" -> if(p.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)) p.seekToPrevious()
            "next" -> if(p.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)) p.seekToNext()
            "stop" -> { p.stop(); p.playWhenReady=false }
        }
    }
    override fun seek(positionMs:Long)=execute { p ->
        if(p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) p.seekTo(positionMs.coerceAtLeast(0))
    }
    override fun enqueue(song:LocalSong)=execute { p -> if(p.mediaItemCount<1000) p.addMediaItem(song.mediaItem()) }
    override fun remove(index:Int)=execute { p -> if(index in 0 until p.mediaItemCount) {
        val ahead=index-p.currentMediaItemIndex
        if(ahead in 1..upNextCount) upNextCount--
        p.removeMediaItem(index)
    } }
    override fun playQueueIndex(index:Int)=execute { p -> if(index in 0 until p.mediaItemCount) {
        activateInternal(); p.seekTo(index,0); p.prepare(); p.play()
    } }
    /** Plain on/off (e.g. "Putar acak"): keeps Smart Shuffle if the user already chose it. */
    override fun shuffle(enabled:Boolean)=shuffleMode(when {
        !enabled -> ShuffleMode.OFF
        SmartShuffleState.enabled.value -> ShuffleMode.SMART
        else -> ShuffleMode.ON
    })
    override fun shuffleMode(mode:ShuffleMode)=execute { p ->
        // The service reacts to both signals idempotently, so their arrival order doesn't matter.
        SmartShuffleState.enabled.value=mode==ShuffleMode.SMART
        p.shuffleModeEnabled=mode!=ShuffleMode.OFF
    }
    override fun repeat(mode:RepeatMode)=execute { it.repeatMode=when(mode) {
        RepeatMode.OFF->Player.REPEAT_MODE_OFF; RepeatMode.ALL->Player.REPEAT_MODE_ALL; RepeatMode.ONE->Player.REPEAT_MODE_ONE
    } }
    override fun selectSource(source:PlaybackSource) {
        if(source==PlaybackSource.EXTERNAL_SESSION && (state.value.connected || future!=null)) execute { p ->
            p.stop(); p.playWhenReady=false
            selected.value=SourcePolicy.select(source,state.value.playing).first; persistSource(source)
        } else scope.launch(Dispatchers.Main.immediate) {
            sourceReady.await(); selected.value=SourcePolicy.select(source,state.value.playing).first; persistSource(source)
        }
    }
}
