package dev.kyeq.usbprobe

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*

class NativeProbeTest {
    @Test fun invalidFdCannotProducePermissionOrStreamingSuccess() {
        val r=JSONObject(NativeUsb.inspect(-1,intArrayOf(0,1)))
        assertTrue(r.getInt("uid")>0);assertEquals(-1,r.getInt("capsResult"));assertEquals(9,r.getInt("capsErrno"))
        assertEquals(-1,r.getInt("invalidIsoResult"));assertEquals(9,r.getInt("invalidIsoErrno"))
        assertFalse(r.getBoolean("isoStreamingVerified"));assertEquals(0,r.getInt("payloadBytes"))
        val read=requireNotNull(NativeUsb.controlIn(-1,1,256,256,4));assertEquals(-1,read[0]);assertEquals(9,read[1])
    }
    @Test fun nativeHelperRejectsWritesAndOversizedBuffersAndProbeHasNoMediaOrNetworkPermission() {
        assertNull(NativeUsb.controlIn(-1,3,0,0,4))
        assertNull(NativeUsb.controlIn(-1,1,0,0,1540))
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val info=context.packageManager.getPackageInfo(context.packageName,PackageManager.GET_PERMISSIONS)
        assertTrue(info.requestedPermissions.orEmpty().none {it in setOf("android.permission.INTERNET","android.permission.MODIFY_AUDIO_SETTINGS","android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK")})
    }
    @Test fun creatingOrClosingControllerDoesNotOpenOrProbeAnyDeviceAutomatically() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main)
        val controller=ProbeController(context,scope)
        try {
            assertEquals("Idle",controller.state.value.phase);assertNull(controller.state.value.report)
            controller.select("/not-a-usb-device");controller.request()
            assertFalse(controller.state.value.busy);assertNotNull(controller.state.value.error)
            assertNull(controller.state.value.report)
        } finally {controller.close();scope.cancel()}
    }
}
