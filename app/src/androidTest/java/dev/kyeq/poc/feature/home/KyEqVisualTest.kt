package dev.kyeq.poc.feature.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.core.audio.SessionState
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.core.storage.StoredFoundation
import dev.kyeq.poc.feature.appearance.ThemePreference
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Test-only metadata and art. These captures do not demonstrate real third-party audio processing. */
class KyEqVisualTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun fixture(native:Boolean=false,enabled:Boolean=true):FoundationState {
        val gains=PresetCatalog.builtIns.first{it.id=="builtin:warm"}.graphic
        val centers=if(native)listOf(60_000,230_000,910_000,3_600_000,14_000_000)
            else GraphicEqDefinition.nominalHz.map{(it*1000).toInt()}
        val engine=EngineSnapshot(target=SessionTarget(77,"com.spotify.music",SessionSource.PLAYER_BROADCAST),
            engineKind=if(native)EngineKind.NATIVE_EQUALIZER else EngineKind.DYNAMICS_PROCESSING,
            hasControl=true,enabled=enabled,architectureVerified=!native,
            capabilities=AudioCapabilities(bands=centers.mapIndexed{i,hz->EqBand(i,hz,0)},
                minMilliBel=-1200,maxMilliBel=1200,supportsPreamp=!native,
                topology=if(native)GraphicTopology.NATIVE_FIXED_CENTERS else GraphicTopology.SPECTRAL_RANGES,channelCount=2))
        return FoundationState(StoredFoundation(FoundationSettings(enabled=enabled,graphic=gains,currentPresetId="builtin:warm"),loaded=true),
            AudioRuntimeState(running=true,mediaAccess=true,session=SessionState(engine),
                player=PlayerSnapshot(packageName="com.spotify.music",title="Evening light",artist="kyEQ visual fixture",
                    artwork=artwork(),playing=true,actions=2L or 16L or 32L or 256L,positionMs=73_000,durationMs=245_000)))
    }

    private fun artwork():Bitmap=Bitmap.createBitmap(600,600,Bitmap.Config.ARGB_8888).also { bitmap ->
        val canvas=Canvas(bitmap); val paint=Paint(Paint.ANTI_ALIAS_FLAG)
        canvas.drawColor(Color.rgb(179,144,124))
        paint.color=Color.rgb(207,178,141); canvas.drawCircle(300f,220f,170f,paint)
        paint.color=Color.rgb(110,116,98);canvas.drawRect(0f,355f,600f,600f,paint)
        paint.color=Color.rgb(64,82,76);canvas.drawOval(-100f,320f,750f,870f,paint)
        paint.color=Color.rgb(219,209,183);paint.textSize=26f
        canvas.drawText("E V E N I N G   L I G H T",46f,70f,paint)
    }

    private fun capture(name:String) {
        compose.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        android.os.SystemClock.sleep(250)
        val folder=File(compose.activity.getExternalFilesDir(null),"screenshots").apply{mkdirs()}
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot().let { image ->
            File(folder,name+".png").outputStream().use { image.compress(Bitmap.CompressFormat.PNG,100,it) }
        }
    }

    @Test fun lightAndDarkHomeAndIndependentControls() {
        var state by mutableStateOf(fixture())
        var theme by mutableStateOf(ThemePreference.LIGHT)
        compose.setContent {
            KyEqHomeContent(state,theme,HomeActions(onGraphicGain={index,gain->
                state=state.copy(stored=state.stored.copy(settings=state.settings.copy(
                    graphic=state.settings.graphic.copy(gainsDb=state.settings.graphic.gainsDb.toMutableList().also{it[index]=gain}),
                    currentPresetId=null)))
            }))
        }
        compose.onNodeWithText("Evening light").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").assertIsEnabled()
        capture("fixture-light-home")
        compose.onNodeWithTag("eq-panel").performScrollTo()
        for(i in 0..9)compose.onNodeWithTag("eq-band-"+i).assertExists()
        compose.onNodeWithContentDescription("31 Hz equalizer").performSemanticsAction(SemanticsActions.SetProgress){it(6f)}
        compose.runOnIdle { assertEquals(6f,state.settings.graphic.gainsDb[0]);assertEquals(2f,state.settings.graphic.gainsDb[1]) }
        capture("fixture-light-eq")
        compose.runOnIdle { theme=ThemePreference.DARK }
        compose.waitForIdle()
        capture("fixture-dark-eq")
        compose.onNodeWithTag("home-scroll").performTouchInput { swipeDown(startY=100f,endY=1200f) }
        compose.onNodeWithTag("wordmark").performScrollTo()
        capture("fixture-dark-home")
    }

    @Test fun nativeFallbackNeverShowsTenControls() {
        compose.setContent{KyEqHomeContent(fixture(native=true),ThemePreference.LIGHT)}
        compose.onNodeWithTag("eq-panel").performScrollTo()
        compose.onNodeWithText("Compatibility EQ").assertExists()
        for(i in 0..4)compose.onNodeWithTag("eq-band-"+i).assertExists()
        for(i in 5..9)compose.onNodeWithTag("eq-band-"+i).assertDoesNotExist()
        compose.onNodeWithText("Auto headroom").assertDoesNotExist()
        capture("fixture-native-five-bands")
        compose.onNodeWithTag("presets").performScrollTo().performClick()
        compose.onNodeWithText("Save current").assertIsNotEnabled()
        capture("fixture-native-presets")
    }

    @Test fun emptyBypassErrorAndLargeFontRemainReadable() {
        var state by mutableStateOf(FoundationState(StoredFoundation(loaded=true)))
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density,1.5f)) {
                Box(Modifier.width(320.dp).fillMaxHeight()) {
                    KyEqHomeContent(state,ThemePreference.LIGHT)
                }
            }
        }
        compose.onNodeWithText("Your music, tuned.").assertExists()
        compose.onNodeWithContentDescription("Play").assertIsNotEnabled()
        capture("fixture-small-large-font-empty")
        compose.runOnIdle { state=fixture(enabled=false) }
        compose.onNodeWithTag("eq-panel").performScrollTo()
        compose.onNodeWithTag("eq-master").assertIsOff()
        capture("fixture-small-large-font-bypass")
        compose.runOnIdle { state=fixture().let {
            it.copy(audio=it.audio.copy(session=SessionState(it.audio.session.engine.copy(hasControl=false,error="Injected attachment failure"))))
        }}
        compose.onNodeWithText("Equalizer couldn't connect").performScrollTo().assertIsDisplayed()
        capture("fixture-small-large-font-error")
    }

    @Test fun presetsCrudAndHiddenDiagnosticsUseRealActions() {
        var state by mutableStateOf(fixture())
        var diagnostics=false
        fun edit(block:(FoundationSettings)->FoundationSettings) {
            state=state.copy(stored=state.stored.copy(settings=block(state.settings)))
        }
        compose.setContent {
            KyEqHomeContent(state,ThemePreference.LIGHT,HomeActions(
                onPresetSave={name->edit{PresetCatalog.save(it,name)}},
                onPresetRename={id,name->edit{PresetCatalog.rename(it,id,name)}},
                onPresetDelete={id->edit{PresetCatalog.delete(it,id)}},
                onPresetLoad={id->edit{PresetCatalog.load(it,id)}},
            ),onDiagnostics={diagnostics=true})
        }
        compose.onNodeWithTag("wordmark").performTouchInput { longClick() }
        compose.runOnIdle { assertTrue(diagnostics) }
        compose.onNodeWithText("Heard change").assertDoesNotExist()
        compose.onNodeWithText("Parametric").assertDoesNotExist()
        compose.onNodeWithTag("presets").performScrollTo().performClick()
        capture("fixture-preset-sheet")
        compose.onNodeWithText("Save current").performClick()
        compose.onNodeWithText("Name").performTextInput("Evening")
        compose.onNodeWithText("Save",useUnmergedTree=true).performClick()
        compose.onNodeWithTag("preset-list").performScrollToNode(hasText("Evening"))
        compose.onNodeWithContentDescription("Manage Evening",useUnmergedTree=true).performClick()
        compose.onNodeWithText("Rename").performClick()
        compose.onNodeWithText("Name").performTextReplacement("Quiet evening")
        compose.onNodeWithText("Save",useUnmergedTree=true).performClick()
        compose.runOnIdle { assertEquals("Quiet evening",state.settings.customPresets.single().name) }
        capture("fixture-custom-presets")
        compose.onNodeWithText("Flat").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("builtin:flat",state.settings.currentPresetId) }
        compose.onNodeWithTag("presets").performClick()
        compose.onNodeWithText("Quiet evening").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(state.settings.customPresets.single().id,state.settings.currentPresetId) }
        compose.onNodeWithTag("presets").performClick()
        compose.onNodeWithTag("preset-list").performScrollToNode(hasText("Quiet evening"))
        compose.onNodeWithContentDescription("Manage Quiet evening",useUnmergedTree=true).performClick()
        compose.onNodeWithText("Delete",useUnmergedTree=true).performClick()
        compose.onNodeWithText("Delete",useUnmergedTree=true).performClick()
        compose.runOnIdle { assertTrue(state.settings.customPresets.isEmpty()) }
    }
}
