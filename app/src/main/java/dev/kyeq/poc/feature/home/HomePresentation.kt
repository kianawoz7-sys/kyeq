package dev.kyeq.poc.feature.home

import dev.kyeq.poc.core.model.*
import java.util.Locale

enum class HomeEqMode { SPECTRAL, COMPATIBILITY, UNAVAILABLE }
enum class HomeStatus {
    LOADING, STOPPED, READY, BYPASSED, WAITING_FOR_PLAYER, WAITING_FOR_SESSION,
    MEDIA_ACCESS_NEEDED, UNSUPPORTED_PLAYER, REMOTE_PLAYBACK, ERROR,
}
data class HomeEqBand(
    val index: Int,
    val label: String,
    val frequencyHz: Float,
    val gainDb: Float,
    val minDb: Float,
    val maxDb: Float,
)
data class HomeTransport(
    val previous: Boolean = false,
    val playPause: Boolean = false,
    val next: Boolean = false,
    val seek: Boolean = false,
    val positionMs: Long? = null,
    val durationMs: Long? = null,
)
data class HomePresentation(
    val title: String,
    val artist: String,
    val sourceLabel: String?,
    val hasPlayer: Boolean,
    val status: HomeStatus,
    val statusTitle: String,
    val statusMessage: String,
    val eqMode: HomeEqMode,
    val bands: List<HomeEqBand>,
    val gainsEditable: Boolean,
    val isProcessing: Boolean,
    val eqEnabled: Boolean,
    val showAutoHeadroom: Boolean,
    val canUseGraphicPresets: Boolean,
    val transport: HomeTransport,
    val connectedOutputLabel: String?,
)

/**
 * Presentation only. Stored values can be edited before attachment, but are never reported as
 * active processing. Native controls always describe the current device-reported layout.
 */
