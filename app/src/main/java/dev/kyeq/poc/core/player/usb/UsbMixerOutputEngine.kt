@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package dev.kyeq.poc.core.player.usb

import android.content.Context
import androidx.media3.common.*
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.*
import dev.kyeq.poc.core.player.DspEngine
import dev.kyeq.poc.core.player.OutputEngine

/** Same DefaultAudioSink and decoder as AndroidOutputEngine; no USB host driver or PCM relabeling. */
class UsbMixerOutputEngine(private val mixer: UsbMixerController): OutputEngine {
    override fun sink(context: Context, dsp: DspEngine): AudioSink {
        fun build(floatOutput: Boolean) = DefaultAudioSink.Builder(context).setAudioProcessors(dsp.processors())
            .setEnableFloatOutput(floatOutput)
            .setAudioTrackProvider { config, attributes, sessionId ->
                val output = Util.getAudioFormat(config.sampleRate, config.channelConfig, config.encoding)
                val target = mixer.beforeTrack(PcmFormat(output.sampleRate, output.encoding, output.channelMask,
                    output.channelCount, output.channelIndexMask), attributes.audioAttributesV21.audioAttributes)
                try {
                    DefaultAudioSink.AudioTrackProvider.DEFAULT.getAudioTrack(config, attributes, sessionId).also {
                        mixer.trackCreated(it, target)
                    }
                } catch (e: Exception) { mixer.trackFailed(e); throw e }
            }.build()
        val stock = build(false)
        // Keep the ordinary sink configuration; float is requested only for an advertised USB format.
        val native = build(true)
        return object: AudioSink by stock {
            private var active: AudioSink = stock
            private var playRequested=false
            private fun configuredSink(format: Format): AudioSink {
                val state=mixer.state.value
                val mask=Util.getAudioTrackChannelConfig(format.channelCount)
                val acceptsFloat=state.selected?.mixers?.any {it.behavior==0 && it.pcm.encoding==4 &&
                    it.pcm.sampleRate==format.sampleRate && it.pcm.channelMask==mask && it.pcm.channelIndexMask==0}==true
                return if(state.mode==UsbMixerMode.NATIVE_RATE && acceptsFloat) native else stock
            }
            override fun setListener(listener: AudioSink.Listener) {stock.setListener(listener);native.setListener(listener)}
            override fun setClock(clock: androidx.media3.common.util.Clock) {stock.setClock(clock);native.setClock(clock)}
            override fun setPlayerId(playerId: androidx.media3.exoplayer.analytics.PlayerId?) {stock.setPlayerId(playerId);native.setPlayerId(playerId)}
            override fun supportsFormat(format: Format) = configuredSink(format).supportsFormat(format)
            override fun getFormatSupport(format: Format) = configuredSink(format).getFormatSupport(format)
            override fun getFormatOffloadSupport(format: Format) = configuredSink(format).getFormatOffloadSupport(format)
            override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
                // Util maps Media3's high-depth constants to framework encoding constants.
                val format = if(inputFormat.sampleMimeType==MimeTypes.AUDIO_RAW) runCatching {
                    val channelMask = Util.getAudioTrackChannelConfig(inputFormat.channelCount)
                    Util.getAudioFormat(inputFormat.sampleRate, channelMask, inputFormat.pcmEncoding)
                }.getOrNull() else null
                mixer.decoded(format?.let { PcmFormat(it.sampleRate, it.encoding, it.channelMask, it.channelCount,
                    it.channelIndexMask) })
                val next=configuredSink(inputFormat)
                if(active!==next) active.flush() // Never leave the other sink's AudioTrack live.
                active=next
                active.configure(inputFormat, specifiedBufferSize, outputChannels)
                if(playRequested) active.play() else active.pause()
            }
            override fun getCurrentPositionUs(sourceEnded: Boolean)=active.getCurrentPositionUs(sourceEnded)
            override fun play() {playRequested=true;active.play()}
            override fun pause() {playRequested=false;active.pause()}
            override fun handleDiscontinuity()=active.handleDiscontinuity()
            override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long)=active.setOutputStreamOffsetUs(outputStreamOffsetUs)
            override fun handleBuffer(buffer: java.nio.ByteBuffer,presentationTimeUs: Long,encodedAccessUnitCount: Int)=
                active.handleBuffer(buffer,presentationTimeUs,encodedAccessUnitCount)
            override fun playToEndOfStream()=active.playToEndOfStream()
            override fun isEnded()=active.isEnded
            override fun hasPendingData()=active.hasPendingData()
            override fun getAudioTrackBufferSizeUs()=active.audioTrackBufferSizeUs
            override fun setAudioAttributes(audioAttributes: AudioAttributes) {stock.setAudioAttributes(audioAttributes);native.setAudioAttributes(audioAttributes)}
            override fun getAudioAttributes()=active.audioAttributes
            override fun setAudioSessionId(audioSessionId: Int) {stock.setAudioSessionId(audioSessionId);native.setAudioSessionId(audioSessionId)}
            override fun setVolume(volume: Float) {
                stock.setVolume(volume); native.setVolume(volume)
            }
            override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
                stock.setPlaybackParameters(playbackParameters);native.setPlaybackParameters(playbackParameters)
            }
            override fun getPlaybackParameters()=active.playbackParameters
            override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
                stock.setSkipSilenceEnabled(skipSilenceEnabled);native.setSkipSilenceEnabled(skipSilenceEnabled)
            }
            override fun getSkipSilenceEnabled()=active.skipSilenceEnabled
            override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
                stock.setAuxEffectInfo(auxEffectInfo);native.setAuxEffectInfo(auxEffectInfo)
            }
            override fun enableTunnelingV21()=active.enableTunnelingV21()
            override fun disableTunneling()=active.disableTunneling()
            override fun setOffloadMode(offloadMode: Int) {stock.setOffloadMode(offloadMode);native.setOffloadMode(offloadMode)}
            override fun setOffloadDelayPadding(delayInFrames: Int,paddingInFrames: Int)=active.setOffloadDelayPadding(delayInFrames,paddingInFrames)
            override fun setPreferredDevice(audioDeviceInfo: android.media.AudioDeviceInfo?) {
                stock.setPreferredDevice(audioDeviceInfo);native.setPreferredDevice(audioDeviceInfo)
            }
            override fun flush() {stock.flush();native.flush()}
            override fun reset() {stock.reset();native.reset();active=stock;playRequested=false}
            override fun release() {stock.release();native.release()}
        }
    }
}
