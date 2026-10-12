package dev.kyeq.poc.core.storage

import dev.kyeq.poc.core.model.*
import java.io.StringReader
import java.io.StringWriter
import java.util.Properties

/** Versioned payload inside one transactional Preferences DataStore key. Pure JVM codec. */
object FoundationSettingsCodec {
    data class Decoded(val settings: FoundationSettings, val warning: String? = null)
    fun encode(s: FoundationSettings): String {
        val p = Properties()
        fun put(key: String, value: Any) { p.setProperty(key, value.toString()) }
        fun graphic(prefix: String, g: GraphicEqSettings) {
            put("$prefix.gains", g.gainsDb.joinToString(","))
            put("$prefix.margin", g.preamp.safetyMarginDb)
            put("$prefix.extra", g.preamp.extraAttenuationDb)
        }
        put("schema", 1); put("enabled", s.enabled); put("backend", s.backendPreference.name)
        put("nominalHz", GraphicEqDefinition.nominalHz.joinToString(","))
        graphic("graphic", s.graphic)
        put("native.centers", s.native.centersMilliHz.joinToString(","))
        put("native.gains", s.native.gainsDb.joinToString(","))
        put("currentPreset", s.currentPresetId ?: "")
        put("custom.count", s.customPresets.size)
        s.customPresets.forEachIndexed { index, preset ->
            put("custom.$index.id", preset.id); put("custom.$index.name", preset.name)
            graphic("custom.$index", preset.graphic)
        }
        return StringWriter().also { p.store(it, "kyEQ local settings schema 1") }.toString()
    }
    fun decode(payload: String?): Decoded {
        if (payload == null) return Decoded(FoundationSettings())
        return try {
            require(payload.length <= 500_000) { "Saved settings exceed size limit." }
            val p = Properties().apply { load(StringReader(payload)) }
            fun value(key: String) = requireNotNull(p.getProperty(key)) { "Missing saved field $key." }
            fun floats(key: String) = value(key).let { if (it.isEmpty()) emptyList() else it.split(",").map(String::toFloat) }
            fun graphic(prefix: String) = GraphicEqSettings(floats("$prefix.gains"),
                PreampSettings(value("$prefix.margin").toFloat(), value("$prefix.extra").toFloat()))
            require(value("schema") == "1") { "Unsupported saved schema." }
            require(floats("nominalHz") == GraphicEqDefinition.nominalHz) { "Saved spectral layout differs." }
            val count = value("custom.count").toInt()
            require(count in 0..100)
            val customs = (0 until count).map { index ->
                EqPreset(value("custom.$index.id"), value("custom.$index.name"), graphic("custom.$index"), PresetOrigin.CUSTOM)
            }
            val allNames = (PresetCatalog.builtIns + customs).map { it.name.lowercase(java.util.Locale.ROOT) }
            require(allNames.distinct().size == allNames.size)
            val enabled = value("enabled")
            require(enabled == "true" || enabled == "false")
            val nativeCenters = value("native.centers").let { if (it.isEmpty()) emptyList() else it.split(",").map(String::toInt) }
            Decoded(FoundationSettings(enabled.toBoolean(), BackendPreference.valueOf(value("backend")),
                graphic("graphic"), NativeEqSettings(nativeCenters, floats("native.gains")),
                value("currentPreset").ifBlank { null }, customs))
        } catch (e: Exception) {
            Decoded(FoundationSettings(), "Saved settings invalid; safe Flat loaded. ${e.message}")
        }
    }
}
