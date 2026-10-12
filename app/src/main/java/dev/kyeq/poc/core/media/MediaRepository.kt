package dev.kyeq.poc.core.media

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import dev.kyeq.poc.core.model.*

/** Third-party remote control only. No PCM, AudioTrack, MediaPlayer or session-ID inference. */
class MediaRepository(private val context: Context) {
    private val manager = context.getSystemService(MediaSessionManager::class.java)
    private val component = ComponentName(context, MediaAccessService::class.java)
    private var active: MediaController? = null
    fun hasAccess() = context.getSystemService(NotificationManager::class.java)
        .isNotificationListenerAccessGranted(component)
    fun refresh(): PlayerSnapshot {
        if (!hasAccess()) { active = null; return PlayerSnapshot() }
        return try {
            val controllers = manager.getActiveSessions(component).filter { TargetPlayers.accepts(it.packageName) }
            val selected = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: controllers.firstOrNull { it.sessionToken == active?.sessionToken }
                ?: controllers.firstOrNull()
            active = selected
            selected?.let {
                val metadata = it.metadata
                val playback = it.playbackState
                val duration = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { value -> value > 0 }
                val isPlaying = playback?.state == PlaybackState.STATE_PLAYING
                val position = playback?.position?.takeIf { value -> value >= 0 }?.let { base ->
                    val elapsed = if (isPlaying && playback.lastPositionUpdateTime > 0 && playback.playbackSpeed.isFinite())
                        ((SystemClock.elapsedRealtime() - playback.lastPositionUpdateTime).coerceAtLeast(0) * playback.playbackSpeed).toLong()
                    else 0L
                    val estimated = (base + elapsed).coerceAtLeast(0)
                    if (duration != null) estimated.coerceAtMost(duration) else estimated
                }
                PlayerSnapshot(
                    packageName = it.packageName,
                    title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Title unavailable",
                    artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "Artist unavailable",
                    artwork = metadata?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                        ?: metadata?.getBitmap(MediaMetadata.METADATA_KEY_ART),
                    playing = isPlaying, actions = playback?.actions ?: 0,
                    positionMs = position, durationMs = duration, playbackState = playback?.state,
                    remotePlayback = it.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE,
                    discoveryReliable = true,
                )
            } ?: PlayerSnapshot(discoveryReliable = true)
        } catch (e: RuntimeException) { active = null; PlayerSnapshot(discoveryError = "Media discovery unavailable: ${e.message}") }
    }
    fun command(command: String, positionMs: Long? = null): Boolean {
        if (command !in setOf("previous", "next", "toggle", "seek")) return false
        val controller = active ?: return false
        val state = controller.playbackState ?: return false
        val action = when (command) {
            "previous" -> PlaybackState.ACTION_SKIP_TO_PREVIOUS
            "next" -> PlaybackState.ACTION_SKIP_TO_NEXT
            "seek" -> PlaybackState.ACTION_SEEK_TO
            else -> if (state.state == PlaybackState.STATE_PLAYING) PlaybackState.ACTION_PAUSE else PlaybackState.ACTION_PLAY
        }
        val supports = state.actions and action != 0L ||
            (command == "toggle" && state.actions and PlaybackState.ACTION_PLAY_PAUSE != 0L)
        if (!supports) return false
        return try {
            with(controller.transportControls) {
                when (command) {
                    "previous" -> skipToPrevious()
                    "next" -> skipToNext()
                    "seek" -> {
                        val duration = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0 }
                        val wanted = positionMs ?: refresh().positionMs?.plus(10_000) ?: return false
                        if (wanted < 0) return false
                        seekTo(if (duration != null) wanted.coerceAtMost(duration) else wanted)
                    }
                    else -> if (state.state == PlaybackState.STATE_PLAYING) pause() else play()
                }
            }
            true
        } catch (_: RuntimeException) { false }
    }
    fun release() { active = null }
}
