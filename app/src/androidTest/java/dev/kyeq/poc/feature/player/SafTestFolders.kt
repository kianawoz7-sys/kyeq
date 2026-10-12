package dev.kyeq.poc.feature.player

import android.content.Intent
import android.os.SystemClock
import android.provider.DocumentsContract
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import androidx.test.platform.app.InstrumentationRegistry
import dev.kyeq.poc.MainActivity
import dev.kyeq.poc.KyEqGraph
import dev.kyeq.poc.core.player.*
import kotlinx.coroutines.runBlocking

/** Real system-picker grants on a dedicated emulator, not mocked URI permissions. */
object SafTestFolders {
    private const val authority="com.android.externalstorage.documents"
    fun uri(path:String)=DocumentsContract.buildTreeDocumentUri(authority,"primary:$path")
    @Suppress("DEPRECATION")
    fun selectFile(compose:AndroidComposeTestRule<ActivityScenarioRule<MainActivity>,MainActivity>,path:String):String {
        val parent=DocumentsContract.buildDocumentUri(authority,"primary:${path.substringBeforeLast('/')}")
        compose.runOnIdle {compose.activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("audio/*")
            .addCategory(Intent.CATEGORY_OPENABLE).putExtra(DocumentsContract.EXTRA_INITIAL_URI,parent),943)}
        clickText(path.substringAfterLast('/'))
        waitFor(10000) {InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.packageName=="dev.kyeq.poc"}
        return DocumentsContract.buildDocumentUri(authority,"primary:$path").toString()
    }
    @Suppress("DEPRECATION") // Fixture launcher only; production uses OpenDocumentTree's Activity Result API.
    fun select(compose:AndroidComposeTestRule<ActivityScenarioRule<MainActivity>,MainActivity>,path:String):MusicFolder {
        val tree=uri(path)
        val resolver=compose.activity.contentResolver
        if(resolver.persistedUriPermissions.none {it.uri==tree&&it.isReadPermission}) {
            val initial=DocumentsContract.buildDocumentUri(authority,"primary:$path")
            compose.runOnIdle {compose.activity.startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                .putExtra(DocumentsContract.EXTRA_INITIAL_URI,initial)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION),942)}
            clickText("Use this folder")
            clickText("Allow")
            waitFor(10000) {InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow?.packageName=="dev.kyeq.poc"}
        }
        runBlocking {KyEqGraph.library.addFolder(tree.toString())}
        compose.waitUntil(30000) {KyEqGraph.library.state.value.let {s -> !s.scanning&&s.folders.any {it.folder.treeUri==tree.toString()}}}
        return KyEqGraph.library.state.value.folders.first {it.folder.treeUri==tree.toString()}.folder
    }
    fun clickText(label:String) {
        var node:AccessibilityNodeInfo?=null
        waitFor(10000) {
            val root=InstrumentationRegistry.getInstrumentation().uiAutomation.rootInActiveWindow
            node=root?.findAccessibilityNodeInfosByText(label)?.firstOrNull {it.text?.toString()?.equals(label,true)==true&&it.isEnabled}
            node!=null
        }
        var clickable=node
        while(clickable!=null&&!clickable.isClickable)clickable=clickable.parent
        check(clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK)==true) {"Couldn't click $label"}
    }
    private fun waitFor(timeout:Long,condition:()->Boolean) {
        val deadline=SystemClock.elapsedRealtime()+timeout
        while(!condition()) {check(SystemClock.elapsedRealtime()<deadline) {"System folder picker timed out"};SystemClock.sleep(100)}
    }
}
