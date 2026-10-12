package dev.kyeq.poc.feature.home

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.kyeq.poc.BuildConfig
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.feature.appearance.ThemePreference
import dev.kyeq.poc.feature.foundation.FoundationViewModel

data class HomeActions(
    val onEnabled:(Boolean)->Unit={},
    val onGraphicGain:(Int,Float)->Unit={_,_->},
    val onNativeGain:(Int,Float)->Unit={_,_->},
    val onGraphicGainPreview:((Int,Float)->Unit)?=null,
    val onNativeGainPreview:((Int,Float)->Unit)?=null,
    val onGainFinished:(()->Unit)?=null,
    val onPresetLoad:(String)->Unit={},
    val onPresetSave:(String)->Unit={},
    val onPresetRename:(String,String)->Unit={_,_->},
    val onPresetDelete:(String)->Unit={},
    val onBackend:(BackendPreference)->Unit={},
    val onStart:()->Unit={},
    val onStop:()->Unit={},
    val onTransport:(String)->Unit={},
    val onSeek:(Long)->Unit={},
)

@Composable
fun KyEqHomeScreen(onMediaAccess:()->Unit,onDiagnostics:()->Unit,vm:FoundationViewModel=viewModel(),
    sourceHeader:(@Composable ()->Unit)?=null) {
    val state by vm.state.collectAsStateWithLifecycle()
    val appearance by vm.appearance.collectAsStateWithLifecycle()
    val commandError by vm.commandError.collectAsStateWithLifecycle()
    val context=LocalContext.current
    val notifications=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){vm.start()}
    val start:()->Unit={
        if(Build.VERSION.SDK_INT>=33&&context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else vm.start()
    }
    val actions=HomeActions(
        onEnabled=vm::enabled,onGraphicGain=vm::graphicGain,onNativeGain=vm::nativeGain,
        onGraphicGainPreview=vm::graphicGainPreview,onNativeGainPreview=vm::nativeGainPreview,onGainFinished=vm::gainEditFinished,
        onPresetLoad=vm::loadPreset,onPresetSave=vm::savePreset,onPresetRename=vm::renamePreset,onPresetDelete=vm::deletePreset,
        onBackend=vm::backend,onStart=start,onStop={vm.stop()},onTransport={vm.transport(it)},onSeek={vm.transport("seek",it)},
    )
    KyEqHomeContent(state,appearance.theme,actions,vm::setTheme,onMediaAccess,onDiagnostics,
        notice=commandError?:appearance.error,onNoticeDismiss=vm::dismissCommandError,sourceHeader=sourceHeader)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun KyEqHomeContent(
    state:FoundationState,theme:ThemePreference,actions:HomeActions=HomeActions(),
    onTheme:(ThemePreference)->Unit={},onMediaAccess:()->Unit={},onDiagnostics:()->Unit={},
    notice:String?=null,onNoticeDismiss:()->Unit={},
    sourceHeader:(@Composable ()->Unit)?=null,
) {
    var presets by rememberSaveable{mutableStateOf(false)}
    var settings by rememberSaveable{mutableStateOf(false)}
    val p=state.toHomePresentation()
    val artwork=rememberStableArtwork(state.audio.player.artwork)
    val snackbar=remember{SnackbarHostState()}
    LaunchedEffect(notice){if(notice!=null){snackbar.showSnackbar(notice,actionLabel="Dismiss");onNoticeDismiss()}}
    LaunchedEffect(state.stored.error){if(state.stored.error!=null)snackbar.showSnackbar("Your last change wasn't saved. Please try again.")}
    LaunchedEffect(state.audio.transportError){if(state.audio.transportError!=null)snackbar.showSnackbar("That control isn't available from your music app.")}
    KyEqTheme(theme,artwork) {
        val colors=MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(colors.background)) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(Brush.radialGradient(listOf(colors.primary.copy(alpha=.07f),Color.Transparent),
                    center=Offset(size.width*.6f,size.height*.23f),radius=size.width*1.05f))
            }
            Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).testTag("home-scroll"),
                horizontalAlignment=Alignment.CenterHorizontally) {
                Column(Modifier.widthIn(max=420.dp).fillMaxWidth().padding(horizontal=20.dp)) {
                    Row(Modifier.fillMaxWidth().heightIn(min=56.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text("kyEQ",fontSize=22.sp,fontWeight=FontWeight.Bold,
                            modifier=Modifier.weight(1f).heightIn(min=48.dp).wrapContentHeight().testTag("wordmark")
                                .combinedClickable(onClick={},onLongClick={if(BuildConfig.DEBUG)onDiagnostics()}))
                        IconButton({settings=true},modifier=Modifier.size(48.dp).semantics{contentDescription="Settings"}) {
                            KyIcon(KySymbol.SETTINGS,Modifier.size(23.dp))
                        }
                    }
                    sourceHeader?.invoke()
                    Spacer(Modifier.height(12.dp))
                    NowPlayingArtwork(artwork)
                    Spacer(Modifier.height(24.dp))
                    TrackInfo(p,state.audio.player.playing)
                    PlaybackProgress(p.transport,state.audio.player.packageName+":"+state.audio.player.title,actions.onSeek)
                    Spacer(Modifier.height(8.dp))
                    TransportControls(p.transport,state.audio.player.playing,actions.onTransport)
                    Spacer(Modifier.height(20.dp))
                    if(p.status !in listOf(HomeStatus.READY,HomeStatus.BYPASSED)) {
                        ConnectionNote(p,state.audio.running,state.audio.mediaAccess,actions.onStart,onMediaAccess){settings=true}
                        Spacer(Modifier.height(16.dp))
                    } else if(!state.audio.mediaAccess) {
                        TextButton(onMediaAccess,modifier=Modifier.fillMaxWidth()){Text("Connect track information")}
                    }
                    state.stored.warning?.let {
                        Text("Some saved settings couldn't be restored. Flat is ready to use.",color=colors.onSurfaceVariant,
                            style=MaterialTheme.typography.bodySmall,modifier=Modifier.padding(bottom=12.dp))
                    }
                    GraphicEqPanel(p,state.currentPreset?.name?:"Custom",state.stored.loaded,actions.onEnabled,
                        if(p.eqMode==HomeEqMode.COMPATIBILITY)actions.onNativeGain else actions.onGraphicGain,{presets=true},
                        onGainPreview=if(p.eqMode==HomeEqMode.COMPATIBILITY)
                            actions.onNativeGainPreview?:actions.onNativeGain else actions.onGraphicGainPreview?:actions.onGraphicGain,
                        onGainFinished={index,gain->
                            actions.onGainFinished?.invoke() ?: run {
                                if(p.eqMode==HomeEqMode.COMPATIBILITY)actions.onNativeGain(index,gain) else actions.onGraphicGain(index,gain)
                            }
                        })
                    if(!p.isProcessing&&p.bands.isNotEmpty()) Text(
                        if(!p.eqEnabled)"Bypassed. Your settings are kept." else if(state.stored.gainsPendingPersistence)
                            "Adjusting settings. Waiting for music to connect." else "Settings saved. Waiting for music to connect.",
                        style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant,
                        modifier=Modifier.padding(top=12.dp,start=4.dp,bottom=4.dp))
                    Spacer(Modifier.height(28.dp))
                }
            }
            SnackbarHost(snackbar,Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp))
        }
        if(presets)PresetSheet(state,p.canUseGraphicPresets,{presets=false},actions.onPresetLoad,actions.onPresetSave,actions.onPresetRename,actions.onPresetDelete)
        if(settings)SettingsSheet(state,theme,onTheme,{settings=false},actions,onMediaAccess)
    }
}

@Composable
private fun ConnectionNote(p:HomePresentation,running:Boolean,mediaAccess:Boolean,onStart:()->Unit,onMediaAccess:()->Unit,onSettings:()->Unit) {
    val colors=MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Text(p.statusTitle,style=MaterialTheme.typography.labelLarge)
        Text(p.statusMessage,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        when {
            p.status==HomeStatus.LOADING -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(top=8.dp))
            !running -> Button(onStart,shape=RoundedCornerShape(16.dp),modifier=Modifier.fillMaxWidth().heightIn(min=48.dp).padding(top=4.dp)) {Text("Start kyEQ")}
            !mediaAccess -> TextButton(onMediaAccess){Text("Enable media access")}
            p.status==HomeStatus.ERROR -> TextButton(onSettings){Text("Audio settings")}
        }
    }
}
