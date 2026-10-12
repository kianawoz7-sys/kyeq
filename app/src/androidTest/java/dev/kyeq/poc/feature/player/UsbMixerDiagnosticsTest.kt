package dev.kyeq.poc.feature.player

import android.media.AudioAttributes
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.core.player.usb.*
import dev.kyeq.poc.feature.probe.UsbMixerScreen
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import kotlinx.coroutines.*

class UsbMixerDiagnosticsTest {
    @get:Rule val compose=createComposeRule()
    private val context=InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun absentUsbCannotArmExperimentalOutputAndJsonDoesNotClaimVerification() {
        val mixer=UsbMixerController(context);mixer.refresh();mixer.selectDevice(-1)
        mixer.requestMode(UsbMixerMode.NATIVE_RATE)
        assertEquals(UsbMixerMode.ANDROID,mixer.state.value.mode)
        assertNotNull(mixer.state.value.error)
        assertFalse(JSONObject(mixer.json()).getBoolean("productBitPerfectVerified"))
        val format=PcmFormat(44100,2,12,2)
        assertNull(mixer.beforeTrack(format,AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()))
        assertNull(mixer.state.value.attempt?.setResult)
        mixer.close()
    }
    @Test fun nativeRateControlRequiresARealAdvertisedUsbMixer() {
        compose.setContent {UsbMixerScreen(onBack={})}
        compose.onNodeWithText("USB preferred mixer · experimental").assertExists()
        compose.onNodeWithText("USB Native Rate · DEFAULT request").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Export USB JSON").performScrollTo().assertExists()
    }
    @Test fun mixerCleanupWaitsForActualAsynchronousTrackRelease()=runBlocking {
        val mixer=UsbMixerController(context)
        val track=android.media.AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).build()).setAudioFormat(android.media.AudioFormat.Builder()
            .setSampleRate(48000).setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_STEREO).build())
            .setBufferSizeInBytes(8192).build()
        try {
            mixer.trackCreated(track,null)
            assertNull("A live track must not be mistaken for a released track",
                withTimeoutOrNull(120) { mixer.awaitTrackRelease() })
            track.release()
            assertTrue(mixer.awaitTrackRelease())
        } finally {if(track.state!=android.media.AudioTrack.STATE_UNINITIALIZED) track.release();mixer.close()}
    }
}
