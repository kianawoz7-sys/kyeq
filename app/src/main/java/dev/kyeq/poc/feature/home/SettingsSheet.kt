package dev.kyeq.poc.feature.home

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import dev.kyeq.poc.BuildConfig
import dev.kyeq.poc.core.model.*
import dev.kyeq.poc.feature.appearance.ThemePreference

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(state:FoundationState,theme:ThemePreference,onTheme:(ThemePreference)->Unit,onDismiss:()->Unit,actions:HomeActions,onMediaAccess:()->Unit) {
    val colors=MaterialTheme.colorScheme
    val p=state.toHomePresentation()
    ModalBottomSheet(onDismissRequest=onDismiss,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        shape=RoundedCornerShape(topStart=30.dp,topEnd=30.dp),containerColor=colors.surface,tonalElevation=0.dp) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal=24.dp).padding(bottom=28.dp),
            verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                Text("Settings",style=MaterialTheme.typography.headlineMedium,modifier=Modifier.weight(1f))
                TextButton(onDismiss){Text("Done")}
            }
            SettingsLabel("APPEARANCE")
            ThemePreference.entries.forEach { preference ->
                ChoiceRow(preference.label,"",theme==preference){onTheme(preference)}
            }
            HorizontalDivider(color=colors.outlineVariant)
            SettingsLabel("AUDIO ENGINE")
            ChoiceRow("Automatic","Ten bands when available, with device EQ as fallback.",
                state.settings.backendPreference==BackendPreference.PREFER_DYNAMICS,
                state.stored.loaded){actions.onBackend(BackendPreference.PREFER_DYNAMICS)}
            ChoiceRow("Compatibility","Use this device's equalizer. Band count varies; automatic headroom is unavailable.",
                state.settings.backendPreference==BackendPreference.NATIVE_COMPATIBILITY,
                state.stored.loaded){actions.onBackend(BackendPreference.NATIVE_COMPATIBILITY)}
            HorizontalDivider(color=colors.outlineVariant)
            SettingsLabel("CONNECTION")
            Text(if(state.audio.running)p.statusTitle else "kyEQ is stopped",style=MaterialTheme.typography.bodyLarge)
            p.connectedOutputLabel?.let {
                Text(it,style=MaterialTheme.typography.bodyMedium)
                Text("Connected devices are shown here. Select your listening output in Android or your music app.",
                    style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            }
            TextButton(onMediaAccess,modifier=Modifier.heightIn(min=48.dp)) {
                Text(if(state.audio.mediaAccess)"Manage media access" else "Enable media access")
            }
            OutlinedButton(if(state.audio.running)actions.onStop else actions.onStart,
                modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(16.dp)) {
                Text(if(state.audio.running)"Stop kyEQ" else "Start kyEQ")
            }
            HorizontalDivider(color=colors.outlineVariant)
            SettingsLabel("ABOUT kyEQ")
            Text("Made for your music.",style=MaterialTheme.typography.titleMedium)
            Text("An offline equalizer for Spotify and YouTube Music. Internal, Bluetooth and USB audio have been tested on the reference device; support varies by phone.",
                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            Text("Apple Music and TIDAL are not yet tested. UAPP's private audio path is unsupported.",
                style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
            Text(BuildConfig.VERSION_NAME,style=MaterialTheme.typography.labelSmall,color=colors.onSurfaceVariant)
        }
    }
}
@Composable
private fun SettingsLabel(label:String) {
    Text(label,style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant,modifier=Modifier.padding(top=8.dp))
}
@Composable
private fun ChoiceRow(title:String,description:String,selected:Boolean,enabled:Boolean=true,onClick:()->Unit) {
    val colors=MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).selectable(selected,enabled=enabled,role=Role.RadioButton,onClick=onClick)
        .padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Text(title,style=MaterialTheme.typography.bodyLarge)
            if(description.isNotBlank())Text(description,style=MaterialTheme.typography.bodySmall,color=colors.onSurfaceVariant)
        }
        if(selected)KyIcon(KySymbol.CHECK,Modifier.size(20.dp),colors.primary) else Spacer(Modifier.size(20.dp))
    }
}

