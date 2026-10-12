package dev.kyeq.poc.core.model

import dev.kyeq.poc.core.audio.GraphicExperiment
import org.junit.Assert.*
import org.junit.Test

class GraphicComparisonTest {
    private fun boost(index: Int = 0): EngineSnapshot {
        val channels = (0..1).map { ch ->
            ChannelReadback(ch, -9f, (0..9).map { band ->
                SpectralBandReadback(band, GraphicExperiment.upperCutoffsHz[band], if (band == index) 6f else 0f, true)
            })
        }
        return EngineSnapshot(
            target = SessionTarget(42, "com.spotify.music", SessionSource.PLAYER_BROADCAST),
            engineKind = EngineKind.DYNAMICS_PROCESSING, attachmentGeneration = 1,
            architectureVerified = true, hasControl = true, enabled = true, preampDb = -9f,
            channels = channels, capabilities = AudioCapabilities(
                bands = (0..9).map { EqBand(it, (GraphicExperiment.centersHz[it] * 1000).toInt(), if (it == index) 600 else 0) },
                topology = GraphicTopology.SPECTRAL_RANGES,
            ),
        )
    }
    @Test fun matchedFlatOutcomeRetainsTheSelectedRangeAndOriginalBoost() {
        val boosted = boost(3)
        val comparison = GraphicComparison(3, boosted, "com.spotify.music", "internal inventory")
        val flat = boosted.copy(channels = boosted.channels.map { channel ->
            channel.copy(bands = channel.bands.map { it.copy(gainDb = 0f) })
        })
        assertTrue(comparison.matchesContext(flat, "com.spotify.music", "internal inventory"))
        assertEquals(GraphicComparisonMode.MATCHED_FLAT, comparison.mode(flat))
        val result = RangeListeningResult("manual time", comparison, "Heard change", "internal speaker",
            comparison.mode(flat), flat)
        assertEquals(3, result.comparison.rangeIndex)
        assertEquals(6f, result.comparison.boostSnapshot.channels[0].bands[3].gainDb, 0.001f)
        assertEquals(0f, result.observedSnapshot.channels[0].bands[3].gainDb, 0.001f)
        assertTrue(result.comparison.isSpotifyBroadcastPath)
    }
    @Test fun staleSessionBackendPlayerAndOutputCannotRecordAgainstTheOldTrial() {
        val boosted = boost()
        val comparison = GraphicComparison(0, boosted, "com.spotify.music", "internal inventory")
        assertFalse(comparison.matchesContext(boosted.copy(attachmentGeneration = 2), "com.spotify.music", "internal inventory"))
        assertFalse(comparison.matchesContext(boosted.copy(engineKind = EngineKind.NATIVE_EQUALIZER), "com.spotify.music", "internal inventory"))
        assertFalse(comparison.matchesContext(boosted, "com.google.android.apps.youtube.music", "internal inventory"))
        assertFalse(comparison.matchesContext(boosted, "com.spotify.music", "USB connected"))
        assertFalse(comparison.copy(boostSnapshot = boosted.copy(target = boosted.target!!.copy(source = SessionSource.MANUAL_DIAGNOSTIC)))
            .isSpotifyBroadcastPath)
    }
    @Test fun bypassIsDistinguishedFromMatchedFlatAndBoostedRange() {
        val boosted = boost(9)
        val comparison = GraphicComparison(9, boosted, "com.spotify.music", "internal inventory")
        assertEquals(GraphicComparisonMode.BOOSTED_RANGE, comparison.mode(boosted))
        assertEquals(GraphicComparisonMode.BYPASS, comparison.mode(boosted.copy(enabled = false)))
        assertEquals(GraphicComparisonMode.OTHER, comparison.mode(boosted.copy(channels = boosted.channels.map { it.copy(inputGainDb = 0f) })))
    }
}
