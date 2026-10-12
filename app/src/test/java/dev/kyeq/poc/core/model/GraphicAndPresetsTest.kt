package dev.kyeq.poc.core.model

import dev.kyeq.poc.core.storage.FoundationSettingsCodec
import org.junit.Assert.*
import org.junit.Test

class GraphicAndPresetsTest {
    @Test fun headroomUsesMaximumBoostRatherThanSumAndPreservesExtraAttenuation() {
        assertEquals(0f, AutomaticHeadroom.inputGainDb(List(10) { 0f }), 0f)
        assertEquals(0f, AutomaticHeadroom.inputGainDb(List(10) { -3f }), 0f)
        assertEquals(-9f, AutomaticHeadroom.inputGainDb(List(10) { 6f }), 0f)
        assertEquals(-15f, AutomaticHeadroom.inputGainDb(List(10) { 12f }), 0f)
        assertEquals(-2f, AutomaticHeadroom.inputGainDb(List(10) { 0f }, PreampSettings(3f,2f)), 0f)
        assertEquals(-36f, AutomaticHeadroom.inputGainDb(List(10) { 12f }, PreampSettings(12f,12f)), 0f)
    }
    @Test fun productModelRejectsWrongCountNonFiniteOutOfRangeAndUnsafePreampSettings() {
        listOf(emptyList(), listOf(0f), List(10) { Float.NaN }, List(10) { Float.POSITIVE_INFINITY },
            List(10) { 13f }, List(10) { -13f }).forEach { assertThrows(IllegalArgumentException::class.java) { GraphicEqSettings(it) } }
        assertThrows(IllegalArgumentException::class.java) { PreampSettings(0f) }
        assertThrows(IllegalArgumentException::class.java) { PreampSettings(3f,Float.NaN) }
    }
    @Test fun customPresetLifecycleStoresGraphicAndRealInputGainPolicy() {
        val current = FoundationSettings(graphic = GraphicEqSettings(List(10) { 2f }, PreampSettings(4f,1f)), currentPresetId = null)
        val saved = PresetCatalog.save(current, "Daily", "one")
        assertEquals("one", saved.currentPresetId)
        val renamed = PresetCatalog.rename(saved, "one", "Travel")
        assertEquals("Travel", renamed.customPresets.single().name)
        val flat = PresetCatalog.load(renamed, "builtin:flat")
        assertTrue(flat.graphic.gainsDb.all { it == 0f })
        assertEquals(current.graphic, PresetCatalog.load(flat, "one").graphic)
        val deleted = PresetCatalog.delete(renamed, "one")
        assertTrue(deleted.customPresets.isEmpty()); assertNull(deleted.currentPresetId)
    }
    @Test fun builtInsAreReadOnlyAndDuplicateBlankOrControlCharacterNamesAreRejected() {
        val s = FoundationSettings()
        assertEquals(listOf("Flat","Vocal","Bass","Warm","Bright","V-Shape"), PresetCatalog.builtIns.map { it.name })
        assertThrows(IllegalArgumentException::class.java) { PresetCatalog.delete(s, "builtin:flat") }
        assertThrows(IllegalArgumentException::class.java) { PresetCatalog.rename(s, "builtin:flat", "Other") }
        listOf("", "flat", " x ", "x\ny").forEach { assertThrows(IllegalArgumentException::class.java) { PresetCatalog.save(s, it) } }
        val saved = PresetCatalog.save(s, "Daily", "one")
        assertThrows(IllegalArgumentException::class.java) { PresetCatalog.save(saved, "DAILY") }
    }
    @Test fun persistedPayloadRoundTripsUnicodeNamesBackendBypassNativeLayoutAndPreamp() {
        var s = FoundationSettings(enabled = false, backendPreference = BackendPreference.NATIVE_COMPATIBILITY,
            graphic = GraphicEqSettings(List(10) { it / 2f }, PreampSettings(4f,2f)),
            native = NativeEqSettings(listOf(60_000,230_000), listOf(2f,-3f)), currentPresetId = null)
        s = PresetCatalog.save(s, "Harian café 日本", "custom")
        val restored = FoundationSettingsCodec.decode(FoundationSettingsCodec.encode(s))
        assertEquals(s, restored.settings); assertNull(restored.warning)
    }
    @Test fun malformedAndFuturePayloadsLoadSafeFlatWithVisibleWarning() {
        val valid = FoundationSettingsCodec.encode(FoundationSettings())
        listOf("garbage", valid.replace("schema=1", "schema=99"),
            valid.replace("graphic.gains=0.0", "graphic.gains=NaN"),
            valid.replace("enabled=true", "enabled=maybe")).forEach {
            val decoded = FoundationSettingsCodec.decode(it)
            assertNotNull(decoded.warning); assertEquals(FoundationSettings(), decoded.settings)
        }
    }
    @Test fun realCapabilitiesCannotAdvertisePeqAndConnectedDevicesDoNotVerifyRoute() {
        val caps = AudioCapabilities()
        assertFalse(caps.supportsParametricEq); assertFalse(caps.supportsPeak)
        assertFalse(caps.supportsLowShelf); assertFalse(caps.supportsHighShelf); assertFalse(caps.supportsQ)
        assertFalse(OutputInformation(listOf(OutputDevice(1,"USB DAC",22,OutputCategory.USB_AUDIO))).activeRouteVerified)
    }
}
