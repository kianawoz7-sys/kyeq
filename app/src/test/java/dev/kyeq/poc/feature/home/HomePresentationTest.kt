package dev.kyeq.poc.feature.home

import dev.kyeq.poc.core.audio.SessionState
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.core.storage.StoredFoundation
import org.junit.Assert.*
import org.junit.Test

class HomePresentationTest {
    @Test fun failedAutomaticNativeFallbackHasNoInventedTenControls() {
        val model = state(engine = native().copy(capabilities = AudioCapabilities(), hasControl = false,
            error = "Native creation failed")).toHomePresentation()
        assertEquals(HomeEqMode.COMPATIBILITY, model.eqMode)
        assertTrue(model.bands.isEmpty())
        assertFalse(model.canUseGraphicPresets)
        assertFalse(model.isProcessing)
    }
    private val spotify = PlayerSnapshot(packageName = "com.spotify.music", title = "Song", artist = "Artist",
        playing = true, actions = 2L or 16L or 32L or 256L, positionMs = 42_000L, durationMs = 180_000L)
    private val nativeCenters = listOf(60_000, 230_000, 910_000, 3_600_000, 14_000_000)
    private fun dp(enabled: Boolean = true) = EngineSnapshot(
        target = SessionTarget(77, "com.spotify.music", SessionSource.PLAYER_BROADCAST),
        engineKind = EngineKind.DYNAMICS_PROCESSING, architectureVerified = true, hasControl = true, enabled = enabled,
        capabilities = AudioCapabilities(
            bands = GraphicEqDefinition.nominalHz.mapIndexed { i, hz -> EqBand(i, (hz * 1000).toInt(), 0) },
            minMilliBel = -1200, maxMilliBel = 1200, supportsPreamp = true,
            topology = GraphicTopology.SPECTRAL_RANGES, channelCount = 2,
        ),
    )
    private fun native() = dp().copy(engineKind = EngineKind.NATIVE_EQUALIZER,
        architectureVerified = false, compatibilityReason = "OEM implementation rejected DP config.",
        capabilities = AudioCapabilities(bands = nativeCenters.mapIndexed { i, hz -> EqBand(i, hz, i * 100) },
            minMilliBel = -1500, maxMilliBel = 1500, topology = GraphicTopology.NATIVE_FIXED_CENTERS))
    private fun state(
        engine: EngineSnapshot = dp(),
        settings: FoundationSettings = FoundationSettings(),
        player: PlayerSnapshot = spotify,
        running: Boolean = true,
        access: Boolean = true,
    ) = FoundationState(StoredFoundation(settings = settings, loaded = true),
        AudioRuntimeState(running = running, mediaAccess = access, player = player, session = SessionState(engine)))

