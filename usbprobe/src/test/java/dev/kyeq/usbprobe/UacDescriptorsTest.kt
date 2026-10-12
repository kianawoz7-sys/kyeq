package dev.kyeq.usbprobe

import org.junit.Assert.*
import org.junit.Test

class UacDescriptorsTest {
    private fun bytes(vararg values: Int)=values.map {it.toByte()}.toByteArray()
    private fun descriptorFixture()=bytes(
        9,2,0,0,2,1,0,128,50,
        8,11,3,2,1,0,32,0,
        9,4,3,0,0,1,1,32,0,
        8,36,10,10,3,7,0,0,
        8,36,11,11,1,10,1,0,
        17,36,2,20,1,1,0,11,2,3,0,0,0,0,0,0,0,
        9,4,4,0,0,1,2,32,0,
        9,4,4,2,2,1,2,32,0,
        16,36,1,20,0,1,1,0,0,0,2,3,0,0,0,0,
        6,36,2,1,2,16,
        7,5,1,5,192,0,1,
        7,5,130,17,4,0,4
    )
    @Test fun uac2InterfacesAlternatesFormatsAndExplicitFeedbackAreRetained() {
        val r=UacParser.parse(descriptorFixture())
        assertEquals(3,r.interfaces.size)
        val alt=r.interfaces.single {it.alternate==2}
        assertTrue(alt.pcmOut);assertEquals(4,alt.number);assertEquals(3,alt.controlInterface)
        assertEquals(2,alt.channels);assertEquals(2,alt.subslotBytes);assertEquals(16,alt.bitResolution)
        assertEquals(11,r.terminalClock(alt));assertEquals(1,alt.endpoints.first().syncType)
        assertFalse(alt.endpoints.last().isOut);assertEquals(1,alt.endpoints.last().usageType)
        assertTrue(r.warnings.isEmpty())
    }
    @Test fun malformedLengthsNeverLoopOrReadPastBuffer() {
        for(input in listOf(bytes(0,4),bytes(1,4),bytes(99,4,0),bytes(9),bytes(2,36))) {
            val r=UacParser.parse(input)
            assertTrue(r.interfaces.isEmpty())
        }
    }
    @Test fun shortClockSelectorIsRejected() {
        val r=UacParser.parse(bytes(9,4,3,0,0,1,1,32,0,7,36,11,11,3,10,1))
        assertTrue(r.clocks.isEmpty());assertTrue(r.warnings.any {it.contains("selector")})
    }
    @Test fun uac1FormatBytesAreNotMisinterpretedAsUac2ClockCapabilities() {
        val raw=descriptorFixture()
        val altered=raw.copyOf();altered[9+8+7]=0
        val r=UacParser.parse(altered)
        assertTrue(r.clocks.isEmpty());assertTrue(r.warnings.any {it.contains("Non-UAC2")})
    }
    @Test fun highSpeedPacketTransactionsAndIntervalsAreCalculatedFromDescriptors() {
        val ep=Endpoint(1,5,192 or (2 shl 11),2)
        assertEquals(576,ep.capacity(3));assertEquals(4000.0,ep.serviceIntervalsPerSecond(3)!!,0.0)
        assertNull(ep.capacity(2));assertEquals(192,ep.copy(rawMaxPacket=192).capacity(2))
        assertEquals(500.0,ep.serviceIntervalsPerSecond(2)!!,0.0)
        assertNull(ep.capacity(-1));assertNull(ep.capacity(5))
        ep.companionBytesPerInterval=1024;assertEquals(1024,ep.capacity(5))
        assertNull(ep.copy(interval=0).serviceIntervalsPerSecond(3))
    }
    private fun rangeData()=bytes(1,0,68,172,0,0,128,187,0,0,60,15,0,0)
    @Test fun rangesSupportDiscreteStepsWithoutInventingEveryIntermediateRate() {
        val ranges=UacClockReader.parseRanges(rangeData())
        assertTrue(ranges.single().contains(44100));assertTrue(ranges.single().contains(48000))
        assertFalse(ranges.single().contains(46000));assertFalse(ranges.single().contains(96000))
        assertTrue(RateRange(44100,48000,0).contains(46000))
    }
    @Test fun malformedRangesAreRejectedIncludingZeroFrequencyAndOverflowedUnsignedValues() {
        assertTrue(UacClockReader.parseRanges(bytes(255,255)).isEmpty())
        assertTrue(UacClockReader.parseRanges(rangeData().dropLast(1).toByteArray()).isEmpty())
        val invalid=rangeData().copyOf();for(i in 2..5) invalid[i]=0
        assertTrue(UacClockReader.parseRanges(invalid).isEmpty())
        assertEquals(4294967295L,bytes(255,255,255,255).u32(0))
    }
    @Test fun clockReadsUseActualControlInterfaceAndEntityAndOnlyInRequests() {
        val calls=mutableListOf<List<Int>>()
        val read=UacClockReader.read(ClockEntity(1,3,10,"SOURCE",7),ReadControl {request,value,index,length ->
            calls.add(listOf(request,value,index,length))
            val data=when {value==512 -> bytes(1);request==1 -> bytes(68,172,0,0);length==2 -> bytes(1,0);else -> rangeData()}
            ControlRead(data.size,0,data)
        })
        assertEquals(44100L,read.currentHz);assertEquals(true,read.valid);assertTrue(read.ranges.single().contains(44100))
        assertEquals(4,calls.size);assertTrue(calls.all {it[2]==(10 shl 8 or 3) && it[0] in 1..2})
    }
    @Test fun busyKernelInterfaceDoesNotBecomeAFakeSupportedFrequency() {
        val read=UacClockReader.read(ClockEntity(1,3,10,"SOURCE",7),ReadControl {_,_,_,_ -> ControlRead(-1,16,byteArrayOf())})
        assertNull(read.currentHz);assertNull(read.valid);assertTrue(read.ranges.isEmpty())
        assertTrue(read.events.all {it.contains("errno=16")})
    }
    @Test fun selectorClockResolutionIsScopedAndCycleSafe() {
        val source=ClockReadback(ClockEntity(1,3,10,"SOURCE",7),ranges=listOf(RateRange(44100,44100,0)))
        val selector=ClockReadback(ClockEntity(1,3,11,"SELECTOR",1,listOf(10)),selectedPin=1)
        assertEquals(source,UacClockReader.resolveSource(1,3,11,listOf(source,selector)))
        assertNull(UacClockReader.resolveSource(1,0,11,listOf(source,selector)))
        assertNull(UacClockReader.resolveSource(1,3,11,listOf(selector.copy(entity=selector.entity.copy(sources=listOf(11))))))
        assertNull(UacClockReader.resolveSource(1,3,11,listOf(source,selector.copy(selectedPin=null))))
    }
    @Test fun unsupportedMultiplierOrUnreadableControlsStayUnknown() {
        var queried=false
        val transport=ReadControl {_,_,_,_ -> queried=true;error("No request expected")}
        assertNull(UacClockReader.read(ClockEntity(1,3,10,"SOURCE",0),transport).currentHz)
        assertNull(UacClockReader.read(ClockEntity(1,3,12,"MULTIPLIER",7,listOf(10)),transport).currentHz)
        assertFalse(queried)
    }
    @Test fun duplicateEntityNumbersInDifferentConfigurationsAreKeptSeparate() {
        val second=descriptorFixture().copyOf();second[5]=2
        val r=UacParser.parse(descriptorFixture()+second)
        assertEquals(4,r.clocks.size);assertFalse(r.warnings.any {it.contains("Duplicate clock")})
        assertEquals(setOf(1,2),r.interfaces.filter {it.pcmOut}.map {it.config}.toSet())
    }
    @Test fun reservedBandwidthAndControlFieldsDoNotInventSupport() {
        assertNull(Endpoint(1,5,192 or (3 shl 11),1).capacity(3))
        var called=false
        val r=UacClockReader.read(ClockEntity(1,0,1,"SOURCE",2),ReadControl {_,_,_,_ -> called=true;error("Reserved control pair is not readable")})
        assertFalse(called);assertNull(r.currentHz)
        assertNull(UacClockReader.read(ClockEntity(1,0,0,"SOURCE",7),ReadControl {_,_,_,_ -> error("Invalid entity")}).currentHz)
    }
}
