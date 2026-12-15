@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.kyeq.poc.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.*
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.*
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.MainActivity
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

/** Owns decoder, Android sink and MediaSession. Activity destruction never releases playback. */
class LocalPlaybackService : MediaSessionService() {
    private lateinit var engine:Media3PlaybackEngine
    private var session:MediaSession?=null
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    private var saveJob:Job?=null
    private var metadataJob:Job?=null
    private var shuffleJob:Job?=null
    private var restored=false
    private var error:String?=null
    private var lastSavedPosition=0L
    private var lastRecordedSongId:String?=null
    private var accumulatedTickMs=0L
    private var queue=emptyList<LocalSong>()
    private val runtime get()=KyEqGraph.localRuntime
    private val persistence get()=KyEqGraph.playbackPersistence
    override fun onCreate() {
        super.onCreate()
        runtime.value=PlayerSnapshot(connected=true)
        engine=Media3PlaybackEngine(
            this,
            output=dev.kyeq.poc.core.player.usb.UsbMixerOutputEngine(KyEqGraph.usbMixer),
            dsp=KyEqGraph.dspEngine,
        )
        KyEqGraph.usbMixer.bind { afterRelease ->
            // A mode switch rebuilds only the AudioTrack via Media3's existing prepare path.
            // The same player, MediaSession, queue, position and shuffle/repeat remain in place.
            val p=engine.player
            val prepared=p.mediaItemCount>0 && restored && p.playbackState!=Player.STATE_IDLE && p.playbackState!=Player.STATE_ENDED
            val item=p.currentMediaItem?.mediaId
            val index=p.currentMediaItemIndex;val position=p.currentPosition;val play=p.playWhenReady
            p.stop()
            scope.launch {
                val released=KyEqGraph.usbMixer.awaitTrackRelease()
                afterRelease(released)
                if(released && prepared && p.currentMediaItem?.mediaId==item) {
                    p.seekTo(index,position);p.prepare();p.playWhenReady=play
                }
            }
        }
        // Playback behaviour toggles from Settings > Audio & Pemutaran apply live to the same player.
        scope.launch {
            KyEqGraph.dspRepository.state
                .map { Triple(it.handleAudioFocus,it.pauseOnUnplug,it.skipSilence) }
                .distinctUntilChanged()
                .collect { (focus,unplug,silence) ->
                    val p=engine.player
                    p.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),focus)
                    p.setHandleAudioBecomingNoisy(unplug)
                    p.skipSilenceEnabled=silence
                }
        }
        session=MediaSession.Builder(this,engine.sessionPlayer).setSessionActivity(
            PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ).build()
        engine.player.addListener(object:Player.Listener {
            override fun onShuffleModeEnabledChanged(enabled:Boolean) {
                // Fired for the app, the notification and Bluetooth/car shuffle buttons alike.
                // Defer to Dispatchers.Main (not immediate) so we never mutate the timeline mid-flush
                // inside ExoPlayerImpl.setShuffleModeEnabled (which crashes MediaSessionImpl PlayerInfo).
                if(!restored || reordering) return
                shuffleJob?.cancel()
                shuffleJob=scope.launch(Dispatchers.Main) {
                    if(reordering || engine.player.shuffleModeEnabled!=enabled) return@launch
                    if(enabled) applyShuffle() else restoreOrder()
                }
            }
            override fun onEvents(player:Player,events:Player.Events) {
                if(!restored) return
                publish(events.contains(Player.EVENT_TIMELINE_CHANGED))
                saveSoon()
                if(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) enrichCurrent()
                KyEqGraph.usbMixer.source(player.currentMediaItem?.song())
                if(player.playbackState==Player.STATE_ENDED && KyEqGraph.usbMixer.state.value.mode!=dev.kyeq.poc.core.player.usb.UsbMixerMode.ANDROID)
                    player.stop() // Release the experimental track before clearing its preferred mixer.
                if(player.playbackState==Player.STATE_IDLE || player.playbackState==Player.STATE_ENDED) KyEqGraph.usbMixer.stopped()
                if(player.playWhenReady) KyEqGraph.player.activateInternal()
            }
            override fun onPlayerError(failure:PlaybackException) {
                KyEqGraph.usbMixer.trackFailed(failure)
                error="Couldn't play this file (${failure.errorCodeName}). This device may not support its codec, or file access has changed."
                publish()
            }
        })
        scope.launch {
            try {
                val saved=withContext(Dispatchers.IO) { persistence.load() }
                if(saved.queue.isNotEmpty()) {
                    engine.player.setMediaItems(saved.queue.map { it.mediaItem() },saved.index,saved.positionMs)
                    // The saved queue is already in play order, so traversal must follow the list as-is.
                    engine.player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(saved.queue.size))
                    engine.player.shuffleModeEnabled=saved.shuffle
                    originalOrder=if(saved.shuffle) saved.originalOrder.takeIf { it.isNotEmpty() } else null
                    recommendedIds.clear(); if(saved.shuffle) recommendedIds.addAll(saved.recommendedIds)
                    SmartShuffleState.enabled.value=saved.shuffle && saved.smartShuffle
                    engine.player.repeatMode=when(saved.repeat) { RepeatMode.OFF->Player.REPEAT_MODE_OFF; RepeatMode.ALL->Player.REPEAT_MODE_ALL; RepeatMode.ONE->Player.REPEAT_MODE_ONE }
                    // Restoration is paused. User intent is required to take audio focus again.
                }
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                storageError="The saved queue couldn't be restored. Choose music from Library."
            }
            restored=true; publish(refreshQueue=true); enrichCurrent()
            // Smart Shuffle switch: add/remove recommendations while shuffle stays on.
            launch {
                SmartShuffleState.enabled.drop(1).collect { smart ->
                    if(!engine.player.shuffleModeEnabled) { publish(); return@collect }
                    if(smart) insertRecommendations() else removeRecommendations()
                }
            }
            while(isActive) {
                delay(500); publish(); KyEqGraph.usbMixer.checkRoute()
                if(engine.player.isPlaying) {
                    val currentId=engine.player.currentMediaItem?.mediaId
                    if(currentId!=null) {
                        if(currentId!=lastRecordedSongId) {
                            lastRecordedSongId=currentId
                            launch { runCatching { KyEqGraph.library.recordPlay(currentId) } }
                        }
                        accumulatedTickMs+=500L
                        if(accumulatedTickMs>=5000L) {
                            accumulatedTickMs=0L
                            launch { runCatching { KyEqGraph.library.addPlayTime(currentId,5000L) } }
                        }
                    }
                    if(kotlin.math.abs(engine.player.currentPosition-lastSavedPosition)>=5000) {
                        lastSavedPosition=engine.player.currentPosition; saveSoon()
                    }
                }
            }
        }
    }
    override fun onGetSession(controllerInfo:MediaSession.ControllerInfo):MediaSession? =
        session.takeIf { controllerInfo.packageName==packageName || controllerInfo.isTrusted }
    private fun publish(refreshQueue:Boolean=false) {
        val p=engine.player
        // Progress ticks never decode the entire queue on the player's main thread.
        if(refreshQueue) queue=(0 until p.mediaItemCount).mapNotNull { p.getMediaItemAt(it).song() }
        runtime.value=PlayerSnapshot(connected=true,ready=restored,queue=queue,
            index=if(p.mediaItemCount>0)p.currentMediaItemIndex else -1,
            playing=p.isPlaying,buffering=p.playbackState==Player.STATE_BUFFERING,
            positionMs=p.currentPosition.coerceAtLeast(0),positionUpdatedAtMs=android.os.SystemClock.elapsedRealtime(),durationMs=p.duration.takeIf { it!=C.TIME_UNSET && it>0 },
            shuffle=p.shuffleModeEnabled,repeat=when(p.repeatMode) {
                Player.REPEAT_MODE_ALL->RepeatMode.ALL; Player.REPEAT_MODE_ONE->RepeatMode.ONE; else->RepeatMode.OFF
            },
            canPlayPause=p.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)&&p.mediaItemCount>0,
            canPrevious=p.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)&&p.mediaItemCount>0,
            canNext=p.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)&&p.hasNextMediaItem(),
            canSeek=p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)&&p.isCurrentMediaItemSeekable,
            error=if(p.playerError!=null)error else storageError,
            smartShuffle=p.shuffleModeEnabled && SmartShuffleState.enabled.value,
            recommendedIds=if(recommendedIds.isEmpty()) emptySet() else recommendedIds.toSet())
    }
    private var storageError:String?=null
    private fun snapshot()=SavedPlayback(queue,engine.player.currentMediaItemIndex.coerceAtLeast(0),
        engine.player.currentPosition.coerceAtLeast(0),engine.player.shuffleModeEnabled,runtime.value.repeat,
        originalOrder.orEmpty(),SmartShuffleState.enabled.value,recommendedIds.toList())

    /** Media ids Smart Shuffle mixed into the queue; they're dropped again when Smart/shuffle turns off. */
    private val recommendedIds=LinkedHashSet<String>()

    private fun insertRecommendations() {
        val p=engine.player
        val n=p.mediaItemCount
        if(n==0) return
        val items=(0 until n).map { p.getMediaItemAt(it) }
        if(items.any { it.mediaId in recommendedIds }) return // already mixed in
        val cur=p.currentMediaItemIndex.coerceIn(0,n-1)
        val queueSongs=items.mapNotNull { it.song() }
        val recs=SmartShuffle.recommend(
            queue=queueSongs,
            library=KyEqGraph.library.state.value.songs,
            stats=KyEqGraph.library.stats.value,
            count=minOf(SmartShuffle.recommendationCount(n-cur-1),1000-n),
        )
        if(recs.isEmpty()) return
        reordering=true
        try {
            // After the current song: EVERY queue songs, then one recommendation, repeating.
            recs.forEachIndexed { i,s ->
                val at=(cur+1+(i+1)*SmartShuffle.EVERY+i).coerceAtMost(p.mediaItemCount)
                p.addMediaItem(at,s.mediaItem())
            }
        } finally { reordering=false }
        recommendedIds.addAll(recs.map { it.id })
        publish(refreshQueue=true); saveSoon()
    }

    private fun removeRecommendations() {
        val p=engine.player
        if(recommendedIds.isEmpty()) { publish(); return }
        val cur=p.currentMediaItemIndex
        reordering=true
        try {
            // Back to front so indices stay valid; the song playing right now is never cut off.
            for(i in p.mediaItemCount-1 downTo 0) {
                if(i!=cur && p.getMediaItemAt(i).mediaId in recommendedIds) p.removeMediaItem(i)
            }
        } finally { reordering=false }
        recommendedIds.clear()
        publish(refreshQueue=true); saveSoon()
    }

    /**
     * Real (Spotify-style) shuffle: the queue itself is reordered so what the Queue screen shows is exactly
     * what plays next. Media3's own random traversal is disabled with an identity ShuffleOrder.
     * Only items around the current one are removed/re-added, so the playing song never stops or rebuffers.
     */
    private var originalOrder:List<String>?=null
    private var reordering=false

    private fun applyShuffle() {
        val p=engine.player
        p.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(p.mediaItemCount))
        val n=p.mediaItemCount
        if(n==0) { originalOrder=null; return }
        val cur=p.currentMediaItemIndex.coerceIn(0,n-1)
        val items=(0 until n).map { p.getMediaItemAt(it) }
        originalOrder=items.map { it.mediaId }
        if(n>1) {
            val rest=items.filterIndexed { i,_ -> i!=cur }.shuffled()
            rebuildAround(cur,n,before=emptyList(),after=rest)
        }
        recommendedIds.clear()
        if(SmartShuffleState.enabled.value) insertRecommendations()
        publish(refreshQueue=true); saveSoon()
    }

    private fun restoreOrder() {
        val p=engine.player
        val order=originalOrder; originalOrder=null
        // Smart Shuffle picks leave the queue together with shuffle (except a song that's playing right now).
        val recs=recommendedIds.toHashSet(); recommendedIds.clear()
        val n=p.mediaItemCount
        if(order==null || n<2) {
            if(recs.isNotEmpty()) {
                reordering=true
                try { for(i in n-1 downTo 0) if(i!=p.currentMediaItemIndex && p.getMediaItemAt(i).mediaId in recs) p.removeMediaItem(i) }
                finally { reordering=false }
            }
            publish(refreshQueue=true); saveSoon(); return
        }
        val cur=p.currentMediaItemIndex.coerceIn(0,n-1)
        val items=(0 until n).map { p.getMediaItemAt(it) }
        val current=items[cur]
        val rank=HashMap<String,Int>().apply { order.forEachIndexed { i,id -> putIfAbsent(id,i) } }
        // Songs added while shuffled (Play Next / Add to queue) aren't in the original list: keep them
        // right after the current song so nothing the user picked gets buried.
        val added=items.filterIndexed { i,it -> i!=cur && it.mediaId !in rank && it.mediaId !in recs }
        val known=items.filterIndexed { i,it -> i==cur || it.mediaId in rank }.sortedBy { rank[it.mediaId] ?: -1 }
        val pos=known.indexOfFirst { it===current }.coerceAtLeast(0)
        rebuildAround(cur,n,before=known.subList(0,pos),after=added+known.subList(pos+1,known.size))
        publish(refreshQueue=true); saveSoon()
    }

    private fun rebuildAround(cur:Int,n:Int,before:List<MediaItem>,after:List<MediaItem>) {
        val p=engine.player
        reordering=true
        try {
            if(cur+1<n) p.removeMediaItems(cur+1,n)
            if(cur>0) p.removeMediaItems(0,cur)
            if(before.isNotEmpty()) p.addMediaItems(0,before)
            if(after.isNotEmpty()) p.addMediaItems(after)
        } finally { reordering=false }
    }
    private fun enrichCurrent() {
        metadataJob?.cancel()
        val song=engine.player.currentMediaItem?.song() ?: return
        metadataJob=scope.launch {
            try {
                val detail=KyEqGraph.library.details(song)
                val p=engine.player
                if(p.currentMediaItem?.mediaId==song.id && detail!=song) p.replaceMediaItem(p.currentMediaItemIndex,detail.mediaItem())
            } catch(e:Exception) { if(e is CancellationException) throw e }
        }
    }
    private fun saveSoon() {
        saveJob?.cancel()
        val saved=snapshot()
        saveJob=scope.launch {
            delay(250)
            try { withContext(Dispatchers.IO) { persistence.save(saved) }; storageError=null }
            catch(e:Exception) {
                if(e is CancellationException) throw e
                storageError="Playback works, but the queue couldn't be saved."; publish()
            }
        }
    }
    override fun onDestroy() {
        val saved=snapshot()
        KyEqGraph.persistPlayback(saved)
        scope.cancel(); session?.release(); session=null; engine.release(); KyEqGraph.usbMixer.close()
        runtime.value=runtime.value.copy(connected=false,ready=false,playing=false,buffering=false)
        super.onDestroy()
    }
}
