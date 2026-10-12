package dev.kyeq.poc.core.player.usb

enum class UsbMixerMode { ANDROID, NATIVE_RATE, BIT_PERFECT_REQUEST }

/** Framework PCM representation, not the file's compressed/container format. */
data class PcmFormat(val sampleRate: Int, val encoding: Int, val channelMask: Int,
    val channelCount: Int, val channelIndexMask: Int = 0)
data class MixerFormat(val pcm: PcmFormat, val behavior: Int) {
    val bitPerfect get() = behavior == 1
}
data class UsbOutput(val id: Int, val type: Int, val name: String, val address: String,
    val rates: List<Int>, val encodings: List<Int>, val channels: List<Int>,
    val channelMasks: List<Int>, val mixers: List<MixerFormat> = emptyList(), val queryError: String? = null) {
    val usb get() = type in setOf(11, 12, 22)
}
data class UsbSource(val id: String, val title: String, val mime: String?, val rate: Int?, val bits: Int?)
data class MixerAttempt(val timeMs: Long, val mode: UsbMixerMode, val target: UsbOutput?,
    val source: UsbSource?, val decoded: PcmFormat?, val playback: PcmFormat,
    val requested: MixerFormat? = null, val setResult: Boolean? = null,
    val readback: MixerFormat? = null, val routeRequest: Boolean? = null,
    val routed: UsbOutput? = null, val sessionId: Int? = null,
    val error: String? = null, val dacDisplay: String? = null,
    val audioTrackPlayState: Int? = null, val playedFrames: Long? = null)
data class UsbMixerState(val api: Int, val outputs: List<UsbOutput> = emptyList(),
    val selectedDeviceId: Int? = null, val mode: UsbMixerMode = UsbMixerMode.ANDROID,
    val refreshing: Boolean = false, val serviceConnected: Boolean = false, val transitioning: Boolean = false,
    val attempt: MixerAttempt? = null, val history: List<MixerAttempt> = emptyList(),
    val clearResult: Boolean? = null, val error: String? = null) {
    val selected get() = outputs.firstOrNull { it.id == selectedDeviceId && it.usb }
}

object MixerSelection {
    /** No rate conversion, no guessed channel mask, no unadvertised mixer attributes. */
    fun exact(formats: List<MixerFormat>, playback: PcmFormat, mode: UsbMixerMode): MixerFormat? {
        if (mode == UsbMixerMode.ANDROID) return null
        val behavior = if (mode == UsbMixerMode.BIT_PERFECT_REQUEST) 1 else 0
        return formats.firstOrNull { it.behavior == behavior && it.pcm == playback }
    }

}
