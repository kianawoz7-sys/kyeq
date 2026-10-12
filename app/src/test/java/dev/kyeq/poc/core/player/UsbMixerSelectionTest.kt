package dev.kyeq.poc.core.player

import dev.kyeq.poc.core.player.usb.*
import org.junit.Assert.*
import org.junit.Test

class UsbMixerSelectionTest {
    private val stereo = PcmFormat(44100, 2, 12, 2)
    @Test fun onlyExactAdvertisedDefaultFormatIsSelected() {
        val formats = listOf(MixerFormat(stereo.copy(sampleRate=48000), 0), MixerFormat(stereo.copy(encoding=22), 0),
            MixerFormat(stereo.copy(channelMask=4,channelCount=1), 0), MixerFormat(stereo,1), MixerFormat(stereo,0))
        assertEquals(formats.last(), MixerSelection.exact(formats, stereo, UsbMixerMode.NATIVE_RATE))
        assertNull(MixerSelection.exact(formats.dropLast(1), stereo, UsbMixerMode.NATIVE_RATE))
    }
    @Test fun matchingDefaultNeverImpliesBitPerfect() {
        assertNull(MixerSelection.exact(listOf(MixerFormat(stereo,0)), stereo, UsbMixerMode.BIT_PERFECT_REQUEST))
        assertNotNull(MixerSelection.exact(listOf(MixerFormat(stereo,1)), stereo, UsbMixerMode.BIT_PERFECT_REQUEST))
    }
    @Test fun noInventedFormatsOrRequestsInNormalOutput() {
        assertNull(MixerSelection.exact(emptyList(), stereo, UsbMixerMode.NATIVE_RATE))
        assertNull(MixerSelection.exact(listOf(MixerFormat(stereo,0)), stereo, UsbMixerMode.ANDROID))
        assertNull(MixerSelection.exact(listOf(MixerFormat(stereo.copy(channelIndexMask=3),0)), stereo, UsbMixerMode.NATIVE_RATE))
    }
}
