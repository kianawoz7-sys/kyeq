package dev.kyeq.poc.core.player.usb

import android.content.Context
import android.media.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import dev.kyeq.poc.core.player.LocalSong
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/** Transient diagnostic mode. AudioTrack ownership/release remains with Media3. */
class UsbMixerController(context: Context) {
    private val manager = context.applicationContext.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val mutable = MutableStateFlow(UsbMixerState(Build.VERSION.SDK_INT))
    val state = mutable.asStateFlow()
    private var restart: (((Boolean) -> Unit) -> Unit)? = null
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var cleanupJob: Job? = null
    private val ownedTracks = mutableListOf<AudioTrack>()
    private var preferredDevice: AudioDeviceInfo? = null
    private var preferredAttributes: AudioAttributes? = null
    private var tracked: AudioTrack? = null
    private var routeListener: AudioRouting.OnRoutingChangedListener? = null
    private var routeConfirmed = false
    private var trackStartedMs = 0L
    private var decoded: PcmFormat? = null
    private var source: UsbSource? = null
    private var mixerListener: AudioManager.OnPreferredMixerAttributesChangedListener? = null
    private val callback = object: AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { refresh() }
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            synchronized(this@UsbMixerController) {
                if (removedDevices.any { it.id == mutable.value.selectedDeviceId } && mutable.value.mode != UsbMixerMode.ANDROID)
                    fail("Selected USB device disconnected; returning to Android output.")
            }
            refresh()
        }
    }

    @Synchronized fun bind(restartPlayback: ((Boolean) -> Unit) -> Unit) {
        cleanupJob?.cancel()
        restart = restartPlayback
        manager.registerAudioDeviceCallback(callback, main)
        if (Build.VERSION.SDK_INT >= 34) registerMixerListener()
        mutable.update { it.copy(serviceConnected = true) }
    }
    @RequiresApi(34) private fun registerMixerListener() {
        mixerListener = AudioManager.OnPreferredMixerAttributesChangedListener { attributes, device, mixer ->
            synchronized(this) {
                if (device.id == preferredDevice?.id && attributes == preferredAttributes) {
                    mutable.update { it.copy(attempt = it.attempt?.copy(readback = mixer?.model())) }
                    val requested = mutable.value.attempt?.requested
                    if (requested != null && mixer?.model() != requested && mutable.value.mode != UsbMixerMode.ANDROID)
                        fail("Preferred mixer changed or was cleared by Android; returning to Android output.")
                }
            }
        }
        manager.addOnPreferredMixerAttributesChangedListener(contextExecutor(), mixerListener!!)
    }
    private fun contextExecutor() = java.util.concurrent.Executor { main.post(it) }

    @Synchronized fun refresh() {
        mutable.update { it.copy(refreshing = true) }
        try {
            val outputs = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { device ->
                val model = device.model()
                if (Build.VERSION.SDK_INT >= 34 && model.usb) try {
                    model.copy(mixers = manager.getSupportedMixerAttributes(device).map { it.model() })
                } catch (e: Exception) { model.copy(queryError = e.toString()) } else model
            }
            val old = mutable.value.selectedDeviceId
            // Match the product name, never assume that the first connected USB is DC07 Pro.
            val selected = old?.takeIf { id -> outputs.any { it.id == id && it.usb } }
                ?: outputs.singleOrNull { it.usb && it.name.contains("DC07", ignoreCase = true) }?.id
            mutable.update { it.copy(outputs = outputs, selectedDeviceId = selected, refreshing = false) }
        } catch (e: Exception) { mutable.update { it.copy(refreshing = false, error = "Output query failed: $e") } }
    }

    @Synchronized fun selectDevice(id: Int) {
        if (mutable.value.mode != UsbMixerMode.ANDROID) requestMode(UsbMixerMode.ANDROID)
        mutable.update { it.copy(selectedDeviceId = id.takeIf { value -> it.outputs.any { d -> d.id == value && d.usb } }) }
    }
    @Synchronized fun requestMode(mode: UsbMixerMode) {
        if (mutable.value.transitioning) return
        if(mode==UsbMixerMode.BIT_PERFECT_REQUEST) {
            mutable.update { it.copy(error="BIT_PERFECT is not exposed by the tested Infinix/DC07 Pro. This prototype uses the stock Media3 sink for native-rate only; its PCM ramp prevents a bit-perfect claim.") }
            return
        }
        if (mode != UsbMixerMode.ANDROID) {
            val selected = mutable.value.selected
            val behavior = if (mode == UsbMixerMode.BIT_PERFECT_REQUEST) 1 else 0
            if (Build.VERSION.SDK_INT < 34 || selected == null || selected.mixers.none { it.behavior == behavior }) {
                mutable.update { it.copy(error = "No selected USB device advertises this mixer behavior on API 34+.") }; return
            }
            if (restart == null) { mutable.update { it.copy(error = "Local playback service is not connected.") }; return }
        }
        if (mode == mutable.value.mode && preferredDevice == null) return
        transition(mode, null)
    }

    /** Media3 releases AudioTrack asynchronously. Stop, await real release, then clear/change mixer. */
    private fun transition(mode: UsbMixerMode, reason: String?) {
        if (mutable.value.transitioning) return
        cleanupJob?.cancel()
        mutable.update { it.copy(transitioning = true, error = reason,
            attempt = it.attempt?.let { attempt -> if (reason == null) attempt else attempt.copy(error = reason) }) }
        val complete: (Boolean) -> Unit = { released ->
            synchronized(this) {
                if (released) {
                    archive(); clear(); forgetTrack()
                    mutable.update { it.copy(mode = mode, transitioning = false,
                        attempt = if (reason == null) null else it.attempt, error = reason ?: it.error) }
                } else {
                    mutable.update { it.copy(mode = UsbMixerMode.ANDROID, transitioning = false,
                        error = "AudioTrack release timed out; mixer was not cleared while a track remained live.") }
                    stopped()
                }
            }
        }
        restart?.let { action -> main.post { action(complete) } } ?: complete(tracksReleased())
    }

    @Synchronized private fun tracksReleased(): Boolean {
        // Public state becomes UNINITIALIZED after Media3's asynchronous AudioTrack.release().
        ownedTracks.removeAll { runCatching { it.state == AudioTrack.STATE_UNINITIALIZED }.getOrDefault(false) }
        return ownedTracks.isEmpty()
    }
    suspend fun awaitTrackRelease(): Boolean = withTimeoutOrNull(3000) {
        while (!tracksReleased()) delay(20)
        true
    } ?: false
    @Synchronized fun source(song: LocalSong?) {
        source = song?.let { UsbSource(it.id, it.displayTitle, it.mimeType, it.sampleRateHz, it.bitDepth) }
        mutable.update { it.copy(attempt = it.attempt?.let { attempt ->
            if(attempt.source?.id==source?.id) attempt.copy(source=source) else attempt
        }) }
    }
    @Synchronized fun decoded(format: PcmFormat?) { decoded = format }

    /** Called BEFORE AudioTrack creation with the actual sink output, not compressed input metadata. */
    @Synchronized fun beforeTrack(format: PcmFormat, attributes: AudioAttributes): AudioDeviceInfo? {
        archive(); forgetTrack()
        val mode = mutable.value.mode
        val selected = mutable.value.selected
        val requested = MixerSelection.exact(selected?.mixers.orEmpty(), format, mode)
        mutable.update { it.copy(attempt = MixerAttempt(System.currentTimeMillis(), mode, selected, source, decoded, format, requested)) }
        if (mode == UsbMixerMode.ANDROID) return null
        val reason = when {
            Build.VERSION.SDK_INT < 34 -> "Preferred mixer APIs require Android 14/API 34."
            attributes.usage != AudioAttributes.USAGE_MEDIA -> "AudioTrack is not USAGE_MEDIA."
            selected == null -> "Selected USB output is unavailable."
            source?.rate != null && source?.rate != format.sampleRate -> "Source rate and actual AudioTrack rate differ; native-rate request refused."
            mode == UsbMixerMode.BIT_PERFECT_REQUEST -> "Stock Media3 PCM ramp prevents a bit-perfect playback claim."
            else -> null
        } ?: if (requested == null) "No advertised ${mode.name} mixer exactly matches the actual Media3 PCM output. No format was guessed or relabeled." else null
        if (reason != null) { fail(reason); return null }
        if (Build.VERSION.SDK_INT >= 34) return apply(requested!!, attributes, selected!!.id)
        return null
    }

    @RequiresApi(34) private fun apply(requested: MixerFormat, attributes: AudioAttributes, id: Int): AudioDeviceInfo? {
        try {
            val device = manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == id }
                ?: throw IllegalStateException("USB output disappeared.")
            val actual = manager.getSupportedMixerAttributes(device).firstOrNull { it.model() == requested }
                ?: throw IllegalStateException("Advertised mixer format disappeared.")
            preferredDevice = device; preferredAttributes = attributes
            val result = manager.setPreferredMixerAttributes(attributes, device, actual)
            val readback = manager.getPreferredMixerAttributes(attributes, device)?.model()
            mutable.update { it.copy(attempt = it.attempt?.copy(setResult = result, readback = readback)) }
            if (!result || readback != requested) {
                fail("Mixer request rejected or preferred readback does not match."); return null
            }
            return device
        } catch (e: Exception) { fail("Preferred mixer request failed: $e"); return null }
    }

    @Synchronized fun trackCreated(track: AudioTrack, target: AudioDeviceInfo?) {
        cleanupJob?.cancel()
        ownedTracks.add(track)
        tracked = track
        routeConfirmed = false; trackStartedMs = android.os.SystemClock.elapsedRealtime()
        val routeResult = target?.let { track.setPreferredDevice(it) }
        mutable.update { it.copy(attempt = it.attempt?.copy(playback = track.format.model(),
            sessionId = track.audioSessionId, routeRequest = routeResult)) }
        if (target != null && (routeResult != true || track.format.model() != mutable.value.attempt?.requested?.pcm)) {
            track.setPreferredDevice(null)
            fail("AudioTrack format or preferred-device routing was rejected.")
        }
        val listener = AudioRouting.OnRoutingChangedListener { routing ->
            synchronized(this) {
                if (routing === tracked) checkRoute(track)
            }
        }
        routeListener = listener; track.addOnRoutingChangedListener(listener, main)
        // getRoutedDevice is meaningful only after playback starts, so also check from service ticks.
    }
    @Synchronized fun checkRoute() { tracked?.let { runCatching { checkRoute(it) } } }
    private fun checkRoute(track: AudioTrack) {
        val device = track.routedDevice
        mutable.update { it.copy(attempt = it.attempt?.copy(routed = device?.model() ?: it.attempt.routed,
            audioTrackPlayState=track.playState,playedFrames=track.playbackHeadPosition.toLong() and 0xffffffffL)) }
        if(device?.id==preferredDevice?.id && device!=null) routeConfirmed=true
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING && device != null &&
            mutable.value.mode != UsbMixerMode.ANDROID && device.id != preferredDevice?.id &&
            (routeConfirmed || android.os.SystemClock.elapsedRealtime()-trackStartedMs>2000)) {
            fail("Actual AudioTrack route is not the selected USB device; returning to Android output.")
        }
        if (track.playState == AudioTrack.PLAYSTATE_PLAYING && device == null &&
            mutable.value.mode != UsbMixerMode.ANDROID &&
            android.os.SystemClock.elapsedRealtime()-trackStartedMs>5000)
            fail("AudioTrack did not report a routed output within five seconds; returning to Android output.")
    }
    @Synchronized fun trackFailed(error: Exception) {
        if (mutable.value.mode != UsbMixerMode.ANDROID) fail("Experimental AudioTrack failed: $error")
    }
    @Synchronized fun stopped() {
        if (mutable.value.transitioning || cleanupJob?.isActive == true) return
        cleanupJob = cleanupScope.launch {
            if (awaitTrackRelease()) synchronized(this@UsbMixerController) { clear(); forgetTrack() }
        }
    }
    @Synchronized fun close() {
        cleanupJob?.cancel()
        manager.unregisterAudioDeviceCallback(callback)
        if (Build.VERSION.SDK_INT >= 34) mixerListener?.let { manager.removeOnPreferredMixerAttributesChangedListener(it) }
        mixerListener = null; restart = null
        mutable.update { it.copy(serviceConnected = false, mode = UsbMixerMode.ANDROID, transitioning = false) }
        stopped()
    }
    private fun forgetTrack() {
        tracked?.let { track -> routeListener?.let { runCatching { track.removeOnRoutingChangedListener(it) } } }
        tracked = null; routeListener = null
    }
    private fun clear() {
        val device = preferredDevice; val attributes = preferredAttributes
        preferredDevice = null; preferredAttributes = null
        if (Build.VERSION.SDK_INT >= 34 && device != null && attributes != null) {
            val result = runCatching { manager.clearPreferredMixerAttributes(attributes, device) }
            mutable.update { it.copy(clearResult = result.getOrNull(), error = result.exceptionOrNull()?.let { e -> "Mixer clear failed: $e" } ?: it.error) }
        }
    }
    private fun fail(reason: String) {
        transition(UsbMixerMode.ANDROID, reason)
    }
    private fun archive() {
        val attempt = mutable.value.attempt ?: return
        mutable.update { it.copy(history = (it.history + attempt).takeLast(30)) }
    }
    @Synchronized fun observeDac(value: String) { mutable.update { it.copy(attempt = it.attempt?.copy(dacDisplay = value.take(200).ifBlank { null })) } }

    fun json(): String {
        val s = mutable.value
        return JSONObject().put("schema", "kyEQ-public-usb-mixer-v1").put("api", s.api)
            .put("model", Build.MODEL).put("manufacturer", Build.MANUFACTURER)
            .put("productBitPerfectVerified", false).put("mode", s.mode.name)
            .put("transitioning", s.transitioning)
            .put("outputs", JSONArray(s.outputs.map { it.json() })).put("selectedDeviceId", s.selectedDeviceId)
            .put("lastAttempt", s.attempt?.json()).put("history", JSONArray(s.history.map { it.json() }))
            .put("lastClearResult", s.clearResult).put("error", s.error).toString(2)
    }
}

