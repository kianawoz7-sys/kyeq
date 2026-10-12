package dev.kyeq.poc.core.model

import kotlin.math.sqrt

/** Nominal labels of spectral ranges, never biquad peak-filter centers. */
object GraphicEqDefinition {
    val nominalHz = listOf(31f, 62f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val upperCutoffsHz = nominalHz.zipWithNext { a, b -> sqrt(a * b) } + 96_000f
    const val preferredFrameMs = 80f
    const val minGainDb = -12f
    const val maxGainDb = 12f
    fun validate(gains: List<Float>) {
        require(gains.size == 10 && gains.all { it.isFinite() && it in minGainDb..maxGainDb }) {
            "Exactly ten finite spectral gains within -12..+12 dB are required."
        }
    }
}
data class PreampSettings(val safetyMarginDb: Float = 3f, val extraAttenuationDb: Float = 0f) {
    init {
        require(safetyMarginDb.isFinite() && safetyMarginDb in 3f..12f)
        require(extraAttenuationDb.isFinite() && extraAttenuationDb in 0f..12f)
    }
}
interface HeadroomPolicy {
    fun inputGainDb(gains: List<Float>, settings: PreampSettings = PreampSettings()): Float
}
object AutomaticHeadroom : HeadroomPolicy {
    override fun inputGainDb(gains: List<Float>, settings: PreampSettings): Float {
        GraphicEqDefinition.validate(gains)
        val boost = gains.maxOrNull()!!.coerceAtLeast(0f)
        return -(boost + if (boost > 0f) settings.safetyMarginDb else 0f) - settings.extraAttenuationDb
    }
}
data class GraphicEqSettings(
    val gainsDb: List<Float> = List(10) { 0f },
    val preamp: PreampSettings = PreampSettings(),
) {
    init { GraphicEqDefinition.validate(gainsDb) }
}
enum class BackendPreference { PREFER_DYNAMICS, NATIVE_COMPATIBILITY }
data class NativeEqSettings(val centersMilliHz: List<Int> = emptyList(), val gainsDb: List<Float> = emptyList()) {
    init {
        require(centersMilliHz.size == gainsDb.size && centersMilliHz.size <= 128)
        require(centersMilliHz.all { it > 0 })
        require(gainsDb.all { it.isFinite() && it in -12f..12f })
    }
}
enum class PresetOrigin { BUILT_IN, CUSTOM }
data class EqPreset(val id: String, val name: String, val graphic: GraphicEqSettings, val origin: PresetOrigin) {
    init { require(id.isNotBlank()); PresetCatalog.validateName(name) }
}
data class FoundationSettings(
    val enabled: Boolean = true,
    val backendPreference: BackendPreference = BackendPreference.PREFER_DYNAMICS,
    val graphic: GraphicEqSettings = GraphicEqSettings(),
    val native: NativeEqSettings = NativeEqSettings(),
    val currentPresetId: String? = "builtin:flat",
    val customPresets: List<EqPreset> = emptyList(),
) {
    init {
        require(customPresets.size <= 100)
        require(customPresets.all { it.origin == PresetOrigin.CUSTOM && !it.id.startsWith("builtin:") })
        require(customPresets.map { it.id }.distinct().size == customPresets.size)
        require(currentPresetId == null || (PresetCatalog.builtIns + customPresets).any { it.id == currentPresetId && it.graphic == graphic })
    }
}
