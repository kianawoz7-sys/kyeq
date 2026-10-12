package dev.kyeq.poc.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.kyeq.poc.core.model.EqPreset
import dev.kyeq.poc.core.model.FoundationState
import dev.kyeq.poc.core.model.PresetCatalog
import kotlinx.coroutines.delay
import java.util.Locale

private data class PresetNameRequest(val id: String? = null, val originalName: String = "")
private sealed interface PresetWrite {
    data class Save(val name: String, val existingIds: Set<String>) : PresetWrite
    data class Rename(val id: String, val name: String) : PresetWrite
    data class Delete(val id: String) : PresetWrite
    data class Load(val id: String) : PresetWrite
}

/** Preset previews show the stored gain values, never an acoustic response curve. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetSheet(
    state: FoundationState,
    canApply: Boolean,
    onDismiss: () -> Unit,
    onLoad: (String) -> Unit,
    onSave: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val settings = state.settings
    var nameRequest by remember { mutableStateOf<PresetNameRequest?>(null) }
    var deleteRequest by remember { mutableStateOf<EqPreset?>(null) }
    var pending by remember { mutableStateOf<PresetWrite?>(null) }
    var operationError by remember { mutableStateOf<String?>(null) }
    var errorBeforeWrite by remember { mutableStateOf<String?>(null) }
    val busy = pending != null
    val writable = state.stored.loaded && !busy
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun begin(write: PresetWrite, action: () -> Unit) {
        operationError = null
        errorBeforeWrite = state.stored.error
        pending = write
        runCatching(action).onFailure {
            operationError = it.message ?: "Couldn't finish this change. Please try again."
            pending = null
        }
    }

    // Repository state is published after disk commit. Never show a saved result optimistically.
    LaunchedEffect(pending, settings, state.stored.error) {
        val write = pending ?: return@LaunchedEffect
        val committed = when (write) {
            is PresetWrite.Save -> settings.customPresets.any { it.name == write.name && it.id !in write.existingIds }
            is PresetWrite.Rename -> settings.customPresets.any { it.id == write.id && it.name == write.name }
            is PresetWrite.Delete -> settings.customPresets.none { it.id == write.id }
            is PresetWrite.Load -> settings.currentPresetId == write.id
        }
        if (committed) {
            pending = null
            operationError = null
            nameRequest = null
            deleteRequest = null
            if (write is PresetWrite.Load) onDismiss()
        } else if (state.stored.error != null && state.stored.error != errorBeforeWrite) {
            operationError = state.stored.error
            pending = null
        } else {
            delay(8_000)
            operationError = state.stored.error
                ?: "This is taking longer than expected. Check your presets before trying again."
            pending = null
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        dragHandle = {
            Box(Modifier.padding(top = 12.dp, bottom = 8.dp).size(36.dp, 4.dp)
                .clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.outlineVariant))
        },
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().imePadding().testTag("preset-list"),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Presets", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                        Text("Find your balance", style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Done") }
                }
                Spacer(Modifier.height(20.dp))
            }
            if (!canApply) item {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(16.dp)) {
                    Text("These presets use ten bands. Switch to Automatic EQ to apply or save one. Your saved presets stay here.",
                        Modifier.padding(16.dp), style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(12.dp))
            }
            item {
                FilledTonalButton(
                    onClick = { operationError = null; nameRequest = PresetNameRequest() },
                    enabled = canApply && writable && settings.customPresets.size < 100,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(10.dp))
                    Text("Save current", style = MaterialTheme.typography.labelLarge)
                }
                if (settings.customPresets.size >= 100) Text("You have 100 saved presets. Remove one to make room.",
                    Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(20.dp))
                PresetSectionLabel("BUILT IN")
            }
            items(PresetCatalog.builtIns, key = { it.id }) { preset ->
                PresetRow(
                    preset = preset,
                    selected = canApply && settings.currentPresetId == preset.id,
                    enabled = canApply && writable,
                    subtitle = builtInDescription(preset.id),
                    onClick = { begin(PresetWrite.Load(preset.id)) { onLoad(preset.id) } },
                )
            }
            item {
                Spacer(Modifier.height(20.dp))
                PresetSectionLabel("MY PRESETS")
            }
            if (settings.customPresets.isEmpty()) item {
                Text("A sound of your own. Adjust the EQ, then save it here.",
                    Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(settings.customPresets, key = { it.id }) { preset ->
                PresetRow(
                    preset = preset,
                    selected = canApply && settings.currentPresetId == preset.id,
                    enabled = canApply && writable,
                    subtitle = "Custom",
                    onClick = { begin(PresetWrite.Load(preset.id)) { onLoad(preset.id) } },
                    managementEnabled = writable,
                    onRename = { operationError = null; nameRequest = PresetNameRequest(preset.id, preset.name) },
                    onDelete = { operationError = null; deleteRequest = preset },
                )
            }
            if (busy) item {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text(if (pending is PresetWrite.Load) "Applying\u2026" else "Saving\u2026",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val message = operationError ?: state.stored.error
            if (message != null) item {
                Text(message, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error)
            }
        }
    }

    nameRequest?.let { request ->
        PresetNameDialog(
            request = request,
            allPresets = PresetCatalog.builtIns + settings.customPresets,
            busy = busy,
            canSave = request.id != null || canApply,
            error = operationError,
            onDismiss = { if (!busy) { nameRequest = null; operationError = null } },
            onSubmit = { name ->
                if (request.id == null) {
                    begin(PresetWrite.Save(name, settings.customPresets.map { it.id }.toSet())) { onSave(name) }
                } else {
                    begin(PresetWrite.Rename(request.id, name)) { onRename(request.id, name) }
                }
            },
        )
    }
    deleteRequest?.let { preset ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleteRequest = null },
            shape = RoundedCornerShape(24.dp),
            title = { Text("Delete preset?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("\u201c${preset.name}\u201d will be removed from your saved presets. Your current EQ settings will stay.")
                    operationError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { begin(PresetWrite.Delete(preset.id)) { onDelete(preset.id) } },
                    enabled = !busy,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) { Text(if (busy) "Deleting\u2026" else "Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteRequest = null }, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text("Keep")
                }
            },
        )
    }
}

@Composable
private fun PresetSectionLabel(text: String) {
    Text(text, Modifier.padding(start = 4.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PresetRow(
    preset: EqPreset,
    selected: Boolean,
    enabled: Boolean,
    subtitle: String,
    onClick: () -> Unit,
    managementEnabled: Boolean = false,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
) {
    var menuOpen by remember(preset.id) { mutableStateOf(false) }
    val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.075f) else MaterialTheme.colorScheme.surface)
            .heightIn(min = 76.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).clickable(enabled = enabled, onClick = onClick)
                .semantics { contentDescription = "${preset.name}, ${if (selected) "selected preset" else subtitle}" }
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GainPreview(preset.graphic.gainsDb, Modifier.size(44.dp), color)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(preset.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Text("\u2713", style = MaterialTheme.typography.titleMedium, color = color,
                modifier = Modifier.padding(start = 4.dp))
        }
        if (onRename != null && onDelete != null) {
            Box {
                IconButton(onClick = { menuOpen = true }, enabled = managementEnabled,
                    modifier = Modifier.size(48.dp).semantics { contentDescription = "Manage ${preset.name}" }) {
                    Text("\u22ef", style = MaterialTheme.typography.titleLarge)
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(text = { Text("Rename") }, onClick = { menuOpen = false; onRename() })
                    DropdownMenuItem(text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                        onClick = { menuOpen = false; onDelete() })
                }
            }
        }
    }
}

@Composable
private fun GainPreview(gains: List<Float>, modifier: Modifier, color: androidx.compose.ui.graphics.Color) {
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.065f)).padding(8.dp)) {
        val step = size.width / gains.size
        gains.forEachIndexed { index, gain ->
            val x = step * (index + 0.5f)
            val height = size.height * (0.2f + (gain + 12f) / 24f * 0.7f)
            drawLine(color.copy(alpha = 0.65f), Offset(x, (size.height + height) / 2f),
                Offset(x, (size.height - height) / 2f), strokeWidth = step * 0.48f, cap = StrokeCap.Round)
        }
    }
}

@Composable
private fun PresetNameDialog(
    request: PresetNameRequest,
    allPresets: List<EqPreset>,
    busy: Boolean,
    canSave: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    var name by remember(request) { mutableStateOf(request.originalName) }
    val trimmed = name.trim()
    val validation = when {
        trimmed.isEmpty() -> "Enter a name."
        trimmed.length > 64 || trimmed.any { it.isISOControl() } -> "Use 1\u201364 visible characters."
        allPresets.any { it.id != request.id && it.name.lowercase(Locale.ROOT) == trimmed.lowercase(Locale.ROOT) } ->
            "A preset with this name already exists."
        else -> null
    }
    val unchanged = request.id != null && trimmed == request.originalName
    val canSubmit = validation == null && !unchanged && !busy && canSave
    val focusRequester = remember { FocusRequester() }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(24.dp),
        title = { Text(if (request.id == null) "Save preset" else "Rename preset") },
        text = {
            LaunchedEffect(request) {
                withFrameNanos { }
                focusRequester.requestFocus()
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
                    singleLine = true,
                    enabled = !busy,
                    label = { Text("Name") },
                    shape = RoundedCornerShape(14.dp),
                    isError = name.isNotEmpty() && validation != null,
                    supportingText = {
                        Text(if (name.isNotEmpty() && validation != null) validation else "${trimmed.length} / 64")
                    },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (canSubmit) onSubmit(trimmed) }),
                )
                error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
                if (!canSave) Text("Switch to Automatic EQ before saving a ten-band preset.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(trimmed) }, enabled = canSubmit, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(if (busy) "Saving\u2026" else "Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
        },
    )
}

private fun builtInDescription(id: String): String = when (id) {
    "builtin:flat" -> "An even starting point"
    "builtin:vocal" -> "A little more presence"
    "builtin:bass" -> "Fuller low notes"
    "builtin:warm" -> "Soft and rounded"
    "builtin:bright" -> "A lighter top end"
    "builtin:vshape" -> "Lifted lows and highs"
    else -> "Built in"
}
