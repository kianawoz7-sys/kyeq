package dev.kyeq.poc.core.model

import java.util.Locale
import java.util.UUID

object PresetCatalog {
    private fun builtIn(id: String, name: String, gains: List<Float>) =
        EqPreset("builtin:$id", name, GraphicEqSettings(gains), PresetOrigin.BUILT_IN)
    val builtIns: List<EqPreset> by lazy {
        listOf(
            builtIn("flat", "Flat", List(10) { 0f }),
            builtIn("vocal", "Vocal", listOf(-2f,-2f,-1f,0f,1f,2f,3f,1f,0f,-1f)),
            builtIn("bass", "Bass", listOf(4f,3f,2f,1f,0f,-1f,-1f,0f,0f,0f)),
            builtIn("warm", "Warm", listOf(2f,2f,1f,1f,0f,0f,-1f,-1f,-2f,-2f)),
            builtIn("bright", "Bright", listOf(-1f,-1f,0f,0f,0f,1f,2f,3f,3f,2f)),
            builtIn("vshape", "V-Shape", listOf(3f,3f,2f,0f,-2f,-2f,-1f,1f,3f,3f)),
        )
    }
    fun validateName(name: String) {
        require(name == name.trim() && name.isNotBlank() && name.length <= 64 && name.none { it.isISOControl() }) {
            "Preset name must contain 1..64 visible characters."
        }
    }
    private fun uniqueName(s: FoundationSettings, name: String, except: String? = null) {
        validateName(name)
        require((builtIns + s.customPresets).none {
            it.id != except && it.name.lowercase(Locale.ROOT) == name.lowercase(Locale.ROOT)
        }) { "A preset with this name already exists." }
    }
    fun save(s: FoundationSettings, name: String, id: String = UUID.randomUUID().toString()): FoundationSettings {
        uniqueName(s, name)
        require(!id.startsWith("builtin:") && (builtIns + s.customPresets).none { it.id == id })
        val preset = EqPreset(id, name, s.graphic.copy(gainsDb = s.graphic.gainsDb.toList()), PresetOrigin.CUSTOM)
        return s.copy(customPresets = s.customPresets + preset, currentPresetId = id)
    }
    fun rename(s: FoundationSettings, id: String, name: String): FoundationSettings {
        require(s.customPresets.any { it.id == id }) { "Only a saved custom preset can be renamed." }
        uniqueName(s, name, id)
        return s.copy(customPresets = s.customPresets.map { if (it.id == id) it.copy(name = name) else it })
    }
    fun delete(s: FoundationSettings, id: String): FoundationSettings {
        require(s.customPresets.any { it.id == id }) { "Only a saved custom preset can be deleted." }
        return s.copy(customPresets = s.customPresets.filterNot { it.id == id },
            currentPresetId = s.currentPresetId.takeUnless { it == id })
    }
    fun load(s: FoundationSettings, id: String): FoundationSettings {
        val preset = (builtIns + s.customPresets).firstOrNull { it.id == id }
            ?: error("Preset not found.")
        return s.copy(graphic = preset.graphic.copy(gainsDb = preset.graphic.gainsDb.toList()), currentPresetId = id)
    }
}
