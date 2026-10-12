package dev.kyeq.poc.feature.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import dev.kyeq.poc.core.player.*
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicFoldersSheet(state:LibraryState,actionError:String?,onDismiss:()->Unit,onFolderSelected:(String)->Unit,
    onRescan:(String)->Unit,onRemove:(String)->Unit,onSubfolders:(String,Boolean)->Unit) {
    // The manager launches its own fixed tree contract. It cannot receive a file-picker callback.
    val treeContract=remember {ActivityResultContracts.OpenDocumentTree()}
    val treePicker=rememberLauncherForActivityResult(treeContract) {uri ->
        uri?.let {onFolderSelected(it.toString())}
    }
    val locale=LocalConfiguration.current.locales[0]
    val scanDateFormat=remember(locale) {DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT,locale)}
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        modifier=Modifier.testTag("music-folders-sheet")) {
        val colors=MaterialTheme.colorScheme
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp)) {
            Text("Music folders",style=MaterialTheme.typography.headlineSmall)
            Text("Only selected folders and individual imports appear in Library.",
                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
            FilledTonalButton(onClick={treePicker.launch(null)},
                modifier=Modifier.padding(vertical=12.dp).testTag("add-music-folder")) {Text("+ Add folder")}
            (actionError ?: state.error)?.let {Text(it,color=colors.error,style=MaterialTheme.typography.bodySmall)}
            if(state.folders.isEmpty())Text("Tap + Add folder, open a music folder on internal storage or your SD card, then confirm with Android's Use this folder action.",
                style=MaterialTheme.typography.bodyMedium,modifier=Modifier.padding(vertical=20.dp))
            LazyColumn(Modifier.fillMaxWidth().weight(1f,fill=false).heightIn(max=420.dp).testTag("music-folders-list"),
                verticalArrangement=Arrangement.spacedBy(12.dp)) {
                items(state.folders,key={it.folder.id}) {item ->
                    val folder=item.folder
                    Surface(shape=RoundedCornerShape(22.dp),color=colors.surfaceContainerLow,
                        modifier=Modifier.fillMaxWidth().testTag("music-folder:${folder.id}")) {
                        Column(Modifier.padding(16.dp)) {
                            Text(folder.name,style=MaterialTheme.typography.titleMedium)
                            Text(folder.path,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,
                                modifier=Modifier.padding(top=4.dp))
                            val scanLabel=when(item.scanState) {
                                FolderScanState.WAITING->"Rescan needed"
                                FolderScanState.SCANNING->"Scanning…"
                                FolderScanState.READY->"Up to date"
                                FolderScanState.ERROR->"Check folder access"
                            }
                            Text("${item.trackCount} tracks · $scanLabel",style=MaterialTheme.typography.bodySmall,
                                color=colors.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
                            item.lastScanMs?.let {time ->
                                Text("Last scanned: ${scanDateFormat.format(Date(time))}",style=MaterialTheme.typography.bodySmall,
                                    color=colors.onSurfaceVariant,modifier=Modifier.padding(top=4.dp))
                            }
                            if(item.scanState==FolderScanState.SCANNING)LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=8.dp))
                            item.error?.let {Text(it,color=colors.error,style=MaterialTheme.typography.bodySmall,
                                modifier=Modifier.padding(top=8.dp))}
                            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                                Text("Scan subfolders",style=MaterialTheme.typography.bodyMedium,modifier=Modifier.weight(1f))
                                Switch(folder.scanSubfolders,{onSubfolders(folder.id,it)},
                                    modifier=Modifier.testTag("subfolders:${folder.id}"))
                            }
                            Row {
                                TextButton({onRescan(folder.id)},enabled=item.scanState!=FolderScanState.SCANNING) {Text("Rescan")}
                                TextButton({onRemove(folder.id)}) {Text("Remove")}
                            }
                        }
                    }
                }
                item {Spacer(Modifier.height(8.dp))}
            }
            Text("Removing a folder keeps your files and existing queue.",style=MaterialTheme.typography.bodySmall,
                color=colors.onSurfaceVariant,modifier=Modifier.padding(top=12.dp))
            TextButton(onDismiss,modifier=Modifier.fillMaxWidth()) {Text("Done")}
        }
    }
}
