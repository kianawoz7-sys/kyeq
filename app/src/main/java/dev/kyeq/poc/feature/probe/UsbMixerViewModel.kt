package dev.kyeq.poc.feature.probe

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.usb.UsbMixerMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class UsbMixerViewModel: ViewModel() {
    private val mixer = KyEqGraph.usbMixer
    val state = mixer.state
    val playback = KyEqGraph.player.state
    init { KyEqGraph.player.connect(); refresh() }
    fun refresh() { viewModelScope.launch(Dispatchers.IO) { mixer.refresh() } }
    fun device(id: Int) = mixer.selectDevice(id)
    fun mode(mode: UsbMixerMode) = mixer.requestMode(mode)
    fun observed(value: String) = mixer.observeDac(value)
    fun json() = mixer.json()
    fun transport(command: String) = KyEqGraph.player.command(command)
}
