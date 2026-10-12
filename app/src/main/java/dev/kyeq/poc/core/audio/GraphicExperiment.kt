package dev.kyeq.poc.core.audio

import dev.kyeq.poc.core.model.*

/** Hidden diagnostic vectors. Production layout and headroom live in the domain model. */
object GraphicExperiment {
    val centersHz get() = GraphicEqDefinition.nominalHz
    val upperCutoffsHz get() = GraphicEqDefinition.upperCutoffsHz
    const val preferredFrameMs = GraphicEqDefinition.preferredFrameMs
    const val minGainDb = GraphicEqDefinition.minGainDb
    const val maxGainDb = GraphicEqDefinition.maxGainDb
    const val isolatedBoostDb = 6f
    const val matchedPreampDb = -9f
    fun isolatedGains(index: Int): List<Float> {
        require(index in centersHz.indices)
        return List(10) { if (it == index) isolatedBoostDb else 0f }
    }
    fun validate(gains: List<Float>) = GraphicEqDefinition.validate(gains)
    fun headroomDb(gains: List<Float>) = AutomaticHeadroom.inputGainDb(gains)
}
