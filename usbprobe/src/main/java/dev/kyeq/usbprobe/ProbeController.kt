package dev.kyeq.usbprobe

import android.app.PendingIntent
import android.content.*
import android.hardware.usb.*
import android.os.Build
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.*

data class ProbeState(val devices: List<UsbDevice> = emptyList(),val selected: String?=null,
    val phase: String="Idle",val busy: Boolean=false,val report: String?=null,val error: String?=null)

/** Capability-only component: no AudioManager, Media3, rate writes, detach or streaming. */
class ProbeController(private val context: Context,private val scope: CoroutineScope) {
    private val manager=context.getSystemService(UsbManager::class.java)
    private val action=context.packageName+".USB_PERMISSION"
    private val mutable=MutableStateFlow(ProbeState())
    val state=mutable.asStateFlow()
    private var job: Job?=null
    private var awaiting: String?=null
    private val receiver=object: BroadcastReceiver() {
        override fun onReceive(ctx: Context,intent: Intent) {
            if(intent.action==action) {
                val expected=awaiting ?: return
                val device=if(Build.VERSION.SDK_INT>=33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE,UsbDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                if(device?.deviceName!=expected) return
                awaiting=null
                if(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED,false) && manager.hasPermission(device)) start(device)
                else mutable.update {it.copy(busy=false,phase="Permission denied",error="USB access was not granted. No device connection opened.")}
                refresh()
            } else if(intent.action==UsbManager.ACTION_USB_DEVICE_DETACHED) {
                val device=if(Build.VERSION.SDK_INT>=33) intent.getParcelableExtra(UsbManager.EXTRA_DEVICE,UsbDevice::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                if(device?.deviceName==mutable.value.selected) {
                    awaiting=null;job?.cancel()
                    mutable.update {it.copy(busy=false,phase="Disconnected",error="USB disconnected. Probe connection will be closed.")}
                }
                refresh()
            } else refresh()
        }
    }
    init {
        val filter=IntentFilter(action).apply {addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)}
        if(Build.VERSION.SDK_INT>=33) context.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)
        else @Suppress("DEPRECATION") context.registerReceiver(receiver,filter)
        refresh()
    }
    fun refresh() {
        val devices=manager.deviceList.values.sortedBy {it.deviceName}
        val current=mutable.value.selected?.takeIf {name -> devices.any {it.deviceName==name}}
        val dc07=devices.singleOrNull {it.productName?.contains("DC07",ignoreCase=true)==true}
        mutable.update {it.copy(devices=devices,selected=current ?: dc07?.deviceName)}
    }
    fun select(name: String) {if(!mutable.value.busy) mutable.update {it.copy(selected=name.takeIf {v -> it.devices.any {d -> d.deviceName==v}})}}
    fun request() {
        if(mutable.value.busy || job?.isCompleted==false) return
        if(context.filesDir.resolve("ownership-active").exists()) {
            mutable.update {it.copy(error="Phase 7C ownership worker active. Parallel read probe disabled.")}
            return
        }
        val device=manager.deviceList[mutable.value.selected] ?: run {mutable.update {it.copy(error="Select the actual USB DAC first.")};return}
        mutable.update {it.copy(busy=true,phase="Requesting USB access",error=null,report=null)}
        if(manager.hasPermission(device)) start(device)
        else {
            awaiting=device.deviceName
            // Mutable so the system can fill USB result extras; package-scoped, non-exported receiver.
            val intent=PendingIntent.getBroadcast(context,0,Intent(action).setPackage(context.packageName),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_CANCEL_CURRENT)
            try {manager.requestPermission(device,intent)}
            catch(e: Exception) {awaiting=null;mutable.update {it.copy(busy=false,phase="Permission request failed",error=e.toString())}}
        }
    }
    fun cancel() {
        awaiting=null
        if(job?.isCompleted==false) job?.cancel()
        else mutable.update {it.copy(busy=false,phase="Permission request cancelled",error=null)}
    }
    private fun start(device: UsbDevice) {
        if(job?.isCompleted==false) return
        mutable.update {it.copy(busy=true,phase="Reading descriptors / usbfs",error=null)}
        job=scope.launch(Dispatchers.IO) {
            var connection: UsbDeviceConnection?=null
            val report=JSONObject().put("schema","kyEQ-direct-usb-probe-v1").put("timeMs",System.currentTimeMillis())
                .put("model",Build.MODEL).put("api",Build.VERSION.SDK_INT).put("fingerprint",Build.FINGERPRINT)
                .put("device",deviceJson(device)).put("rateWrites",0).put("alternateSettingWrites",0)
                .put("kernelDetachCalls",0).put("audioPayloadBytes",0).put("isoStreamingVerified",false)
                .put("bitPerfectVerified",false).put("connectionOpened",false).put("connectionClosed",false)
            var raw: ByteArray?=null
            try {
                ensureActive()
                check(manager.hasPermission(device)) {"USB permission missing or device detached"}
                connection=manager.openDevice(device) ?: error("UsbManager.openDevice returned null")
                report.put("connectionOpened",true)
                val config=ByteArray(1)
                val configResult=connection.controlTransfer(0x80,8,0,0,config,1,400) // Standard GET_CONFIGURATION.
                val activeConfig=if(configResult==1) config[0].toInt() and 255 else null
                report.put("activeConfiguration",activeConfig ?: JSONObject.NULL)
                raw=connection.rawDescriptors ?: error("No raw descriptors returned")
                check(raw.size<=65536) {"Unexpectedly large descriptor data"}
                report.put("descriptorBytes",raw.size).put("rawDescriptorsHex",raw.hex())
                val descriptors=UacParser.parse(raw)
                val ids=descriptors.interfaces.filter {it.config==activeConfig}.map {it.number}.distinct().toIntArray()
                val native=JSONObject(NativeUsb.inspect(connection.fileDescriptor,ids))
                report.put("native",native)
                val fd=connection.fileDescriptor
                val transport=ReadControl {request,value,index,length ->
                    ensureActive()
                    val values=NativeUsb.controlIn(fd,request,value,index,length) ?: error("Native read rejected invalid parameters")
                    ControlRead(values[0],values[1],values.drop(2).map {it.toByte()}.toByteArray())
                }
                val reads=descriptors.clocks.filter {it.config==activeConfig}.take(32).map {UacClockReader.read(it,transport)}
                report.put("interfaces",JSONArray(descriptors.interfaces.map {it.json()}))
                    .put("terminals",JSONArray(descriptors.terminals.map {JSONObject().put("config",it.config)
                        .put("controlInterface",it.controlInterface).put("id",it.id).put("clock",it.clock)}))
                    .put("clocks",JSONArray(descriptors.clocks.map {entity ->
                        val read=reads.firstOrNull {it.entity==entity}
                        JSONObject().put("config",entity.config).put("controlInterface",entity.controlInterface)
                            .put("id",entity.id).put("type",entity.type).put("controls",entity.controls)
                            .put("attributes",entity.attributes ?: JSONObject.NULL).put("sources",JSONArray(entity.sources))
                            .put("currentHz",read?.currentHz ?: JSONObject.NULL).put("valid",read?.valid ?: JSONObject.NULL)
                            .put("selectedPin",read?.selectedPin ?: JSONObject.NULL)
                            .put("ranges",JSONArray(read?.ranges.orEmpty().map {JSONObject().put("minimum",it.minimum)
                                .put("maximum",it.maximum).put("resolution",it.resolution)}))
                            .put("readEvents",JSONArray(read?.events ?: listOf("Not queried: inactive/unknown configuration or clock limit")))
                    })).put("warnings",JSONArray(descriptors.warnings))
                val candidates=descriptors.interfaces.filter {it.config==activeConfig && it.pcmOut && it.channels==2}
                report.put("pcm44100Candidates",JSONArray(candidates.map {alt ->
                    val terminalClock=descriptors.terminalClock(alt)
                    val clock=terminalClock?.let {id -> alt.controlInterface?.let {UacClockReader.resolveSource(alt.config,it,id,reads)}}
                    val out=alt.endpoints.first {it.isIso && it.isOut && it.usageType==0}
                    val speed=native.optInt("speed",-1)
                    val capacity=out.capacity(speed)
                    val intervals=out.serviceIntervalsPerSecond(speed)
                    val required=44100.0*2*(alt.subslotBytes ?: 0)
                    JSONObject().put("configuration",alt.config).put("interface",alt.number).put("alternate",alt.alternate)
                        .put("terminalClock",terminalClock ?: JSONObject.NULL).put("resolvedClock",clock?.entity?.id ?: JSONObject.NULL)
                        .put("subslotBytes",alt.subslotBytes).put("bitResolution",alt.bitResolution)
                        .put("clockAdvertises44100",clock?.ranges?.takeIf {it.isNotEmpty()}?.any {it.contains(44100)} ?: JSONObject.NULL)
                        .put("clockValid",clock?.valid ?: JSONObject.NULL)
                        .put("packetCapacityAdequate",if(capacity!=null && intervals!=null) capacity*intervals>=required else JSONObject.NULL)
                }))
                val admitted=native.optInt("uid",0)>0 && native.optInt("invalidIsoResult",0)==-1 && native.optInt("invalidIsoErrno",-1)==22
                report.put("rootlessIoctlPreflight",if(admitted) "VALIDATION_REACHED_NOT_STREAMING_PROOF" else "NOT_ESTABLISHED")
                    .put("conclusion",if(admitted && candidates.isNotEmpty()) "Candidate for a separately approved ownership/streaming experiment; no valid ISO transfer was submitted"
                        else "Rootless direct streaming feasibility remains unresolved or unsupported by this probe")
            } catch(e: CancellationException) {report.put("error","Cancelled or disconnected; connection cleanup follows")}
            catch(e: LinkageError) {report.put("error","Native helper unavailable for this runtime: $e")}
            catch(e: Exception) {report.put("error",e.toString())}
            finally {
                if(connection!=null) {
                    try {connection.close();report.put("connectionClosed",true)}
                    catch(e: Exception) {report.put("closeError",e.toString())}
                }
                withContext(NonCancellable+Dispatchers.IO) {
                    val payload=report.toString(2)
                    val saved=runCatching {
                        raw?.let {context.filesDir.resolve("direct-usb-descriptors.bin").writeBytes(it)}
                        context.filesDir.resolve("direct-usb-probe.json").writeText(payload)
                    }
                    val phase=when {
                        !report.optBoolean("connectionOpened") -> "Probe incomplete · no connection opened"
                        report.optBoolean("connectionClosed") -> "Probe complete · connection closed"
                        else -> "Probe ended · connection close failed"
                    }
                    mutable.update {it.copy(busy=false,phase=phase,report=payload,
                        error=saved.exceptionOrNull()?.toString() ?: report.optString("error").takeIf(String::isNotEmpty)
                            ?: report.optString("closeError").takeIf(String::isNotEmpty))}
                }
            }
        }
    }
    fun close() {job?.cancel();awaiting=null;context.unregisterReceiver(receiver)}
}

