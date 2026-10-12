package dev.kyeq.poc.feature.home

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.compose.ui.geometry.Offset
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.model.FoundationSettings
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.foundation.FoundationViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import dev.kyeq.poc.core.player.PlaybackSource

/** Executes the real activity, ViewModel and DataStore on the dedicated emulator. */
class KyEqProductionUiTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Before fun openPreservedSystemEqMode() {
        compose.runOnIdle { KyEqGraph.player.selectSource(PlaybackSource.EXTERNAL_SESSION) }
        compose.waitUntil(10000) { KyEqGraph.player.source.value==PlaybackSource.EXTERNAL_SESSION }
    }
    @Test fun continuousSliderGesturePublishesBeforeReleaseThenCommitsFinalValue() {
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) {
            "This test resets settings; run only on the dedicated emulator."
        }
        runBlocking { KyEqGraph.repository.update { FoundationSettings() } }
        compose.waitUntil(5000) { KyEqGraph.repository.state.value.loaded }
        for ((index, label) in listOf(5 to "1k", 1 to "62", 8 to "8k")) {
            compose.onNodeWithTag("eq-panel").performScrollTo()
            val slider = compose.onNodeWithContentDescription("$label Hz equalizer").performScrollTo().assertIsEnabled()
            slider.performTouchInput {
                down(center)
                moveTo(center + Offset(0f, -height * .25f), delayMillis = 32)
                moveTo(center + Offset(0f, height * .15f), delayMillis = 32)
                moveTo(center + Offset(0f, -height * .3f), delayMillis = 32)
            }
            try {
                compose.waitUntil(5000) { KyEqGraph.repository.state.value.gainsPendingPersistence }
            } catch (error: Throwable) {
                throw AssertionError("No held-drag preview for $label: gains=${KyEqGraph.repository.state.value.settings.graphic.gainsDb}; bounds=${slider.fetchSemanticsNode().boundsInRoot}", error)
            }
            var finalGain = 0f
            compose.runOnIdle {
                finalGain = KyEqGraph.repository.state.value.settings.graphic.gainsDb[index]
                assertTrue(finalGain != 0f)
                // Preview already reached the real ViewModel state while the finger is still down.
                assertTrue(KyEqGraph.repository.state.value.gainsPendingPersistence)
            }
            slider.performTouchInput { up() }
            compose.waitUntil(5000) { !KyEqGraph.repository.state.value.gainsPendingPersistence }
            compose.runOnIdle { assertEquals(finalGain, KyEqGraph.repository.state.value.settings.graphic.gainsDb[index], 0f) }
        }
        compose.activityRule.scenario.recreate()
        compose.waitUntil(5000) { KyEqGraph.repository.state.value.loaded }
        compose.runOnIdle {
            assertTrue(listOf(5, 1, 8).all { KyEqGraph.repository.state.value.settings.graphic.gainsDb[it] != 0f })
            assertFalse(KyEqGraph.repository.state.value.gainsPendingPersistence)
        }
    }
    @Test fun presetThemeAndDiagnosticsSurviveUiIntegrationAndActivityRecreation() {
        check(android.os.Build.FINGERPRINT.contains("generic") || android.os.Build.MODEL.contains("sdk")) {
            "This test resets settings; run only on the dedicated emulator."
        }
        runBlocking{KyEqGraph.repository.update{FoundationSettings()}}
        compose.waitUntil(5000){KyEqGraph.repository.state.value.loaded}
        compose.onNodeWithTag("presets").performScrollTo().performClick()
        compose.onNodeWithText("Save current").performClick()
        compose.onNodeWithText("Name").performTextInput("Persistent sound")
        compose.onNodeWithText("Save",useUnmergedTree=true).performClick()
        compose.waitUntil(5000){KyEqGraph.repository.state.value.settings.customPresets.any{it.name=="Persistent sound"}}
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("wordmark").performScrollTo()
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.onNodeWithText("Dark").performScrollTo().performClick()
        compose.waitUntil(5000){
            ViewModelProvider(compose.activity)[FoundationViewModel::class.java].appearance.value.theme==ThemePreference.DARK
        }
        compose.onNodeWithText("Done").performClick()
        compose.activityRule.scenario.recreate()
        compose.waitUntil(5000){
            ViewModelProvider(compose.activity)[FoundationViewModel::class.java].appearance.value.loaded
        }
        compose.runOnIdle{
            assertEquals(ThemePreference.DARK,ViewModelProvider(compose.activity)[FoundationViewModel::class.java].appearance.value.theme)
            assertEquals("Persistent sound",KyEqGraph.repository.state.value.settings.customPresets.single().name)
        }
        compose.onNodeWithTag("presets").performScrollTo().performClick()
        compose.onNodeWithTag("preset-list").performScrollToNode(hasText("Persistent sound"))
        compose.onNode(hasText("Persistent sound") and hasAnyAncestor(hasTestTag("preset-list"))).assertIsDisplayed()
        compose.onNodeWithTag("preset-list").performScrollToNode(hasText("Done"))
        compose.onNodeWithText("Done").performClick()
        compose.onNodeWithTag("wordmark").performScrollTo().performTouchInput{longClick()}
        compose.onNodeWithText("HIDDEN AUDIO DIAGNOSTICS").assertExists()
        compose.onNodeWithText("Export local test report").performScrollTo().assertExists()
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithTag("wordmark").assertExists()
    }
}