fun FoundationState.toHomePresentation(): HomePresentation {
    val engine = audio.session.engine
    val player = audio.player
    val hasPlayer = player.packageName.isNotBlank()
    val unsupported = hasPlayer && !TargetPlayers.canProcess(player.packageName)
    val localPlayback = !player.remotePlayback && !unsupported
    val liveEffect = audio.running && (engine.target?.id ?: 0) > 0 && engine.canProcess
    val nativeLayout = engine.engineKind == EngineKind.NATIVE_EQUALIZER && engine.capabilities.bands.isNotEmpty()
    val nativeRequested = settings.backendPreference == BackendPreference.NATIVE_COMPATIBILITY
    val validSpectral = liveEffect && engine.engineKind == EngineKind.DYNAMICS_PROCESSING &&
        engine.architectureVerified && engine.capabilities.topology == GraphicTopology.SPECTRAL_RANGES &&
        engine.capabilities.graphicBandCount == GraphicEqDefinition.nominalHz.size
    val mode = when {
        nativeLayout || nativeRequested || (engine.engineKind == EngineKind.NATIVE_EQUALIZER && engine.target != null) -> HomeEqMode.COMPATIBILITY
        settings.backendPreference == BackendPreference.PREFER_DYNAMICS -> HomeEqMode.SPECTRAL
        else -> HomeEqMode.UNAVAILABLE
    }
    val nativeMin = maxOf(GraphicEqDefinition.minGainDb, engine.capabilities.minMilliBel / 100f)
    val nativeMax = minOf(GraphicEqDefinition.maxGainDb, engine.capabilities.maxMilliBel / 100f)
    val validNativeRange = nativeMin < nativeMax
    val nativeCenters = engine.capabilities.bands.map { it.centerMilliHz }
    val matchingNative = settings.native.centersMilliHz == nativeCenters &&
        settings.native.gainsDb.size == nativeCenters.size
    val bands = when (mode) {
        HomeEqMode.SPECTRAL -> GraphicEqDefinition.nominalHz.mapIndexed { index, hz ->
            HomeEqBand(index, frequencyLabel(hz), hz, settings.graphic.gainsDb[index],
                GraphicEqDefinition.minGainDb, GraphicEqDefinition.maxGainDb)
        }
        HomeEqMode.COMPATIBILITY -> if (nativeLayout && validNativeRange)
            engine.capabilities.bands.mapIndexed { position, band ->
                val gain = if (matchingNative) settings.native.gainsDb[position] else band.levelMilliBel / 100f
                HomeEqBand(position, frequencyLabel(band.centerMilliHz / 1000f), band.centerMilliHz / 1000f,
                    gain.coerceIn(nativeMin, nativeMax), nativeMin, nativeMax)
            }
            else emptyList()
        HomeEqMode.UNAVAILABLE -> emptyList()
    }
    val usableEffect = localPlayback && when (mode) {
        HomeEqMode.SPECTRAL -> validSpectral
        HomeEqMode.COMPATIBILITY -> liveEffect && nativeLayout && validNativeRange
        HomeEqMode.UNAVAILABLE -> false
    }
    val status = when {
        !stored.loaded -> HomeStatus.LOADING
        !audio.running -> HomeStatus.STOPPED
        unsupported -> HomeStatus.UNSUPPORTED_PLAYER
        player.remotePlayback -> HomeStatus.REMOTE_PLAYBACK
        usableEffect && settings.enabled && engine.enabled -> HomeStatus.READY
        usableEffect && !settings.enabled -> HomeStatus.BYPASSED
        engine.error != null || (liveEffect && !usableEffect) -> HomeStatus.ERROR
        !audio.mediaAccess -> HomeStatus.MEDIA_ACCESS_NEEDED
        !hasPlayer -> HomeStatus.WAITING_FOR_PLAYER
        else -> HomeStatus.WAITING_FOR_SESSION
    }
    val (statusTitle, statusMessage) = when (status) {
        HomeStatus.LOADING -> "Getting ready" to "Restoring your settings."
        HomeStatus.STOPPED -> "Ready when you are" to "Start kyEQ, then play music in your music app."
        HomeStatus.READY -> if (mode == HomeEqMode.COMPATIBILITY)
            "Compatibility EQ" to "Using this device's available equalizer."
            else "Equalizer on" to "Your saved sound is active."
        HomeStatus.BYPASSED -> "Equalizer bypassed" to "Your settings are saved. Turn EQ on to hear them again."
        HomeStatus.WAITING_FOR_PLAYER -> "Play something you love" to "Open Spotify or YouTube Music to begin."
        HomeStatus.WAITING_FOR_SESSION -> "Waiting for audio" to "Restart playback in your music app to connect the equalizer."
        HomeStatus.MEDIA_ACCESS_NEEDED -> "Connect your music" to "Allow media access for track information and playback controls."
        HomeStatus.UNSUPPORTED_PLAYER -> "This player isn't supported yet" to "Its private audio path cannot be equalized by kyEQ."
        HomeStatus.REMOTE_PLAYBACK -> "Playing on another device" to "kyEQ can control playback, but cannot equalize remote audio."
        HomeStatus.ERROR -> "Equalizer couldn't connect" to "Restart playback to reconnect, or try Compatibility in Settings."
    }
    val controllerAvailable = audio.running && audio.mediaAccess && hasPlayer
    fun supports(action: Long) = controllerAvailable && player.actions and action != 0L
    // Android PlaybackState action bit values; no framework calls are needed for this projection.
    val toggleAction = if (player.playing) 2L else 4L
    val duration = player.durationMs?.takeIf { it > 0 }
    val position = player.positionMs?.takeIf { it >= 0 }?.let {
        if (duration != null) it.coerceAtMost(duration) else it
    }
    val transport = HomeTransport(
        previous = supports(16L), playPause = supports(toggleAction) || supports(512L),
        next = supports(32L), seek = supports(256L) && duration != null && position != null,
        positionMs = position, durationMs = duration,
    )
    val title = when {
        !hasPlayer -> if (liveEffect) "Track information unavailable" else "Your music, tuned."
        player.title.isBlank() || player.title == "No music detected" -> "Track information unavailable"
        else -> player.title
    }
    val artist = when {
        !hasPlayer -> if (liveEffect) "Open your music app to see track details." else "Play music in Spotify or YouTube Music."
        player.artist.isBlank() || player.artist == "Play a track in your music app." -> "Artist unavailable"
        else -> player.artist
    }
    val sourcePackage = player.packageName.takeIf { it.isNotBlank() }
        ?: engine.target?.packageName?.takeIf { liveEffect }
    val external = audio.outputs.devices.map { it.category }.toSet()
    // Inventory cannot prove the physical route of a third-party AudioTrack.
    val connectedOutputLabel = when {
        OutputCategory.BLUETOOTH in external && OutputCategory.USB_AUDIO in external -> "Bluetooth + USB connected"
        OutputCategory.USB_AUDIO in external -> "USB audio connected"
        OutputCategory.BLUETOOTH in external -> "Bluetooth connected"
        else -> null
    }
    return HomePresentation(
        title = title, artist = artist,
        sourceLabel = sourcePackage?.let { TargetPlayers.names[it] ?: "Music app" },
        hasPlayer = hasPlayer, status = status, statusTitle = statusTitle, statusMessage = statusMessage,
        eqMode = mode, bands = bands,
        gainsEditable = stored.loaded && localPlayback && when (mode) {
            HomeEqMode.SPECTRAL -> true
            HomeEqMode.COMPATIBILITY -> usableEffect && bands.isNotEmpty()
            HomeEqMode.UNAVAILABLE -> false
        },
        isProcessing = usableEffect && settings.enabled && engine.enabled,
        eqEnabled = settings.enabled,
        showAutoHeadroom = validSpectral && localPlayback && engine.capabilities.supportsPreamp,
        canUseGraphicPresets = stored.loaded && mode == HomeEqMode.SPECTRAL,
        transport = transport,
        connectedOutputLabel = connectedOutputLabel,
    )
}

private fun frequencyLabel(hz: Float): String {
    val value = if (hz >= 1000f) hz / 1000f else hz
    val number = if (value == value.toInt().toFloat()) value.toInt().toString()
        else String.format(Locale.ROOT, "%.2f", value).trimEnd('0').trimEnd('.')
    return if (hz >= 1000f) number + "k" else number
}