    @Test fun verifiedDpHasTenIndependentStoredGainsAndRealHeadroomAvailability() {
        val gains = List(10) { it.toFloat() - 4f }
        val model = state(settings = FoundationSettings(graphic = GraphicEqSettings(gains), currentPresetId = null))
            .toHomePresentation()
        assertEquals(HomeEqMode.SPECTRAL, model.eqMode)
        assertEquals(listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k"), model.bands.map { it.label })
        assertEquals(gains, model.bands.map { it.gainDb })
        assertTrue(model.bands.all { it.minDb == -12f && it.maxDb == 12f })
        assertTrue(model.isProcessing); assertTrue(model.showAutoHeadroom); assertTrue(model.canUseGraphicPresets)
        assertEquals(HomeStatus.READY, model.status)
    }
    @Test fun automaticFallbackUsesActualNativeBandsReadbackAndNoTenBandPresetOrPreamp() {
        val model = state(engine = native(),
            settings = FoundationSettings(graphic = GraphicEqSettings(List(10) { 8f }), currentPresetId = null))
            .toHomePresentation()
        assertEquals(HomeEqMode.COMPATIBILITY, model.eqMode)
        assertEquals(listOf("60", "230", "910", "3.6k", "14k"), model.bands.map { it.label })
        assertEquals(listOf(0f, 1f, 2f, 3f, 4f), model.bands.map { it.gainDb })
        assertEquals(nativeCenters.map { it / 1000f }, model.bands.map { it.frequencyHz })
        assertFalse(model.showAutoHeadroom); assertFalse(model.canUseGraphicPresets)
        assertEquals("Compatibility EQ", model.statusTitle)
        assertFalse(model.statusMessage.contains("OEM"))
    }
    @Test fun savedNativeGainsApplyOnlyToExactlyMatchingLayoutAndRespectDeviceAndProductLimits() {
        val narrow = native().copy(capabilities = native().capabilities.copy(minMilliBel = -400, maxMilliBel = 600))
        val saved = NativeEqSettings(nativeCenters, listOf(-12f, 12f, 1f, 2f, 3f))
        val matching = state(engine = narrow, settings = FoundationSettings(native = saved)).toHomePresentation()
        assertEquals(listOf(-4f, 6f, 1f, 2f, 3f), matching.bands.map { it.gainDb })
        assertTrue(matching.bands.all { it.minDb == -4f && it.maxDb == 6f })
        val changedLayout = saved.copy(centersMilliHz = listOf(61_000) + nativeCenters.drop(1))
        val mismatch = state(engine = narrow, settings = FoundationSettings(native = changedLayout)).toHomePresentation()
        assertEquals(listOf(0f, 1f, 2f, 3f, 4f), mismatch.bands.map { it.gainDb })
    }
    @Test fun forcedNativeBeforeAttachmentNeverShowsTenSavedSliders() {
        val model = state(engine = EngineSnapshot(), settings = FoundationSettings(
            backendPreference = BackendPreference.NATIVE_COMPATIBILITY)).toHomePresentation()
        assertEquals(HomeEqMode.COMPATIBILITY, model.eqMode)
        assertTrue(model.bands.isEmpty()); assertFalse(model.gainsEditable)
        assertFalse(model.isProcessing); assertFalse(model.showAutoHeadroom)
    }
    @Test fun absentPositiveSessionAllowsSavedGraphicEditingWithoutClaimingProcessing() {
        val model = state(engine = dp().copy(target = null)).toHomePresentation()
        assertEquals(HomeStatus.WAITING_FOR_SESSION, model.status)
        assertEquals(10, model.bands.size); assertTrue(model.gainsEditable)
        assertFalse(model.isProcessing); assertFalse(model.showAutoHeadroom)
        assertFalse(state(engine = dp().copy(target = dp().target!!.copy(id = 0))).toHomePresentation().isProcessing)
    }
    @Test fun bypassKeepsGainsAndStoppedServiceNeverEnablesTransportOrClaimsProcessing() {
        val gains = List(10) { 2f }
        val settings = FoundationSettings(enabled = false, graphic = GraphicEqSettings(gains), currentPresetId = null)
        val bypassed = state(engine = dp(false), settings = settings).toHomePresentation()
        assertEquals(HomeStatus.BYPASSED, bypassed.status); assertFalse(bypassed.eqEnabled)
        assertFalse(bypassed.isProcessing); assertEquals(gains, bypassed.bands.map { it.gainDb })
        val stopped = state(running = false).toHomePresentation()
        assertEquals(HomeStatus.STOPPED, stopped.status); assertFalse(stopped.isProcessing)
        assertFalse(stopped.transport.playPause); assertFalse(stopped.transport.previous)
        assertFalse(stopped.transport.next); assertFalse(stopped.transport.seek)
    }
    @Test fun transportRequiresAdvertisedActionsAndSeekNeedsMeaningfulPositionAndDuration() {
        val basic = state(player = spotify.copy(actions = 2L, positionMs = null)).toHomePresentation().transport
        assertTrue(basic.playPause); assertFalse(basic.previous); assertFalse(basic.next); assertFalse(basic.seek)
        val playingWithOnlyPlay = state(player = spotify.copy(actions = 4L)).toHomePresentation().transport
        assertFalse(playingWithOnlyPlay.playPause)
        assertTrue(state(player = spotify.copy(actions = 512L)).toHomePresentation().transport.playPause)
        assertTrue(state(player = spotify.copy(playing = false, actions = 4L)).toHomePresentation().transport.playPause)
        val unknownDuration = state(player = spotify.copy(durationMs = 0)).toHomePresentation().transport
        assertFalse(unknownDuration.seek); assertNull(unknownDuration.durationMs)
        val capped = state(player = spotify.copy(positionMs = 300_000)).toHomePresentation().transport
        assertTrue(capped.seek); assertEquals(180_000L, capped.positionMs)
    }
    @Test fun metadataWithoutAudioIsWaitingAndMissingMediaAccessDoesNotHideAlreadyLiveEffect() {
        assertEquals(HomeStatus.WAITING_FOR_PLAYER,
            state(engine = EngineSnapshot(), player = PlayerSnapshot()).toHomePresentation().status)
        assertEquals(HomeStatus.MEDIA_ACCESS_NEEDED,
            state(engine = EngineSnapshot(), access = false).toHomePresentation().status)
        val attachedWithoutMetadata = state(access = false, player = PlayerSnapshot()).toHomePresentation()
        assertTrue(attachedWithoutMetadata.isProcessing)
        assertEquals("Spotify", attachedWithoutMetadata.sourceLabel)
        assertEquals("Track information unavailable", attachedWithoutMetadata.title)
        assertFalse(attachedWithoutMetadata.transport.playPause)
    }
    @Test fun privateAndRemotePlayersNeverGetAnActiveEqClaimButRemoteTransportCanWork() {
        val uapp = state(player = spotify.copy(packageName = "com.extreamsd.usbaudioplayerpro")).toHomePresentation()
        assertEquals(HomeStatus.UNSUPPORTED_PLAYER, uapp.status)
        assertFalse(uapp.isProcessing); assertFalse(uapp.gainsEditable); assertFalse(uapp.showAutoHeadroom)
        val remote = state(player = spotify.copy(remotePlayback = true)).toHomePresentation()
        assertEquals(HomeStatus.REMOTE_PLAYBACK, remote.status); assertFalse(remote.isProcessing)
        assertTrue(remote.transport.playPause); assertFalse(remote.showAutoHeadroom)
    }
    @Test fun controlFailureHasQuietErrorAndInventoryDoesNotBecomeARouteClaim() {
        val failing = state(engine = dp().copy(error = "Native implementation UUID failed", hasControl = false))
            .toHomePresentation()
        assertEquals(HomeStatus.ERROR, failing.status); assertFalse(failing.isProcessing)
        assertFalse(failing.statusMessage.contains("UUID"))
        val connected = state().let { it.copy(audio = it.audio.copy(outputs = OutputInformation(devices = listOf(
            OutputDevice(1, "Internal", 2, OutputCategory.DEFAULT_INTERNAL),
            OutputDevice(2, "DC07 Pro", 22, OutputCategory.USB_AUDIO),
        )))) }.toHomePresentation()
        assertEquals("USB audio connected", connected.connectedOutputLabel)
        assertNull(state().toHomePresentation().connectedOutputLabel)
    }
    @Test fun partialMetadataHasReadableNonInventedFallbacksAndLoadingIsExplicit() {
        val partial = state(player = spotify.copy(title = "", artist = "")).toHomePresentation()
        assertEquals("Track information unavailable", partial.title)
        assertEquals("Artist unavailable", partial.artist)
        assertEquals(HomeStatus.LOADING, FoundationState().toHomePresentation().status)
    }
}
