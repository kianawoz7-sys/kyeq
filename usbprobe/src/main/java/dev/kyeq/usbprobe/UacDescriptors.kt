package dev.kyeq.usbprobe

/** USB-IF UAC2 wire descriptors. Nominal rates are never inferred from a DAC model name. */
data class Endpoint(val address: Int, val attributes: Int, val rawMaxPacket: Int, val interval: Int,
    var companionBytesPerInterval: Int? = null) {
    val isIso get() = attributes and 3 == 1
    val isOut get() = address and 0x80 == 0
    val syncType get() = (attributes shr 2) and 3
    val usageType get() = (attributes shr 4) and 3
    fun capacity(speed: Int): Int? = when (speed) {
        2 -> (rawMaxPacket and 0x7ff).takeIf {rawMaxPacket and 0xf800==0}
        3 -> if((rawMaxPacket shr 11) and 3==3) null else (rawMaxPacket and 0x7ff) * (1 + ((rawMaxPacket shr 11) and 3))
        5, 6 -> companionBytesPerInterval
        else -> null
    }
    fun serviceIntervalsPerSecond(speed: Int): Double? {
        if (interval !in 1..16) return null
        return when(speed) { 2 -> 1000.0; 3,5,6 -> 8000.0; else -> return null } / (1 shl (interval-1))
    }
}
data class InterfaceAlt(val config: Int, val number: Int, val alternate: Int, val klass: Int,
    val subclass: Int, val protocol: Int, val expectedEndpoints: Int,
    var controlInterface: Int? = null, var terminalLink: Int? = null, var formats: Long? = null,
    var formatType: Int? = null, var channels: Int? = null, var subslotBytes: Int? = null,
    var bitResolution: Int? = null, val endpoints: MutableList<Endpoint> = mutableListOf()) {
    val uac2 get() = klass == 1 && protocol == 0x20
    val pcmOut get() = uac2 && subclass==2 && formatType==1 && formats?.and(1L)==1L &&
        channels in 1..32 && subslotBytes in 1..4 && bitResolution in 1..32 &&
        (bitResolution ?: 0) <= (subslotBytes ?: 0)*8 && endpoints.any {it.isIso && it.isOut && it.usageType==0}
}
data class ClockEntity(val config: Int, val controlInterface: Int, val id: Int, val type: String,
    val controls: Int, val sources: List<Int> = emptyList(), val attributes: Int? = null)
data class Terminal(val config: Int, val controlInterface: Int, val id: Int, val clock: Int)
data class UacDescriptors(val interfaces: List<InterfaceAlt>, val clocks: List<ClockEntity>,
    val terminals: List<Terminal>, val warnings: List<String>) {
    fun terminalClock(alt: InterfaceAlt): Int? = terminals.singleOrNull { it.config==alt.config &&
        it.controlInterface==alt.controlInterface && it.id==alt.terminalLink }?.clock
}

