package dev.kyeq.usbprobe

import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.*

class NativeProbeTest {
    @Test fun clockWriteRejectsOtherRatesAndInvalidFdCannotWriteHardware() {
        for (rate in listOf(-1, 0, 1, 88200, 96000, Int.MAX_VALUE))
            assertArrayEquals(intArrayOf(-1, 22), NativeUsb.clock5SetRate(-1, rate))
        for (rate in listOf(44100, 48000))
            assertArrayEquals(intArrayOf(-1, 9), NativeUsb.clock5SetRate(-1, rate))
    }
    @Test fun ownershipActionsRejectHidUnexpectedActionsAndStreamingReprobeBeforeSyscall() {
        for (action in 1..3) assertArrayEquals(intArrayOf(-1,22),NativeUsb.ownershipAction(-1,action,2))
        assertArrayEquals(intArrayOf(-1,22),NativeUsb.ownershipAction(-1,3,1))
        assertArrayEquals(intArrayOf(-1,22),NativeUsb.ownershipAction(-1,4,0))
        assertArrayEquals(intArrayOf(-1,22),NativeUsb.ownershipAction(-1,1,-1))
        for ((action,id) in listOf(1 to 0,1 to 1,2 to 0,2 to 1,3 to 0))
            assertArrayEquals(intArrayOf(-1,9),NativeUsb.ownershipAction(-1,action,id))
        val snapshot=JSONObject(NativeUsb.ownershipSnapshot(-1))
        assertTrue(snapshot.getInt("uid")>0)
        for (i in 0..2) assertEquals(9,snapshot.getJSONArray("drivers").getJSONObject(i).getInt("errno"))
        assertArrayEquals(intArrayOf(-1,9,-1),NativeUsb.streamingAlternate(-1))
    }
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
