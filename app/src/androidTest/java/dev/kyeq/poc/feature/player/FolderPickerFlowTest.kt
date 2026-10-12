package dev.kyeq.poc.feature.player

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.core.player.PlaybackSource
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

/** Checks the Intent produced by the real Compose button/Activity Result contract. */
class FolderPickerFlowTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()

    @Before fun ready() {
        check(Build.MODEL.contains("sdk")||Build.FINGERPRINT.contains("generic"))
        compose.runOnIdle {KyEqGraph.player.selectSource(PlaybackSource.INTERNAL_PLAYER)}
        compose.waitUntil(30000) {KyEqGraph.library.state.value.let {it.loaded&&!it.scanning}}
        compose.onNodeWithText("Library").performScrollTo().performClick()
    }

    @Test fun musicFoldersOpensManagerFirstAndOnlyAddLaunchesTreePicker() {
        StoragePickerMonitor().use {monitor ->
            compose.onNodeWithTag("manage-music-folders").performClick()
            compose.onNodeWithTag("music-folders-sheet").assertExists()
            compose.onNodeWithTag("library-sheet").assertDoesNotExist()
            assertTrue("Music folders must not launch a picker",monitor.intents.isEmpty())
            compose.onNodeWithTag("add-music-folder").performClick()
            compose.waitUntil(5000) {monitor.intents.isNotEmpty()}
            assertTreeOnly(monitor.intents.single())
            // Cancellation leaves management open and does not substitute the file picker.
            compose.onNodeWithTag("music-folders-sheet").assertExists()
        }
    }

    @Test fun managerSurvivesActivityRecreationAndBackDoesNotLaunchAPicker() {
        StoragePickerMonitor().use {monitor ->
            compose.onNodeWithTag("manage-music-folders").performClick()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithTag("music-folders-sheet").assertExists()
            assertTrue(monitor.intents.isEmpty())
            compose.onNodeWithTag("add-music-folder").performClick()
            compose.waitUntil(5000) {monitor.intents.isNotEmpty()}
            assertTreeOnly(monitor.intents.single())
            compose.onNodeWithText("Done").performClick()
            compose.onNodeWithTag("library-sheet").assertExists()
            assertEquals(1,monitor.intents.size)
        }
    }

    @Test fun importFilesIsASeparateMultipleAudioDocumentWorkflow() {
        StoragePickerMonitor().use {monitor ->
            compose.onNodeWithTag("import-audio-files").performClick()
            compose.waitUntil(5000) {monitor.intents.isNotEmpty()}
            val intent=monitor.intents.single()
            assertEquals(Intent.ACTION_OPEN_DOCUMENT,intent.action)
            assertEquals("*/*",intent.type)
            assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false))
            assertArrayEquals(arrayOf("audio/*"),intent.getStringArrayExtra(Intent.EXTRA_MIME_TYPES))
            compose.onNodeWithTag("library-sheet").assertExists()
            compose.onNodeWithTag("music-folders-sheet").assertDoesNotExist()
        }
    }
}

internal fun assertTreeOnly(intent:Intent) {
    assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE,intent.action)
    assertNull("Tree selection must not have a file MIME filter",intent.type)
    assertFalse(intent.hasCategory(Intent.CATEGORY_OPENABLE))
    assertFalse(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE,false))
    assertFalse(intent.hasExtra(Intent.EXTRA_MIME_TYPES))
}

/** Observes actual outgoing intents; optionally cancels before the external picker opens. */
internal class StoragePickerMonitor(private val cancel:Boolean=true):Instrumentation.ActivityMonitor(),AutoCloseable {
    val intents=CopyOnWriteArrayList<Intent>()
    private val instrumentation=InstrumentationRegistry.getInstrumentation()
    init {instrumentation.addMonitor(this)}
    override fun onStartActivity(intent:Intent):Instrumentation.ActivityResult? {
        if(intent.action !in setOf(Intent.ACTION_OPEN_DOCUMENT_TREE,Intent.ACTION_OPEN_DOCUMENT,
                Intent.ACTION_GET_CONTENT,Intent.ACTION_PICK,Intent.ACTION_CHOOSER))return null
        intents+=Intent(intent)
        return if(cancel)Instrumentation.ActivityResult(Activity.RESULT_CANCELED,null) else null
    }
    override fun close() {instrumentation.removeMonitor(this)}
}
