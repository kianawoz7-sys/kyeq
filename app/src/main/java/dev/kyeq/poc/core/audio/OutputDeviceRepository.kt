package dev.kyeq.poc.core.audio

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import dev.kyeq.poc.core.model.*

/** GET_DEVICES_OUTPUTS is inventory, not the foreign player's routed AudioTrack. */
class OutputDeviceRepository(context: Context) {
    private val manager = context.getSystemService(AudioManager::class.java)
    fun read(): OutputInformation = try {
        OutputInformation(manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map {
            val category = when (it.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputCategory.BLUETOOTH
                AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputCategory.USB_AUDIO
                AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> OutputCategory.DEFAULT_INTERNAL
                else -> OutputCategory.OTHER
            }
            OutputDevice(it.id, it.productName.toString(), it.type, category)
        })
    } catch (e: RuntimeException) {
        OutputInformation(note = "Output inventory unavailable: ${e.message}; active route unconfirmed.")
    }
}