private fun deviceJson(device: UsbDevice)=JSONObject().put("name",device.deviceName)
    .put("product",device.productName ?: JSONObject.NULL).put("manufacturer",device.manufacturerName ?: JSONObject.NULL)
    .put("vendorId",device.vendorId).put("productId",device.productId).put("class",device.deviceClass)
    .put("configurationCount",device.configurationCount)
private fun ByteArray.hex()=joinToString("") {"%02x".format(it.toInt() and 255)}
private fun InterfaceAlt.json()=JSONObject().put("configuration",config).put("interface",number).put("alternate",alternate)
    .put("class",klass).put("subclass",subclass).put("protocol",protocol).put("controlInterface",controlInterface ?: JSONObject.NULL)
    .put("terminalLink",terminalLink ?: JSONObject.NULL).put("formats",formats ?: JSONObject.NULL)
    .put("formatType",formatType ?: JSONObject.NULL).put("channels",channels ?: JSONObject.NULL)
    .put("subslotBytes",subslotBytes ?: JSONObject.NULL).put("bitResolution",bitResolution ?: JSONObject.NULL)
    .put("isPcmIsoOut",pcmOut).put("endpoints",JSONArray(endpoints.map {JSONObject().put("address",it.address)
        .put("attributes",it.attributes).put("isIso",it.isIso).put("direction",if(it.isOut) "OUT" else "IN")
        .put("syncType",it.syncType).put("usageType",it.usageType).put("rawMaxPacketSize",it.rawMaxPacket)
        .put("interval",it.interval).put("ssBytesPerInterval",it.companionBytesPerInterval ?: JSONObject.NULL)}))
