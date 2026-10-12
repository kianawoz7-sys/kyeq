package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*
import org.junit.Assert.*
import org.junit.Test

class ProductionAudioFoundationTest {
    private val spotify = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST)
    private val youtube = SessionTarget(77, "com.google.android.apps.youtube.music", SessionSource.PLAYER_BROADCAST)
    private class RecordingEngine(
        val kind: EngineKind, val events: MutableList<String>,
        var count: Int = if (kind == EngineKind.DYNAMICS_PROCESSING) 10 else 5,
        var control: Boolean = true, var architecture: Boolean = true,
        var channels: Int = 2, var preamp: Boolean = true,
    ) : DiagnosticAudioEngine {
        var state = EngineSnapshot()
        private fun channelValues(gains: List<Float>, input: Float) = if (kind == EngineKind.DYNAMICS_PROCESSING)
            List(channels) { channel -> ChannelReadback(channel, input, gains.mapIndexed { i, gain ->
                SpectralBandReadback(i, GraphicEqDefinition.upperCutoffsHz.getOrElse(i) { 96_000f }, gain, true)
            }) } else emptyList()
        override fun attach(target: SessionTarget): EngineSnapshot {
            events += "attach:$kind:${target.id}:${target.packageName}"
            val centers = if (kind == EngineKind.DYNAMICS_PROCESSING) GraphicEqDefinition.nominalHz
                else listOf(60f,230f,910f,3600f,14000f)
            state = EngineSnapshot(target = target, engineKind = kind, hasControl = control, architectureVerified = architecture,
                implementationUuid = "uuid-$kind", channels = channelValues(List(count) { 0f }, 0f),
                capabilities = AudioCapabilities(bands = List(count) { EqBand(it, (centers[it] * 1000).toInt(), 0) },
                    minMilliBel = -1200, maxMilliBel = 1200, topology = if (kind == EngineKind.DYNAMICS_PROCESSING)
                        GraphicTopology.SPECTRAL_RANGES else GraphicTopology.NATIVE_FIXED_CENTERS,
                    supportsPreamp = kind == EngineKind.DYNAMICS_PROCESSING && preamp, channelCount = channels))
            return state
        }
        override fun configureGraphic(gainsDb: List<Float>, inputGainDb: Float?): EngineSnapshot {
            require(gainsDb.size == count)
            if (kind == EngineKind.NATIVE_EQUALIZER) require(inputGainDb == null)
            events += "params:$kind:${gainsDb.size}:$inputGainDb"
            state = state.copy(capabilities = state.capabilities.copy(bands = state.capabilities.bands.mapIndexed { i, band ->
                band.copy(levelMilliBel = (gainsDb[i] * 100).toInt())
            }), channels = channelValues(gainsDb, inputGainDb ?: 0f), preampDb = inputGainDb)
            return state
        }
        override fun enable(enabled: Boolean): EngineSnapshot { events += "enable:$kind:$enabled"; state = state.copy(enabled = enabled); return state }
        override fun refresh() = state.copy(hasControl = control)
        override fun release(): EngineSnapshot { events += "release:$kind"; state = EngineSnapshot(); return state }
        override fun isolatedGraphicTest(index: Int): EngineSnapshot {
            configureGraphic(List(10) { if (it == index) 6f else 0f }, -9f)
            return enable(true)
        }
    }
    private class Rig(val mutateDp: (RecordingEngine) -> Unit = {}) {
        val events = mutableListOf<String>()
        val instances = mutableListOf<RecordingEngine>()
        val preferred = PreferredAudioEngine { kind ->
            events += "create:$kind"
            RecordingEngine(kind, events).also { if (kind == EngineKind.DYNAMICS_PROCESSING) mutateDp(it); instances += it }
        }
        val sessions = AudioSessionManager(preferred)
    }
    @Test fun preferredDpAttachesPositiveBroadcastAndAutomaticallyAppliesEnabledFlat() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true)
        val s = rig.sessions.open(spotify).engine
        assertEquals(spotify, s.target); assertEquals(10, s.capabilities.graphicBandCount)
        assertEquals(2, s.capabilities.channelCount); assertTrue(s.enabled)
        assertEquals(0f, s.preampDb!!, 0f); assertNull(s.compatibilityReason)
    }
    @Test fun gainEditsPreservePositiveSessionAndNeverRepeatEnableAttachOrRelease() {
        val rig = Rig()
        val attached = rig.sessions.open(spotify).engine
        rig.events.clear()
        for (index in listOf(5, 1, 8)) {
            for (gain in listOf(-6f, 0f, 6f, 12f, 3f)) {
                val settings = FoundationSettings(graphic = GraphicEqSettings(List(10) { if (it == index) gain else 0f }), currentPresetId = null)
                val result = rig.sessions.settingsChanged(settings).engine
                assertEquals(attached.target, result.target)
                assertEquals(attached.attachmentGeneration, result.attachmentGeneration)
                assertTrue(result.enabled)
            }
        }
        assertFalse(rig.events.any { it.startsWith("enable:") || it.startsWith("attach:") ||
            it.startsWith("release:") || it.startsWith("create:") })
    }
    @Test fun eachRejectedCapabilityUsesTruthfulNativeAndReleasesDpBeforeNativeConstruction() {
        val variants: List<(RecordingEngine) -> Unit> = listOf(
            { it.control = false }, { it.count = 5 }, { it.architecture = false },
            { it.channels = 0 }, { it.preamp = false })
        variants.forEach { mutate ->
            val rig = Rig(mutate)
            val s = rig.sessions.open(spotify).engine
            assertEquals(EngineKind.NATIVE_EQUALIZER, s.engineKind)
            assertEquals(spotify, s.target); assertEquals(5, s.capabilities.graphicBandCount)
            assertFalse(s.capabilities.supportsPreamp); assertFalse(s.capabilities.supportsParametricEq)
            assertNotNull(s.compatibilityReason); assertNotNull(s.preferredFailure)
            assertTrue(rig.events.indexOf("release:DYNAMICS_PROCESSING") < rig.events.indexOf("create:NATIVE_EQUALIZER"))
            assertTrue(rig.events.contains("params:NATIVE_EQUALIZER:5:null"))
            assertFalse(rig.events.any { it.startsWith("params:NATIVE_EQUALIZER:10") })
        }
    }
    @Test fun unavailableDpFactoryDoesNotCrashAndBothUnavailableEffectsExposeError() {
        val native = RecordingEngine(EngineKind.NATIVE_EQUALIZER, mutableListOf())
        val preferred = PreferredAudioEngine { if (it == EngineKind.DYNAMICS_PROCESSING) throw UnsupportedOperationException("OEM") else native }
        val s = preferred.attach(spotify)
        assertEquals(5, s.capabilities.graphicBandCount); assertTrue(s.preferredFailure!!.reason.contains("OEM"))
        val absent = PreferredAudioEngine { throw UnsupportedOperationException("Unavailable") }.attach(spotify)
        assertNotNull(absent.error); assertFalse(absent.canProcess)
    }
    @Test fun zeroNegativeUnknownAndUappSessionsNeverReachEffectFactory() {
        val rig = Rig()
        listOf(spotify.copy(id = 0), spotify.copy(id = -1), spotify.copy(packageName = "unknown"),
            spotify.copy(packageName = "com.extreamsd.usbaudioplayerpro")).forEach { rig.sessions.open(it) }
        assertTrue(rig.events.isEmpty()); assertNull(rig.sessions.state.engine.target)
    }
    @Test fun staleCloseAfterNewIdAndWrongOwnerCloseDoNotReleaseCurrentPlayer() {
        val rig = Rig()
        rig.sessions.open(spotify)
        rig.sessions.open(spotify.copy(id = 99))
        val generation = rig.sessions.state.engine.attachmentGeneration
        assertEquals(99, rig.sessions.close(42, spotify.packageName).engine.target!!.id)
        assertEquals(99, rig.sessions.close(99, youtube.packageName).engine.target!!.id)
        assertEquals(generation, rig.sessions.state.engine.attachmentGeneration)
    }
    @Test fun reusedIdWithNewOwnerIgnoresOldOwnersClose() {
        val rig = Rig()
        rig.sessions.open(spotify)
        val switched = youtube.copy(id = 42)
        rig.sessions.open(switched)
        rig.sessions.playerChanged(youtube.packageName, true)
        assertEquals(switched, rig.sessions.close(42, spotify.packageName).engine.target)
    }
    @Test fun playerSwitchUsesRegisteredNewSessionAndReleasesPreviousEffectFirst() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true)
        rig.sessions.open(spotify)
        rig.sessions.open(youtube)
        assertEquals(spotify, rig.sessions.state.engine.target)
        rig.events.clear()
        assertEquals(youtube, rig.sessions.playerChanged(youtube.packageName, true).engine.target)
        assertTrue(rig.events.indexOf("release:DYNAMICS_PROCESSING") < rig.events.indexOf("create:DYNAMICS_PROCESSING"))
    }
    @Test fun closeReleasesAndFreshOpenReacquiresButStopClearsAllKnownSessions() {
        val rig = Rig()
        rig.sessions.open(spotify)
        assertNull(rig.sessions.close(42, spotify.packageName).engine.target)
        assertEquals(spotify.copy(id = 55), rig.sessions.open(spotify.copy(id = 55)).engine.target)
        assertTrue(rig.sessions.stop().sessions.isEmpty())
        assertNull(rig.sessions.playerChanged(spotify.packageName, true).engine.target)
        assertNull(rig.sessions.restoreSettings().engine.target)
    }
    @Test fun disappearingControllerReleasesAndDoesNotReuseItsDeadRegistryEntry() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true)
        rig.sessions.open(spotify)
        assertNull(rig.sessions.playerChanged("", false).engine.target)
        assertTrue(rig.sessions.state.sessions.isEmpty())
        assertNull(rig.sessions.playerChanged(spotify.packageName, true).engine.target)
    }
    @Test fun controlLossIsRememberedAndPlaybackRestartRetriesOnlyKnownPositiveSession() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true)
        rig.sessions.open(spotify)
        rig.instances.last().control = false
        assertFalse(rig.sessions.refresh().engine.canProcess)
        assertNotNull(rig.sessions.refresh().engine.error)
        rig.sessions.playerChanged(spotify.packageName, false)
        assertTrue(rig.sessions.playerChanged(spotify.packageName, true).engine.canProcess)
        assertEquals(spotify, rig.sessions.state.engine.target)
    }
    @Test fun savedTenGainsHeadroomAndBypassAreRestoredOnEveryNewPlayerSession() {
        val rig = Rig()
        val gains = listOf(6f,1f,-2f,0f,0f,3f,0f,-4f,0f,2f)
        val saved = FoundationSettings(enabled = false, graphic = GraphicEqSettings(gains, PreampSettings(3f, 2f)), currentPresetId = null)
        rig.sessions.settingsChanged(saved)
        for (id in listOf(42, 98)) {
            val s = rig.sessions.open(spotify.copy(id = id)).engine
            assertFalse(s.enabled); assertEquals(-11f, s.preampDb!!, 0f)
            s.channels.forEach { assertEquals(gains, it.bands.map { band -> band.gainDb }) }
        }
    }
    @Test fun explicitNativeRestoresOnlyMatchingActualNativeLayoutAndNeverTenGains() {
        val rig = Rig()
        val native = NativeEqSettings(listOf(60_000,230_000,910_000,3_600_000,14_000_000), listOf(1f,2f,3f,4f,5f))
        rig.sessions.settingsChanged(FoundationSettings(backendPreference = BackendPreference.NATIVE_COMPATIBILITY, native = native))
        val s = rig.sessions.open(spotify).engine
        assertEquals(EngineKind.NATIVE_EQUALIZER, s.engineKind)
        assertEquals(listOf(100,200,300,400,500), s.capabilities.bands.map { it.levelMilliBel })
        assertNull(s.preampDb)
    }
    @Test fun fallbackKeepsTenRangeSettingsUnmappedAndPresetsRenamesDoNotRewriteAudio() {
        val rig = Rig { it.architecture = false }
        val saved = PresetCatalog.save(FoundationSettings(graphic = GraphicEqSettings(List(10) { 4f }), currentPresetId = null), "Daily", "custom")
        rig.sessions.settingsChanged(saved)
        val s = rig.sessions.open(spotify).engine
        assertTrue(s.capabilities.bands.all { it.levelMilliBel == 0 })
        rig.events.clear()
        rig.sessions.settingsChanged(PresetCatalog.rename(saved, "custom", "Travel"))
        assertTrue(rig.events.isEmpty())
    }
    @Test fun hiddenDiagnosticVectorDoesNotOverwriteSavedEqAndBackRestoresIt() {
        val rig = Rig()
        val saved = FoundationSettings(enabled = false, graphic = GraphicEqSettings(List(10) { 2f }), currentPresetId = null)
        rig.sessions.settingsChanged(saved); rig.sessions.open(spotify)
        assertTrue(rig.sessions.diagnostic { it.isolatedGraphicTest(5) }.engine.enabled)
        val restored = rig.sessions.restoreSettings().engine
        assertFalse(restored.enabled); assertEquals(-5f, restored.preampDb!!, 0f)
        assertTrue(restored.capabilities.bands.all { it.levelMilliBel == 200 })
    }
    @Test fun missingMetadataDoesNotCloseWorkingAudioAndFreshOpenCanSwitchPlayer() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true); rig.sessions.open(spotify)
        assertEquals(spotify, rig.sessions.metadataUnavailable().engine.target)
        assertEquals(youtube, rig.sessions.open(youtube).engine.target)
        assertEquals(youtube, rig.sessions.playerChanged(youtube.packageName, true).engine.target)
    }
    @Test fun confirmedControllerDeathAfterMetadataFailureStillReleasesItsSession() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true); rig.sessions.open(spotify)
        rig.sessions.metadataUnavailable()
        assertNull(rig.sessions.playerChanged("", false).engine.target)
        assertTrue(rig.sessions.state.sessions.isEmpty())
    }
    @Test fun broadcastCanAttachBeforeFirstMetadataControllerAppears() {
        val rig = Rig()
        rig.sessions.open(spotify)
        assertEquals(spotify, rig.sessions.playerChanged("", false).engine.target)
        assertEquals(spotify, rig.sessions.playerChanged(spotify.packageName, true).engine.target)
    }

    @Test fun metadataRecoveryCanReacquireFailedEffectOnStillOpenSameSession() {
        val rig = Rig()
        rig.sessions.playerChanged(spotify.packageName, true); rig.sessions.open(spotify)
        rig.instances.last().control = false; rig.sessions.refresh()
        rig.sessions.metadataUnavailable()
        assertTrue(rig.sessions.playerChanged(spotify.packageName, true).engine.canProcess)
        assertEquals(spotify, rig.sessions.state.engine.target)
    }

}
