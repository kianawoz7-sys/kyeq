package dev.kyeq.poc.feature.foundation

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.audio.AudioProbeService
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.feature.appearance.AppearanceRepository
import dev.kyeq.poc.feature.appearance.ThemePreference
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

class FoundationViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = KyEqGraph.repository
    private val appearanceRepository = AppearanceRepository(application, viewModelScope)
    val appearance = appearanceRepository.state
    private val mutableCommandError = MutableStateFlow<String?>(null)
    val commandError = mutableCommandError.asStateFlow()

    val state = combine(repository.state, AudioRuntimeStore.state) { stored, runtime ->
        FoundationState(stored, runtime)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), FoundationState())

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { appearanceRepository.setTheme(theme) }
    }
    fun dismissCommandError() { mutableCommandError.value = null }

    private fun edit(transform: (FoundationSettings) -> FoundationSettings) {
        viewModelScope.launch { repository.update(transform) }
    }
    fun enabled(value: Boolean) = edit { it.copy(enabled = value) }
    fun backend(value: BackendPreference) = edit { it.copy(backendPreference = value) }
    fun graphicGainPreview(index: Int, gainDb: Float) = repository.previewGraphicGain(index, gainDb)
    fun gainEditFinished() = repository.finishGainEdit()
    fun graphicGain(index: Int, gainDb: Float) {
        graphicGainPreview(index, gainDb)
        gainEditFinished()
    }
    fun extraAttenuation(value: Float) = edit { s ->
        s.copy(graphic = s.graphic.copy(preamp = s.graphic.preamp.copy(extraAttenuationDb = value)), currentPresetId = null)
    }
    fun nativeGainPreview(index: Int, gainDb: Float) {
        val engine = AudioRuntimeStore.state.value.session.engine
        if (engine.engineKind != EngineKind.NATIVE_EQUALIZER || !engine.canProcess) return
        val centers = engine.capabilities.bands.map { it.centerMilliHz }
        repository.previewNativeGain(centers, engine.capabilities.bands.map { it.levelMilliBel / 100f }, index, gainDb)
    }
    fun nativeGain(index: Int, gainDb: Float) {
        nativeGainPreview(index, gainDb)
        gainEditFinished()
    }
    fun savePreset(name: String) = edit { PresetCatalog.save(it, name.trim()) }
    fun renamePreset(id: String, name: String) = edit { PresetCatalog.rename(it, id, name.trim()) }
    fun deletePreset(id: String) = edit { PresetCatalog.delete(it, id) }
    fun loadPreset(id: String) = edit { PresetCatalog.load(it, id) }
    fun start() {
        runCatching { getApplication<Application>().startForegroundService(intent(AudioProbeService.START)) }
            .onSuccess { mutableCommandError.value = null }
            .onFailure {
                mutableCommandError.value = "Couldn't start audio. Please try again."
                ProbeStore.event("Cannot start audio service: ${it.message}")
            }
    }
    fun stop() = command(AudioProbeService.STOP)
    fun restoreAfterDiagnostics() = command(AudioProbeService.RESTORE)
    fun transport(transportName: String, positionMs: Long? = null) {
        command(AudioProbeService.TRANSPORT, transportName, positionMs)
    }
    private fun command(action: String, transport: String? = null, positionMs: Long? = null) {
        if (!AudioRuntimeStore.state.value.running) return
        runCatching { getApplication<Application>().startService(intent(action).apply {
            transport?.let { putExtra("command", it) }
            positionMs?.let { putExtra("positionMs", it) }
        }) }.onSuccess {
            mutableCommandError.value = null
        }.onFailure {
            mutableCommandError.value = "Couldn't send this control. Try starting audio again."
            ProbeStore.event("Service command failed: ${it.message}")
        }
    }
    private fun intent(action: String) = Intent(getApplication<Application>(), AudioProbeService::class.java).setAction(action)
}