object UacParser {
    private data class Association(val config: Int, val first: Int, val count: Int, val klass: Int)
    fun parse(raw: ByteArray): UacDescriptors {
        val interfaces=mutableListOf<InterfaceAlt>(); val clocks=mutableListOf<ClockEntity>()
        val terminals=mutableListOf<Terminal>(); val warnings=mutableListOf<String>(); val associations=mutableListOf<Association>()
        var config=0; var current: InterfaceAlt?=null; var lastEndpoint: Endpoint?=null; var offset=0
        while(offset<raw.size) {
            if(raw.size-offset<2) {warnings.add("Truncated descriptor header at $offset");break}
            val length=raw.u8(offset); val type=raw.u8(offset+1)
            if(length<2 || length>raw.size-offset) {warnings.add("Invalid/truncated descriptor length $length at $offset");break}
            val d=raw.copyOfRange(offset,offset+length)
            when(type) {
                2 -> if(length>=9) {config=d.u8(5);current=null;lastEndpoint=null}
                    else warnings.add("Short configuration descriptor at $offset")
                11 -> if(length>=8) associations.add(Association(config,d.u8(2),d.u8(3),d.u8(4)))
                4 -> {
                    lastEndpoint=null
                    if(length>=9) {
                        current=InterfaceAlt(config,d.u8(2),d.u8(3),d.u8(5),d.u8(6),d.u8(7),d.u8(4))
                        interfaces.add(current)
                    } else {current=null;warnings.add("Short interface descriptor at $offset")}
                }
                5 -> if(length>=7 && current!=null) {
                    lastEndpoint=Endpoint(d.u8(2),d.u8(3),d.u16(4),d.u8(6));current.endpoints.add(lastEndpoint)
                } else warnings.add("Orphan/short endpoint descriptor at $offset")
                48 -> if(length>=6) lastEndpoint?.companionBytesPerInterval=d.u16(4)
                36 -> {
                    val alt=current
                    if(alt?.uac2==true && length>=3) {
                        val subtype=d.u8(2)
                        if(alt.subclass==1) {
                            when(subtype) {
                                2 -> if(length>=17) terminals.add(Terminal(config,alt.number,d.u8(3),d.u8(7)))
                                3 -> if(length>=12) terminals.add(Terminal(config,alt.number,d.u8(3),d.u8(8)))
                                10 -> if(length>=8) clocks.add(ClockEntity(config,alt.number,d.u8(3),"SOURCE",d.u8(5),attributes=d.u8(4)))
                                11 -> if(length>=7 && length>=7+d.u8(4)) {
                                    val count=d.u8(4)
                                    clocks.add(ClockEntity(config,alt.number,d.u8(3),"SELECTOR",d.u8(5+count),
                                        (0 until count).map {d.u8(5+it)}))
                                } else warnings.add("Truncated clock selector at $offset")
                                12 -> if(length>=7) clocks.add(ClockEntity(config,alt.number,d.u8(3),"MULTIPLIER",d.u8(5),listOf(d.u8(4))))
                            }
                        } else if(alt.subclass==2) {
                            if(subtype==1 && length>=16) {alt.terminalLink=d.u8(3);alt.formats=d.u32(6);alt.channels=d.u8(10);alt.formatType=d.u8(5)}
                            if(subtype==2 && length>=6 && d.u8(3)==1) {alt.subslotBytes=d.u8(4);alt.bitResolution=d.u8(5)}
                        }
                    }
                }
            }
            offset+=length
        }
        for(alt in interfaces) {
            if(alt.subclass==2 && alt.uac2) {
                val association=associations.singleOrNull {it.config==alt.config && it.klass==1 && alt.number in it.first until it.first+it.count}
                alt.controlInterface=if(association!=null) interfaces.firstOrNull {it.config==alt.config && it.number==association.first && it.uac2 && it.subclass==1}?.number
                    else interfaces.filter {it.config==alt.config && it.uac2 && it.subclass==1}.distinctBy {it.number}.singleOrNull()?.number
                if(alt.controlInterface==null) warnings.add("Unresolved AudioControl scope for interface ${alt.number}/${alt.alternate}")
            }
            if(alt.expectedEndpoints!=alt.endpoints.size) warnings.add("Endpoint count mismatch for ${alt.number}/${alt.alternate}")
        }
        if(interfaces.any {it.klass==1 && it.protocol!=0x20}) warnings.add("Non-UAC2 audio descriptors retained; clock parsing not attempted for them")
        if(clocks.distinctBy {Triple(it.config,it.controlInterface,it.id)}.size!=clocks.size) warnings.add("Duplicate clock entity identity")
        return UacDescriptors(interfaces,clocks,terminals,warnings)
    }
}

