package dev.kyeq.poc.core.audio

import android.media.audiofx.AudioEffect
import android.media.audiofx.DynamicsProcessing
import dev.kyeq.poc.core.model.GraphicEqDefinition
import dev.kyeq.poc.core.model.DynamicsReadback
import dev.kyeq.poc.core.model.ChannelReadback
import dev.kyeq.poc.core.model.SpectralBandReadback

/** Only uses public APIs. Does not acquire sessions, capture PCM or install an effect library. */
class AndroidDynamicsPort(sessionId: Int) : DynamicsPort {
    private val effect: DynamicsProcessing
    init {
        require(sessionId > 0)
        check(AudioEffect.queryEffects()?.any { it.type == AudioEffect.EFFECT_TYPE_DYNAMICS_PROCESSING } == true) {
            "DynamicsProcessing is not advertised by this device."
        }
        val config = DynamicsProcessing.Config.Builder(
            DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION,
            1, // Constructor resizes config to the actual native channel count; read back below.
            true, 10, false, 0, false, 0, false,
        ).setPreferredFrameDuration(GraphicEqDefinition.preferredFrameMs)
            .setInputGainAllChannelsTo(0f).build()
        for (band in 0..9) {
            config.setPreEqBandAllChannelsTo(band,
                DynamicsProcessing.EqBand(true, GraphicEqDefinition.upperCutoffsHz[band], 0f))
        }
        effect = DynamicsProcessing(0, sessionId, config)
    }
    override fun read(): DynamicsReadback {
        // getConfig queries engine architecture and channel parameters; no app-only gain cache.
        val config = effect.config
        val count = effect.channelCount
        check(count in 1..32) { "Native DP channel configuration mismatch." }
        val channels = (0 until count).map { channel ->
            val eq = config.getPreEqByChannelIndex(channel)
            ChannelReadback(channel, config.getInputGainByChannelIndex(channel),
                (0 until eq.bandCount).map { band ->
                    val value = eq.getBand(band)
                    SpectralBandReadback(band, value.cutoffFrequency, value.gain, value.isEnabled)
                })
        }
        val descriptor = effect.descriptor
        return DynamicsReadback(
            descriptor.name, descriptor.uuid.toString(), effect.hasControl(), effect.enabled,
            config.variant, config.preferredFrameDuration, config.isPreEqInUse, config.preEqBandCount,
            config.isMbcInUse, config.isPostEqInUse, config.isLimiterInUse, channels,
            (0 until count).all { config.getPreEqByChannelIndex(it).isEnabled },
        )
    }
    override fun setEnabled(enabled: Boolean) = effect.setEnabled(enabled)
    override fun hasControl() = effect.hasControl()
    override fun channelCount() = effect.channelCount
    override fun isEnabled() = effect.enabled
    override fun readInputGain(channel: Int) = effect.getInputGainByChannelIndex(channel)
    override fun readBand(channel: Int, band: Int): SpectralBandReadback {
        val value = effect.getPreEqBandByChannelIndex(channel, band)
        return SpectralBandReadback(band, value.cutoffFrequency, value.gain, value.isEnabled)
    }
    override fun setInputGain(channel: Int, gainDb: Float) = effect.setInputGainbyChannel(channel, gainDb)
    override fun setBand(channel: Int, band: Int, upperCutoffHz: Float, gainDb: Float) {
        effect.setPreEqBandByChannelIndex(channel, band, DynamicsProcessing.EqBand(true, upperCutoffHz, gainDb))
    }
    override fun release() = effect.release()
}

