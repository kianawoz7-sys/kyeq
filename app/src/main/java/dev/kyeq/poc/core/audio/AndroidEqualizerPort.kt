package dev.kyeq.poc.core.audio

import android.media.audiofx.Equalizer
import dev.kyeq.poc.core.model.EqBand

class AndroidEqualizerPort(sessionId: Int) : EqualizerPort {
    // Normal priority: do not force ownership away from another equalizer.
    private val equalizer = Equalizer(0, sessionId)
    override val uuid get() = equalizer.descriptor.uuid.toString()
    override val name get() = equalizer.descriptor.name
    override val hasControl get() = equalizer.hasControl()
    override val enabled get() = equalizer.enabled
    override val range get() = equalizer.bandLevelRange.let { it[0].toInt()..it[1].toInt() }
    override fun bands() = (0 until equalizer.numberOfBands.toInt()).map {
        EqBand(it, equalizer.getCenterFreq(it.toShort()), equalizer.getBandLevel(it.toShort()).toInt())
    }
    override fun bandFor(milliHz: Int) = equalizer.getBand(milliHz).toInt()
    override fun setEnabled(enabled: Boolean) = equalizer.setEnabled(enabled)
    override fun setBand(index: Int, milliBel: Int) = equalizer.setBandLevel(index.toShort(), milliBel.toShort())
    override fun release() = equalizer.release()
}

