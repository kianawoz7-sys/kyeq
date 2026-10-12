package dev.kyeq.poc.feature.player

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test
import org.junit.Assert.assertTrue

/** Read-only hardware probe. Never requests a mixer, opens PCM or changes library/queue data. */
class UsbMixerCapabilityTest {
    @Test fun exportActualPublicMixerCapabilities() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(AudioManager::class.java)
        val devices = JSONArray()
        manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).forEach { device ->
            val row = JSONObject().put("id", device.id).put("type", device.type)
                .put("productName", device.productName.toString()).put("address", device.address)
                .put("sampleRates", JSONArray(device.sampleRates.toList()))
                .put("encodings", JSONArray(device.encodings.toList()))
                .put("channelCounts", JSONArray(device.channelCounts.toList()))
                .put("channelMasks", JSONArray(device.channelMasks.toList()))
            val usb = device.type in setOf(AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET,
                AudioDeviceInfo.TYPE_USB_ACCESSORY)
            val mixers = JSONArray()
            if (Build.VERSION.SDK_INT >= 34 && usb) {
                try {
                    manager.getSupportedMixerAttributes(device).forEach { mixer ->
                        mixers.put(JSONObject().put("sampleRate", mixer.format.sampleRate)
                            .put("encoding", mixer.format.encoding).put("channelMask", mixer.format.channelMask)
                            .put("channelIndexMask", mixer.format.channelIndexMask)
                            .put("channelCount", mixer.format.channelCount)
                            .put("behavior", mixer.mixerBehavior)
                            .put("bitPerfect", mixer.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT))
                    }
                } catch (error: Exception) { row.put("queryError", error.toString()) }
            }
            row.put("supportedMixers", mixers); devices.put(row)
        }
        val report = JSONObject().put("api", Build.VERSION.SDK_INT).put("model", Build.MODEL)
            .put("manufacturer", Build.MANUFACTURER).put("outputs", devices)
        context.filesDir.resolve("usb-mixer-capabilities.json").writeText(report.toString(2))
        Log.i("kyEQ-UsbProbe", report.toString())
        assertTrue(devices.length() > 0)
    }
}