data class RateRange(val minimum: Long,val maximum: Long,val resolution: Long) {
    fun contains(rate: Long) = rate in minimum..maximum && (resolution==0L || (rate-minimum)%resolution==0L)
}
data class ControlRead(val result: Int,val errno: Int,val bytes: ByteArray)
fun interface ReadControl { fun read(request: Int,value: Int,index: Int,length: Int): ControlRead }
data class ClockReadback(val entity: ClockEntity,val currentHz: Long?=null,val valid: Boolean?=null,
    val selectedPin: Int?=null,val ranges: List<RateRange> = emptyList(),val events: List<String> = emptyList())

object UacClockReader {
    fun read(entity: ClockEntity,transport: ReadControl): ClockReadback {
        if(entity.id !in 1..255 || entity.controlInterface !in 0..255)
            return ClockReadback(entity,events=listOf("Invalid clock/control interface identity; not queried"))
        val events=mutableListOf<String>()
        fun query(request: Int,selector: Int,size: Int): ByteArray? {
            val index=(entity.id shl 8) or entity.controlInterface
            val r=transport.read(request,selector shl 8,index,size)
            events.add("IN req=$request value=${selector shl 8} index=$index length=$size result=${r.result} errno=${r.errno}")
            return r.bytes.takeIf {r.result==size && it.size==size}
        }
        if(entity.type=="SELECTOR") {
            val pin=if(entity.controls and 1 !=0) query(1,1,1)?.u8(0) else null
            return ClockReadback(entity,selectedPin=pin?.takeIf {it in 1..entity.sources.size},events=events)
        }
        if(entity.type!="SOURCE") return ClockReadback(entity,events=listOf("Multiplier clock: effective rate unresolved in this minimal probe"))
        val current=if(entity.controls and 1 !=0) query(1,1,4)?.u32(0)?.takeIf {it>0} else null
        val valid=if((entity.controls shr 2) and 1 !=0) query(1,2,1)?.u8(0)?.let {when(it) {0 -> false;1 -> true;else -> {events.add("Invalid CLOCK_VALID value $it");null}}} else null
        val header=if(entity.controls and 1 !=0) query(2,1,2) else null
        val ranges=if(header!=null) {
            val count=header.u16(0)
            if(count !in 1..128) {events.add("Invalid/unsupported RANGE count $count");emptyList()}
            else query(2,1,2+12*count)?.let {bytes -> parseRanges(bytes,events)} ?: emptyList()
        } else emptyList()
        return ClockReadback(entity,current,valid,ranges=ranges,events=events)
    }
    fun parseRanges(bytes: ByteArray,events: MutableList<String> = mutableListOf()): List<RateRange> {
        if(bytes.size<2) {events.add("Truncated RANGE header");return emptyList()}
        val count=bytes.u16(0)
        if(count !in 1..128 || bytes.size!=2+12*count) {events.add("Malformed RANGE size/count");return emptyList()}
        val ranges=(0 until count).map {i -> val offset=2+12*i;RateRange(bytes.u32(offset),bytes.u32(offset+4),bytes.u32(offset+8))}
        if(ranges.any {it.minimum==0L || it.minimum>it.maximum}) {events.add("Invalid frequency range");return emptyList()}
        return ranges
    }
    fun resolveSource(config: Int,control: Int,id: Int,reads: List<ClockReadback>,visited: Set<Int> = emptySet()): ClockReadback? {
        if(id in visited) return null
        val r=reads.singleOrNull {it.entity.config==config && it.entity.controlInterface==control && it.entity.id==id} ?: return null
        return when(r.entity.type) {
            "SOURCE" -> r
            "SELECTOR" -> r.selectedPin?.let {r.entity.sources.getOrNull(it-1)}?.let {resolveSource(config,control,it,reads,visited+id)}
            else -> null
        }
    }
}
internal fun ByteArray.u8(index: Int)=this[index].toInt() and 255
internal fun ByteArray.u16(index: Int)=u8(index) or (u8(index+1) shl 8)
internal fun ByteArray.u32(index: Int)=(0..3).fold(0L) {value,i -> value or (u8(index+i).toLong() shl (8*i))}
