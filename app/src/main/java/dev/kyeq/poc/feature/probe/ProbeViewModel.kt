package dev.kyeq.poc.feature.probe

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import dev.kyeq.poc.core.audio.AudioProbeService
import dev.kyeq.poc.core.model.ProbeStore
import dev.kyeq.poc.core.model.TargetPlayers

class ProbeViewModel(application: Application) : AndroidViewModel(application) {
    val state = ProbeStore.state
    fun start() {
        try { getApplication<Application>().startForegroundService(intent(AudioProbeService.START)) }
        catch (e: RuntimeException) { ProbeStore.event("Cannot start probe: ${e.message}") }
    }
    fun command(action: String, session: Int? = null, owner: String? = null, transport: String? = null, band: Int? = null) {
        if (!state.value.running) return
        val intent = intent(action).apply {
            session?.let { putExtra("session", it) }
            owner?.let { putExtra("owner", it) }
            transport?.let { putExtra("command", it) }
            band?.let { putExtra("band", it) }
        }
        runCatching { getApplication<Application>().startService(intent) }
            .onFailure { ProbeStore.event("Service command failed: ${it.message}") }
    }
    fun manual(id: Int, owner: String) {
        if (id <= 0 || !TargetPlayers.accepts(owner)) { ProbeStore.event("Manual session must be positive and use a target player's package."); return }
        command(AudioProbeService.MANUAL, id, owner)
    }
    fun observation(value: String, notes: String = "") = ProbeStore.observation(value, notes)
    private fun intent(action: String) = Intent(getApplication<Application>(), AudioProbeService::class.java).setAction(action)
}
