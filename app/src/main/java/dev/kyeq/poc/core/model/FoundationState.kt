package dev.kyeq.poc.core.model

import dev.kyeq.poc.core.audio.SessionState
import dev.kyeq.poc.core.storage.StoredFoundation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class OutputCategory { DEFAULT_INTERNAL, BLUETOOTH, USB_AUDIO, OTHER }
data class OutputDevice(val id: Int, val name: String, val androidType: Int, val category: OutputCategory)
data class OutputInformation(
    val devices: List<OutputDevice> = emptyList(),
    val activeRouteVerified: Boolean = false,
    val note: String = "Connected-device inventory; current physical music route is unconfirmed.",
) {
    fun description(): String = devices.joinToString { "${it.name} (${it.category})" }.ifBlank { "No outputs reported" }
}
data class AudioRuntimeState(
    val running: Boolean = false,
    val mediaAccess: Boolean = false,
    val player: PlayerSnapshot = PlayerSnapshot(),
    val session: SessionState = SessionState(),
    val outputs: OutputInformation = OutputInformation(),
    val transportError: String? = null,
)
object AudioRuntimeStore {
    private val mutable = MutableStateFlow(AudioRuntimeState())
    val state = mutable.asStateFlow()
    fun update(transform: (AudioRuntimeState) -> AudioRuntimeState) = mutable.update(transform)
}
data class FoundationState(val stored: StoredFoundation = StoredFoundation(), val audio: AudioRuntimeState = AudioRuntimeState()) {
    val settings get() = stored.settings
    val currentPreset get() = (PresetCatalog.builtIns + settings.customPresets).firstOrNull { it.id == settings.currentPresetId }
}
