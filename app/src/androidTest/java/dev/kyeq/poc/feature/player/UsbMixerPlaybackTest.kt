@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.kyeq.poc.feature.player

import androidx.test.platform.app.InstrumentationRegistry
import android.content.ComponentName
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.*
import dev.kyeq.poc.core.player.usb.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Explicitly selected hardware test only; excluded from the normal emulator regression suite. */
class UsbMixerPlaybackTest {
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun exportExistingFlacCandidates()=runBlocking {
        val library=withTimeout(30_000) { KyEqGraph.library.state.first { it.loaded } }
        val queue=KyEqGraph.playbackPersistence.load().queue
        val songs=(library.songs+queue).distinctBy {it.id}.filter {it.mimeType=="audio/flac"}
        val rows=JSONArray(songs.map {JSONObject().put("id",it.id).put("title",it.displayTitle)
            .put("rate",it.sampleRateHz).put("bits",it.bitDepth)})
        context.filesDir.resolve("usb-flac-candidates.json").writeText(rows.toString(2))
        assertTrue("No FLAC files in the selected cached library/queue",songs.isNotEmpty())
    }
    @Test fun playRequestedRateThroughExistingService()=runBlocking {
        val args=InstrumentationRegistry.getArguments()
        val rate=requireNotNull(args.getString("rate")).toInt()
        val mode=if(args.getString("native")=="true") UsbMixerMode.NATIVE_RATE else UsbMixerMode.ANDROID
        val library=withTimeout(30_000) { KyEqGraph.library.state.first {it.loaded} }
        val queue=KyEqGraph.playbackPersistence.load().queue
        val candidate=(library.songs+queue).distinctBy {it.id}.firstOrNull {
            it.mimeType=="audio/flac" && it.sampleRateHz==rate && (rate!=44100 || it.bitDepth==16)
        } ?: error("No existing FLAC $rate source in selected library/queue")
        withContext(Dispatchers.Main) { KyEqGraph.player.connect() }
        withTimeout(15_000) {KyEqGraph.player.state.first {it.ready}}
        val original=KyEqGraph.player.state.value
        val originalSource=KyEqGraph.player.source.value
        val future=withContext(Dispatchers.Main) {MediaController.Builder(context,
            SessionToken(context,ComponentName(context,LocalPlaybackService::class.java))).buildAsync()}
        val controller=withContext(Dispatchers.IO) {future.get(15,java.util.concurrent.TimeUnit.SECONDS)}
        KyEqGraph.usbMixer.refresh()
        assertTrue("DC07 Pro not connected",KyEqGraph.usbMixer.state.value.selected?.name?.contains("DC07")==true)
        withContext(Dispatchers.Main) {
            KyEqGraph.usbMixer.requestMode(mode)
        }
        withTimeout(5000) { KyEqGraph.usbMixer.state.first { !it.transitioning } }
        withContext(Dispatchers.Main) { KyEqGraph.player.play(listOf(candidate),0) }
        try {
            withTimeout(20_000) {KyEqGraph.player.state.first {it.playing}}
            withTimeout(10_000) {
                while(true) {
                    delay(200);KyEqGraph.usbMixer.checkRoute()
                    val current=KyEqGraph.usbMixer.state.value
                    if(current.attempt?.routed?.id==current.selectedDeviceId) break
                    if(mode==UsbMixerMode.NATIVE_RATE && current.attempt?.error!=null) break
                }
            }
            delay(500)
            KyEqGraph.usbMixer.checkRoute()
            val attempt=requireNotNull(KyEqGraph.usbMixer.state.value.attempt)
            context.filesDir.resolve("usb-${rate}-${mode.name}.json").writeText(KyEqGraph.usbMixer.json())
            assertEquals(rate,attempt.playback.sampleRate)
            assertEquals(KyEqGraph.usbMixer.state.value.selectedDeviceId,attempt.routed?.id)
            assertEquals(android.media.AudioTrack.PLAYSTATE_PLAYING,attempt.audioTrackPlayState)
            assertTrue("AudioTrack has not advanced",(attempt.playedFrames ?: 0)>0)
            if(mode==UsbMixerMode.NATIVE_RATE) {
                assertEquals(true,attempt.setResult);assertEquals(attempt.requested,attempt.readback)
                assertEquals(attempt.playback,attempt.requested?.pcm)
            }
            // Keep the track playing briefly for a manual DAC observation. No automatic audible pass.
            delay(args.getString("holdMs")?.toLongOrNull()?.coerceIn(0,60_000) ?: 4000L)
        } finally {
            withContext(Dispatchers.Main) {KyEqGraph.usbMixer.requestMode(UsbMixerMode.ANDROID)}
            withTimeout(5000) { KyEqGraph.usbMixer.state.first { !it.transitioning } }
            withContext(Dispatchers.Main) {
                controller.stop();controller.playWhenReady=false
                if(original.queue.isEmpty()) controller.clearMediaItems()
                else controller.setMediaItems(original.queue.map {it.mediaItem()},original.index.coerceAtLeast(0),original.positionMs)
                controller.shuffleModeEnabled=original.shuffle
                controller.repeatMode=when(original.repeat) {RepeatMode.OFF->Player.REPEAT_MODE_OFF;RepeatMode.ALL->Player.REPEAT_MODE_ALL;RepeatMode.ONE->Player.REPEAT_MODE_ONE}
                if(original.playing) {controller.prepare();controller.play()}
                KyEqGraph.player.selectSource(originalSource)
                controller.release()
            }
            delay(500)
        }
    }
}
