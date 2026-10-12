@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.kyeq.poc.core.player

import android.content.Context
import android.os.Bundle
import android.net.Uri
import androidx.media3.common.*
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.*
import androidx.media3.exoplayer.audio.*

/** Current adapter boundary is the real Media3 PCM sink, not a fictitious independent USB driver. */
interface DspEngine { fun processors(): Array<AudioProcessor> }
class BypassDspEngine : DspEngine { override fun processors()=emptyArray<AudioProcessor>() }
interface OutputEngine { fun sink(context: Context, dsp: DspEngine): AudioSink }
class AndroidOutputEngine : OutputEngine {
    override fun sink(context: Context,dsp: DspEngine):AudioSink = DefaultAudioSink.Builder(context)
        .setAudioProcessors(dsp.processors()).build()
}
interface PlaybackEngine { val sessionPlayer: Player; fun release() }
class Media3PlaybackEngine(context:Context,output:OutputEngine=AndroidOutputEngine(),dsp:DspEngine=BypassDspEngine()) : PlaybackEngine {
    private val renderers=object : DefaultRenderersFactory(context) {
        override fun buildAudioSink(context:Context,enableFloatOutput:Boolean,enableAudioTrackPlaybackParams:Boolean):AudioSink = output.sink(context,dsp)
    }
    val player:ExoPlayer=ExoPlayer.Builder(context,renderers).build().apply {
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),true)
        setHandleAudioBecomingNoisy(true)
        setWakeMode(C.WAKE_MODE_LOCAL)
    }
    override val sessionPlayer:Player get()=player
    override fun release()=player.release()
}

/** Keep source metadata in the session timeline for notification, queue and process restoration. */
internal fun LocalSong.mediaItem():MediaItem {
    val extras=Bundle().apply { putString("song",PlaybackCodec.encode(SavedPlayback(listOf(this@mediaItem)))) }
    return MediaItem.Builder().setMediaId(id).setUri(uri).setMediaMetadata(MediaMetadata.Builder()
        .setTitle(displayTitle).setArtist(artist).setAlbumTitle(album).setAlbumArtist(albumArtist)
        .setTrackNumber(trackNumber).setDiscNumber(discNumber).setArtworkUri(artworkUri?.let(Uri::parse))
        .setExtras(extras).build()).build()
}
internal fun MediaItem.song():LocalSong? = runCatching {
    PlaybackCodec.decode(mediaMetadata.extras?.getString("song")).queue.firstOrNull()
}.getOrNull()
internal fun Player.savedPlayback()=SavedPlayback((0 until mediaItemCount).mapNotNull { getMediaItemAt(it).song() },
    currentMediaItemIndex.coerceAtLeast(0),currentPosition.coerceAtLeast(0),shuffleModeEnabled,
    when(repeatMode) { Player.REPEAT_MODE_ALL->RepeatMode.ALL; Player.REPEAT_MODE_ONE->RepeatMode.ONE; else->RepeatMode.OFF })
