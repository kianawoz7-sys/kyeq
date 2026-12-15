package dev.kyeq.usbprobe

import android.app.Application
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import org.json.JSONObject

class ProbeViewModel(application: Application): AndroidViewModel(application) {
    val probe=ProbeController(application,viewModelScope)
    override fun onCleared() {probe.close()}
}
class ProbeActivity: ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: ProbeViewModel=viewModel()
            val state by vm.probe.state.collectAsStateWithLifecycle()
            val scope=rememberCoroutineScope()
            val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {uri ->
                val payload=state.report
                if(uri!=null && payload!=null) scope.launch {
                    val result=withContext(Dispatchers.IO) {runCatching {
                        requireNotNull(contentResolver.openOutputStream(uri)).use {it.write(payload.toByteArray())}
                    }}
                    Toast.makeText(this@ProbeActivity,if(result.isSuccess) "Report saved" else "Could not save report",Toast.LENGTH_SHORT).show()
                }
            }
            // Explicit debug launch by the Phase 7A test command, never USB attach autoplay.
            LaunchedEffect(Unit) {if(BuildConfig.DEBUG && intent.getBooleanExtra("request_probe",false) && savedInstanceState==null) vm.probe.request()}
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),
                        verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Text("kyEQ · Direct USB capability probe",style=MaterialTheme.typography.titleLarge)
                        Text("This button runs the Phase 7A read probe. The separate Phase 7C ownership-only test is host-controlled and may detach audio interfaces 0/1. No PCM, sample-rate writes, device reset or HID changes.")
                        TextButton(onClick=vm.probe::refresh,enabled=!state.busy) {Text("Detect USB devices")}
                        if(state.devices.isEmpty()) Text("No USB host device detected. Connect DC07 Pro.")
                        state.devices.forEach {device ->
                            OutlinedButton(onClick={vm.probe.select(device.deviceName)},enabled=!state.busy) {
                                Text("${if(state.selected==device.deviceName) "Selected · " else ""}${device.productName ?: "USB device"}\nVID ${device.vendorId.toString(16)} / PID ${device.productId.toString(16)} · ${device.deviceName}")
                            }
                        }
                        Button(onClick=vm.probe::request,enabled=state.selected!=null && !state.busy) {Text("Request USB access & probe")}
                        if(state.busy) {
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                            TextButton(onClick=vm.probe::cancel) {Text("Cancel read probe")}
                        }
                        Text(state.phase)
                        state.error?.let {Text(it)}
                        state.report?.let {payload ->
                            val report=remember(payload) {JSONObject(payload)}
                            val native=report.optJSONObject("native")
                            Text("Connection closed: ${report.optBoolean("connectionClosed")}\nUID: ${native?.optInt("uid")}\nusbfs capability mask: ${native?.optLong("capsMask")}\nSpeed code: ${native?.optInt("speed")}\nISO ioctl validation errno: ${native?.optInt("invalidIsoErrno")}")
                            Text("${report.optJSONArray("interfaces")?.length() ?: 0} interface/alternate entries · ${report.optJSONArray("clocks")?.length() ?: 0} clock entities")
                            Text("${report.optString("rootlessIoctlPreflight")}\n${report.optString("conclusion")}")
                            Text("Valid ISO streaming and bit-perfect delivery are NOT verified. An invalid no-payload ioctl checks policy/validation only.")
                            Button(onClick={export.launch("kyEQ-direct-usb-${System.currentTimeMillis()}.json")}) {Text("Export probe JSON")}
                            Text(payload,style=MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
