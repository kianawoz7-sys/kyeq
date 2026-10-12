package dev.kyeq.poc.feature.player

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*

/** Run prepare, host force-stop, then restore in separate instrumentation processes. */
class FolderRestartTest {
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    private val path="Music/kyEQ-FolderProof"
    @Test fun prepareFolderOptions() {
        check(android.os.Build.MODEL.contains("sdk"))
        compose.waitUntil(30000) {KyEqGraph.library.state.value.loaded&&!KyEqGraph.library.state.value.scanning}
        KyEqGraph.library.state.value.folders.forEach {runBlocking {KyEqGraph.library.removeFolder(it.folder.id)}}
        val folder=SafTestFolders.select(compose,path)
        runBlocking {KyEqGraph.library.scanSubfolders(folder.id,false)}
        compose.waitUntil(30000) {!KyEqGraph.library.state.value.scanning}
        assertEquals(2,KyEqGraph.library.state.value.songs.size)
    }
    @Test fun restoreFolderOptionsAndPermissionsAfterProcessDeath() {
        check(android.os.Build.MODEL.contains("sdk"))
        compose.waitUntil(30000) {KyEqGraph.library.state.value.loaded&&!KyEqGraph.library.state.value.scanning}
        val state=KyEqGraph.library.state.value
        assertEquals(1,state.folders.size);assertFalse(state.folders.single().folder.scanSubfolders)
        assertEquals("Internal storage / $path",state.folders.single().folder.path)
        assertEquals(FolderScanState.READY,state.folders.single().scanState)
        assertEquals(2,state.songs.size)
        assertTrue(compose.activity.contentResolver.persistedUriPermissions.any {it.uri==SafTestFolders.uri(path)&&it.isReadPermission})
    }
}
