package dev.kyeq.poc.feature.player

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.BuildConfig
import dev.kyeq.poc.core.player.*
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.foundation.FoundationViewModel
import dev.kyeq.poc.feature.home.*

private enum class LibraryDestination { CLOSED, LIBRARY, MUSIC_FOLDERS }

@OptIn(ExperimentalFoundationApi::class,ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(onMediaAccess:()->Unit,onDiagnostics:()->Unit,foundation:FoundationViewModel,
    vm:PlayerViewModel=viewModel()) {
    val player by vm.playback.collectAsStateWithLifecycle()
    val source by vm.source.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    val art by vm.artwork.collectAsStateWithLifecycle()
    val appearance by foundation.appearance.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    var libraryDestination by rememberSaveable { mutableStateOf(LibraryDestination.CLOSED) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val context=LocalContext.current
    // Only individual imports belong to this screen; the folder manager owns its tree launcher.
    val importIndividualAudioFiles=rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) {
        vm.importFiles(it.map { u->u.toString() })
    }
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val lifecycle=LocalLifecycleOwner.current
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver { _,event -> if(event==Lifecycle.Event.ON_RESUME) vm.actions.connect() }
        lifecycle.lifecycle.addObserver(observer)
        onDispose { lifecycle.lifecycle.removeObserver(observer) }
    }
    fun play(songs:List<LocalSong>,index:Int) {
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        vm.actions.play(songs,index); libraryDestination=LibraryDestination.CLOSED
    }
    val modeHeader:@Composable ()->Unit={
        SourceModePicker(source,{ vm.actions.selectSource(it) },{libraryDestination=LibraryDestination.LIBRARY})
    }
    if(source==PlaybackSource.EXTERNAL_SESSION) {
        KyEqHomeScreen(onMediaAccess,onDiagnostics,foundation,sourceHeader=modeHeader)
    } else KyEqTheme(appearance.theme,art) {
        val colors=MaterialTheme.colorScheme
        Column(Modifier.fillMaxSize().background(colors.background).safeDrawingPadding()
            .verticalScroll(rememberScrollState()).testTag("local-player"),horizontalAlignment=Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max=420.dp).fillMaxWidth().padding(horizontal=20.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("kyEQ",fontSize=22.sp,fontWeight=FontWeight.Bold,modifier=Modifier.weight(1f).heightIn(min=48.dp)
                        .wrapContentHeight().combinedClickable(onClick={},onLongClick={if(BuildConfig.DEBUG)onDiagnostics()}))
                    IconButton({settings=true}) { KyIcon(KySymbol.SETTINGS,Modifier.size(23.dp)) }
                }
                modeHeader()
                Spacer(Modifier.height(16.dp))
                NowPlayingArtwork(art)
                Spacer(Modifier.height(24.dp))
                val song=player.current
                Text(song?.displayTitle ?: "Your music, offline",style=MaterialTheme.typography.titleLarge,maxLines=2,overflow=TextOverflow.Ellipsis)
                Text(if(song==null)"Choose an album or a folder to start." else song.artist ?: "Artist unavailable",
                    style=MaterialTheme.typography.bodyLarge,color=colors.onSurfaceVariant,modifier=Modifier.padding(top=4.dp))
                song?.album?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,modifier=Modifier.padding(top=4.dp)) }
                val technical=listOfNotNull(song?.formatLabel,song?.sampleRateHz?.let { "${it/1000.0} kHz" },song?.bitDepth?.let { "$it-bit" })
                Text((listOf("Local player")+technical).joinToString(" · "),style=MaterialTheme.typography.labelMedium,
                    color=colors.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
                PlaybackProgress(HomeTransport(player.canPrevious,player.canPlayPause,player.canNext,player.canSeek,
                    player.positionMs,player.durationMs ?: song?.durationMs),song?.id ?: "empty",vm.actions::seek)
                Spacer(Modifier.height(8.dp))
                TransportControls(HomeTransport(previous=player.canPrevious,playPause=player.canPlayPause,next=player.canNext),player.playing,vm.actions::command)
                Row(Modifier.fillMaxWidth().padding(top=16.dp),horizontalArrangement=Arrangement.SpaceBetween) {
                    TextButton({vm.actions.shuffle(!player.shuffle)},enabled=player.queue.isNotEmpty()) { Text(if(player.shuffle)"Shuffle on" else "Shuffle off") }
                    TextButton({showQueue=true}) { Text("Queue · ${player.queue.size}") }
                    TextButton({vm.actions.repeat(RepeatMode.entries[(player.repeat.ordinal+1)%3])},enabled=player.queue.isNotEmpty()) {
                        Text("Repeat ${player.repeat.name.lowercase()}")
                    }
                }
                if(player.buffering) LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=12.dp))
                (error ?: player.error)?.let { Text(it,style=MaterialTheme.typography.bodySmall,color=colors.error,modifier=Modifier.padding(top=12.dp)) }
                Spacer(Modifier.height(20.dp))
                Surface(shape=RoundedCornerShape(26.dp),color=colors.surface.copy(alpha=.72f)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                        Text("Android output",style=MaterialTheme.typography.titleMedium)
                        Text("Local DSP is bypassed. Bluetooth and USB audio use Android's normal output.",style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
                        TextButton({vm.actions.selectSource(PlaybackSource.EXTERNAL_SESSION)}) { Text("Open System EQ") }
                    }
                }
                TextButton({vm.actions.command("stop")},enabled=player.queue.isNotEmpty(),modifier=Modifier.fillMaxWidth()) {Text("Stop playback")}
                Spacer(Modifier.height(28.dp))
            }
        }
        if(settings) ModalBottomSheet(onDismissRequest={settings=false}) {
            Column(Modifier.fillMaxWidth().padding(20.dp)) {
                Text("Appearance",style=MaterialTheme.typography.headlineSmall)
                ThemePreference.entries.forEach { theme -> TextButton({foundation.setTheme(theme)},modifier=Modifier.fillMaxWidth()) {
                    Text(theme.label+(if(appearance.theme==theme)" ✓" else ""))
                } }
                Text("System EQ settings are available in System EQ mode.",style=MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    // Shared sheets use the same appearance in both sources. No player object reaches Compose.
    KyEqTheme(appearance.theme,if(source==PlaybackSource.INTERNAL_PLAYER)art else null) {
        when(libraryDestination) {
            LibraryDestination.LIBRARY -> LibrarySheet(
                state=library,
                onDismiss={libraryDestination=LibraryDestination.CLOSED},
                onRefresh=vm::scan,
                onMusicFolders={libraryDestination=LibraryDestination.MUSIC_FOLDERS},
                onImport={importIndividualAudioFiles.launch(arrayOf("audio/*"))},
                onPlay=::play,
                onEnqueue=vm.actions::enqueue,
            )
            LibraryDestination.MUSIC_FOLDERS -> MusicFoldersSheet(
                state=library,
                actionError=error,
                onDismiss={libraryDestination=LibraryDestination.LIBRARY},
                onFolderSelected={uri -> vm.dismissError();vm.addFolder(uri)},
                onRescan=vm::rescanFolder,
                onRemove=vm::removeFolder,
                onSubfolders=vm::scanSubfolders,
            )
            LibraryDestination.CLOSED -> Unit
        }
        if(showQueue) QueueSheet(player,{showQueue=false},vm.actions::playQueueIndex,vm.actions::remove)
    }
}

@Composable
fun SourceModePicker(source:PlaybackSource,onSource:(PlaybackSource)->Unit,onLibrary:()->Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
        TextButton({onSource(PlaybackSource.INTERNAL_PLAYER)}) { Text("Player"+(if(source==PlaybackSource.INTERNAL_PLAYER)" ✓" else "")) }
        TextButton({onSource(PlaybackSource.EXTERNAL_SESSION)}) { Text("System EQ"+(if(source==PlaybackSource.EXTERNAL_SESSION)" ✓" else "")) }
        Spacer(Modifier.weight(1f))
        TextButton(onLibrary) { Text("Library") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibrarySheet(state:LibraryState,onDismiss:()->Unit,onRefresh:()->Unit,onMusicFolders:()->Unit,onImport:()->Unit,
    onPlay:(List<LocalSong>,Int)->Unit,onEnqueue:(LocalSong)->Unit) {
    var section by remember { mutableStateOf(LibrarySection.SONGS) }
    var groupId by remember { mutableStateOf<String?>(null) }
    val groups=remember(state.songs,section) { LibraryMapping.groups(state.songs,section) }
    val selected=groups.firstOrNull { it.id==groupId }
    ModalBottomSheet(onDismissRequest=onDismiss,modifier=Modifier.testTag("library-sheet")) {
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
                Text(selected?.label ?: "Library",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.weight(1f))
                TextButton(onRefresh) { Text("Refresh") }
            }
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                LibrarySection.entries.forEach { item -> TextButton({section=item;groupId=null}) {
                    Text(item.name.lowercase().replaceFirstChar(Char::uppercase)+(if(section==item)" ✓" else ""))
                } }
            }
            FilledTonalButton(onClick=onMusicFolders,
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).testTag("manage-music-folders")) {
                Text("Music folders")
            }
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
                TextButton(onClick=onImport,modifier=Modifier.testTag("import-audio-files")) {Text("Import files")}
            }
            if(state.scanning) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.error?.let { Text(it,color=MaterialTheme.colorScheme.error) }
            if(selected!=null) TextButton({groupId=null}) {Text("‹ All ${section.name.lowercase()}")}
            if(state.songs.isEmpty()&&!state.scanning) Text(
                if(state.folders.isEmpty())"Choose your music folders to build your library." else "No supported audio found in the selected folders. Check folder access or rescan.",
                modifier=Modifier.padding(vertical=16.dp))
            val tracks=selected?.songs ?: if(section==LibrarySection.SONGS)state.songs else null
            LazyColumn(Modifier.fillMaxWidth().heightIn(max=420.dp).testTag("library-list")) {
                if(tracks!=null) itemsIndexed(tracks,key={_,s->s.id}) { index,song ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Column(Modifier.weight(1f).clickable {onPlay(tracks,index)}.padding(vertical=14.dp)) {
                            Text(song.displayTitle,maxLines=1,overflow=TextOverflow.Ellipsis)
                            Text(listOfNotNull(song.artist,song.formatLabel).joinToString(" · "),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton({onEnqueue(song)}) {Text("+ Queue")}
                    }
                } else items(groups,key={it.id}) { group ->
                    Column(Modifier.fillMaxWidth().clickable {groupId=group.id}.padding(vertical=14.dp)) {
                        Text(group.label); Text("${group.songs.size} songs",style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                item {Spacer(Modifier.height(24.dp))}
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(player:PlayerSnapshot,onDismiss:()->Unit,onPlay:(Int)->Unit,onRemove:(Int)->Unit) {
    ModalBottomSheet(onDismissRequest=onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal=20.dp)) {
            Text("Queue",style=MaterialTheme.typography.headlineSmall)
            if(player.queue.isEmpty()) Text("Add music from Library.",modifier=Modifier.padding(vertical=24.dp))
            LazyColumn(Modifier.heightIn(max=480.dp)) {
                itemsIndexed(player.queue,key={index,s->"$index:${s.id}"}) { index,song ->
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        Text((if(index==player.index)"• " else "")+song.displayTitle,modifier=Modifier.weight(1f).clickable {onPlay(index)}.padding(vertical=16.dp),maxLines=2)
                        TextButton({onRemove(index)}) {Text("Remove")}
                    }
                }
                item {Spacer(Modifier.height(24.dp))}
            }
            TextButton(onDismiss,modifier=Modifier.fillMaxWidth()) {Text("Done")}
        }
    }
}
