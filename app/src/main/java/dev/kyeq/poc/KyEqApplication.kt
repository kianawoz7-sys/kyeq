package dev.kyeq.poc

import android.app.Application
import dev.kyeq.poc.core.player.*
import dev.kyeq.poc.core.player.dsp.DspRepository
import dev.kyeq.poc.core.player.dsp.KyEqDspEngine
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/** Single-process composition root; playback and DSP lifetimes live outside Compose. */
object KyEqGraph {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val localRuntime = MutableStateFlow(PlayerSnapshot())
    lateinit var playbackPersistence: PlaybackPersistence
        private set
    lateinit var appearanceRepository: dev.kyeq.poc.feature.appearance.AppearanceRepository
        private set
    lateinit var library: LibraryRepository
        private set
    lateinit var dspRepository: DspRepository
        private set
    lateinit var dspEngine: KyEqDspEngine
        private set
    lateinit var usbMixer: dev.kyeq.poc.core.player.usb.UsbMixerController
        private set
    @android.annotation.SuppressLint("StaticFieldLeak") // Controller retains only applicationContext, never an Activity.
    lateinit var player: Media3PlayerController
        private set
    lateinit var spotify: dev.kyeq.poc.core.spotify.SpotifyController
        private set
    lateinit var spotifyAuth: dev.kyeq.poc.core.spotify.SpotifyAuthManager
        private set
    lateinit var spotifyApi: dev.kyeq.poc.core.spotify.SpotifyWebApiClient
        private set
    lateinit var externalEq: dev.kyeq.poc.core.spotify.ExternalEqualizer
        private set
    lateinit var mediaCompanion: dev.kyeq.poc.core.spotify.ExternalMediaCompanion
        private set

    fun initialize(application: Application) {
        playbackPersistence = PlaybackPersistence(application)
        appearanceRepository = dev.kyeq.poc.feature.appearance.AppearanceRepository(application, scope)
        library = AndroidLibraryRepository(application, scope, playbackPersistence)
        dspRepository = DspRepository(application, scope)
        dspEngine = KyEqDspEngine(dspRepository.state)
        usbMixer = dev.kyeq.poc.core.player.usb.UsbMixerController(application)
        player = Media3PlayerController(application, localRuntime, localRuntime, playbackPersistence, library, scope)
        spotify = dev.kyeq.poc.core.spotify.SpotifyController(application, scope)
        spotifyAuth = dev.kyeq.poc.core.spotify.SpotifyAuthManager(application, scope)
        spotifyApi = dev.kyeq.poc.core.spotify.SpotifyWebApiClient(spotifyAuth)
        externalEq = dev.kyeq.poc.core.spotify.ExternalEqualizer(application, scope, dspRepository.state).also { it.start() }
        mediaCompanion = dev.kyeq.poc.core.spotify.ExternalMediaCompanion(application, scope).also { it.refresh() }
        scope.launch {
            combine(mediaCompanion.state, localRuntime) { companion, local ->
                (companion.active && companion.snapshot.playing) to local.playing
            }.collect { (externalPlaying, localPlaying) ->
                externalEq.setPlaybackContext(externalPlaying = externalPlaying, localPlaying = localPlaying)
            }
        }
    }

    fun persistPlayback(saved: SavedPlayback) {
        scope.launch { runCatching { playbackPersistence.save(saved) } }
    }
}

class KyEqApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KyEqGraph.initialize(this)
    }
}
