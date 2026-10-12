@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.kyeq.poc.core.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.*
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
    private var restored=false
    private var error:String?=null
    private var lastSavedPosition=0L
    private var queue=emptyList<LocalSong>()
    private val runtime get()=KyEqGraph.localRuntime
    private val persistence get()=KyEqGraph.playbackPersistence
    override fun onCreate() {
        super.onCreate()
        runtime.value=PlayerSnapshot(connected=true)
        engine=Media3PlaybackEngine(this,output=dev.kyeq.poc.core.player.usb.UsbMixerOutputEngine(KyEqGraph.usbMixer))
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
        session=MediaSession.Builder(this,engine.sessionPlayer).setSessionActivity(
            PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ).build()
        engine.player.addListener(object:Player.Listener {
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
                    engine.player.shuffleModeEnabled=saved.shuffle
                    engine.player.repeatMode=when(saved.repeat) { RepeatMode.OFF->Player.REPEAT_MODE_OFF; RepeatMode.ALL->Player.REPEAT_MODE_ALL; RepeatMode.ONE->Player.REPEAT_MODE_ONE }
                    // Restoration is paused. User intent is required to take audio focus again.
                }
            } catch(e:Exception) {
                if(e is CancellationException) throw e
                storageError="The saved queue couldn't be restored. Choose music from Library."
            }
            restored=true; publish(refreshQueue=true); enrichCurrent()
            while(isActive) {
                delay(500); publish(); KyEqGraph.usbMixer.checkRoute()
                if(engine.player.isPlaying && kotlin.math.abs(engine.player.currentPosition-lastSavedPosition)>=5000) {
                    lastSavedPosition=engine.player.currentPosition; saveSoon()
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
            positionMs=p.currentPosition.coerceAtLeast(0),durationMs=p.duration.takeIf { it!=C.TIME_UNSET && it>0 },
            shuffle=p.shuffleModeEnabled,repeat=when(p.repeatMode) {
                Player.REPEAT_MODE_ALL->RepeatMode.ALL; Player.REPEAT_MODE_ONE->RepeatMode.ONE; else->RepeatMode.OFF
            },
            canPlayPause=p.isCommandAvailable(Player.COMMAND_PLAY_PAUSE)&&p.mediaItemCount>0,
            canPrevious=p.isCommandAvailable(Player.COMMAND_SEEK_TO_PREVIOUS)&&p.mediaItemCount>0,
            canNext=p.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT)&&p.hasNextMediaItem(),
            canSeek=p.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)&&p.isCurrentMediaItemSeekable,
            error=if(p.playerError!=null)error else storageError)
    }
    private var storageError:String?=null
    private fun snapshot()=SavedPlayback(queue,engine.player.currentMediaItemIndex.coerceAtLeast(0),
        engine.player.currentPosition.coerceAtLeast(0),engine.player.shuffleModeEnabled,runtime.value.repeat)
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