private fun AudioFormat.model() = PcmFormat(sampleRate, encoding, channelMask, channelCount, channelIndexMask)
@RequiresApi(34) private fun AudioMixerAttributes.model() = MixerFormat(format.model(), mixerBehavior)
private fun AudioDeviceInfo.model() = UsbOutput(id, type, productName.toString(), address,
    sampleRates.toList(), encodings.toList(), channelCounts.toList(), channelMasks.toList())
private fun PcmFormat.json() = JSONObject().put("sampleRate", sampleRate).put("encoding", encoding)
    .put("channelMask", channelMask).put("channelIndexMask", channelIndexMask).put("channelCount", channelCount)
private fun MixerFormat.json() = JSONObject().put("format", pcm.json()).put("behavior", behavior)
    .put("bitPerfectAdvertised", bitPerfect)
private fun UsbOutput.json() = JSONObject().put("id", id).put("type", type).put("name", name).put("address", address)
    .put("isUsb", usb).put("sampleRates", JSONArray(rates)).put("encodings", JSONArray(encodings))
    .put("channelCounts", JSONArray(channels)).put("channelMasks", JSONArray(channelMasks))
    .put("supportedMixers", JSONArray(mixers.map { it.json() })).put("queryError", queryError)
private fun MixerAttempt.json() = JSONObject().put("timeMs", timeMs).put("modeRequested", mode.name).put("target", target?.json())
    .put("source", source?.let { JSONObject().put("id", it.id).put("title", it.title).put("mime", it.mime)
        .put("sampleRate", it.rate).put("bitDepth", it.bits) })
    .put("decodedPcm", decoded?.json()).put("playbackFormat", playback.json()).put("requestedMixer", requested?.json())
    .put("setResult", setResult).put("preferredReadback", readback?.json()).put("routeRequestResult", routeRequest)
    .put("actualRoutedDevice", routed?.json()).put("audioSessionId", sessionId).put("error", error)
    .put("audioTrackPlayState",audioTrackPlayState).put("playedFrames",playedFrames)
    .put("dacDisplayManual", dacDisplay ?: JSONObject.NULL).put("bitPerfectVerified", false)
