package com.leavesmoke.app.feature.journal

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.domain.JournalTags
import com.leavesmoke.app.domain.SafetyScanner
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes

private data class SafetyPrompt(val level: SafetyScanner.Level, val medical: Boolean)

@Composable
fun JournalEditorScreen(entryId: Long?, cravingId: Long?, slipId: Long?, promptId: String?, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val vm = appViewModel(key = "journal-editor-$entryId-$cravingId-$slipId-$promptId") { c ->
        JournalEditorViewModel(c, entryId, cravingId, slipId, promptId)
    }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }
    var safety by remember { mutableStateOf<SafetyPrompt?>(null) }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.attachPhoto(uri)
    }
    var micDenied by remember { mutableStateOf(false) }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.startRecording() else micDenied = true
    }
    LaunchedEffect(micDenied) {
        if (micDenied) {
            micDenied = false
            val r = snackbar.showSnackbar(
                "To record a voice note, allow microphone access for Leave Smoke.",
                actionLabel = "Settings",
                duration = SnackbarDuration.Long,
            )
            if (r == SnackbarResult.ActionPerformed) openAppSettings(context)
        }
    }

    LaunchedEffect(vm) {
        vm.events.collect { e ->
            when (e) {
                is EditorEvent.Message -> snackbar.showSnackbar(e.text)
                is EditorEvent.Deleted -> onBack()
                is EditorEvent.Saved ->
                    if (e.level == SafetyScanner.Level.NONE && !e.medical) onBack()
                    else safety = SafetyPrompt(e.level, e.medical)
            }
        }
    }

    val requestBack = {
        if (state.dirty) confirmDiscard = true else onBack()
    }
    BackHandler(enabled = state.dirty && safety == null) { confirmDiscard = true }

    fun startRecording() {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            vm.startRecording()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val title = when {
        state.dailyMode -> "Check-in"
        state.isNew -> "New entry"
        else -> "Journal entry"
    }

    AppScaffold(
        title = title,
        onBack = requestBack,
        actions = {
            if (!state.isNew && !state.notFound) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, contentDescription = "Delete entry") }
            }
            TextButton(onClick = vm::save, enabled = !state.loading && !state.saving && !state.notFound) { Text("Save") }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                state.loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                state.notFound -> Column(
                    Modifier.align(Alignment.Center).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("This entry is no longer here.", style = MaterialTheme.typography.titleMedium)
                    Button(onClick = onBack) { Text("Back to journal") }
                }
                else -> EditorContent(
                    state = state,
                    vm = vm,
                    onPickPhoto = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onStartRecording = ::startRecording,
                )
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).imePadding())
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("You have changes that are not saved yet. If you leave now, they will be lost.") },
            confirmButton = {
                TextButton(onClick = { confirmDiscard = false; vm.save() }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") }
                    TextButton(onClick = { confirmDiscard = false; onBack() }) { Text("Discard") }
                }
            },
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this entry?") },
            text = { Text("This removes the entry and any photo or voice note attached to it. It cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = { confirmDelete = false; vm.delete() },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }

    safety?.let { s ->
        SafetyDialog(
            level = s.level,
            medical = s.medical,
            countryCode = state.countryCode,
            onSupport = { safety = null; onBack(); onNavigate(Routes.RESOURCES) },
            onClose = { safety = null; onBack() },
        )
    }
}

private fun openAppSettings(context: android.content.Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun EditorContent(
    state: EditorUiState,
    vm: JournalEditorViewModel,
    onPickPhoto: () -> Unit,
    onStartRecording: () -> Unit,
) {
    val form = state.form
    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        state.prompt?.let { PromptHeader(it) }

        state.linkLabel?.let { label ->
            AssistChip(
                onClick = {},
                label = { Text(label) },
                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
            )
        }

        state.createdAt?.let {
            Text(
                "Written ${formatEntryDate(it)}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (state.dailyMode) {
            MoodSelector(form.mood, vm::setMood, "How are you feeling tonight?")
            CravingSelector(form.cravingLevel, vm::setCraving)
            TextSection(form.text, vm::setText, optional = true)
        } else {
            TextSection(form.text, vm::setText, optional = false)
            MoodSelector(form.mood, vm::setMood, "Mood")
            CravingSelector(form.cravingLevel, vm::setCraving)
        }

        TagSection(form.tags, vm::toggleTag)

        PhotoSection(form.photoUri, state.photoBusy, onPickPhoto, vm::removePhoto)

        VoiceSection(
            hasVoice = form.voiceUri != null,
            recording = state.recording,
            recordingMs = state.recordingMs,
            playing = state.playing,
            durationMs = state.voiceDurationMs,
            onRecord = onStartRecording,
            onStop = vm::stopRecording,
            onPlay = vm::togglePlayback,
            onDelete = vm::deleteVoice,
        )

        Button(
            onClick = vm::save,
            enabled = !state.saving,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.dailyMode) "Save check-in" else "Save entry") }

        Text(
            "Your journal is encrypted and stays on this phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
}

@Composable
private fun PromptHeader(prompt: JournalPrompt) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(prompt.title, style = MaterialTheme.typography.titleSmall)
            }
            Text(prompt.text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MoodSelector(mood: Int?, onSelect: (Int) -> Unit, label: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel(label)
        Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (1..5).forEach { m ->
                val selected = mood == m
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) moodColor(m.toDouble()).copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceVariant,
                    border = if (selected) BorderStroke(2.dp, moodColor(m.toDouble())) else null,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { onSelect(m) })
                        .semantics { contentDescription = "Mood: ${Moods.label(m)}" },
                ) {
                    Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(Moods.emoji(m), style = MaterialTheme.typography.headlineSmall)
                        Text(
                            Moods.label(m),
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CravingSelector(level: Int?, onSelect: (Int?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Cravings today")
        Text(
            "0 means none, 5 means very strong. Tap again to clear.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (0..5).forEach { n ->
                FilterChip(
                    selected = level == n,
                    onClick = { onSelect(if (level == n) null else n) },
                    label = { Text(n.toString()) },
                    modifier = Modifier.semantics { contentDescription = "Craving level $n of 5" },
                )
            }
        }
    }
}

@Composable
private fun TextSection(text: String, onChange: (String) -> Unit, optional: Boolean) {
    OutlinedTextField(
        value = text,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
        label = { Text(if (optional) "Anything you want to add? (optional)" else "What is on your mind?") },
        placeholder = { Text("Write freely. Nobody else will read this.") },
        minLines = 6,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagSection(tags: List<String>, onToggle: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Tags")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            JournalTags.all.forEach { tag ->
                FilterChip(
                    selected = tag in tags,
                    onClick = { onToggle(tag) },
                    label = { Text(JournalExportFormat.tagLabel(tag)) },
                )
            }
        }
    }
}

@Composable
private fun PhotoSection(photoUri: String?, busy: Boolean, onPick: () -> Unit, onRemove: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Photo")
        when {
            busy -> CircularProgressIndicator(Modifier.size(32.dp))
            photoUri != null -> {
                val bmp by rememberPhoto(photoUri, 1280)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 360.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    val b = bmp
                    if (b != null) {
                        Image(b, contentDescription = "Attached photo", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth())
                    } else {
                        CircularProgressIndicator(Modifier.size(32.dp))
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPick) { Text("Replace") }
                    TextButton(onClick = onRemove) {
                        Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Remove photo")
                    }
                }
            }
            else -> OutlinedButton(onClick = onPick) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Add a photo")
            }
        }
    }
}

@Composable
private fun VoiceSection(
    hasVoice: Boolean,
    recording: Boolean,
    recordingMs: Long,
    playing: Boolean,
    durationMs: Long,
    onRecord: () -> Unit,
    onStop: () -> Unit,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Voice note")
        when {
            recording -> Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Mic, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                Spacer(Modifier.width(8.dp))
                Text("Recording ${JournalMedia.formatClock(recordingMs)}", modifier = Modifier.weight(1f))
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Stop")
                }
            }
            hasVoice -> Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = onPlay) {
                    if (playing) Icon(Icons.Filled.Stop, contentDescription = "Stop playback")
                    else Icon(Icons.Filled.PlayArrow, contentDescription = "Play voice note")
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (durationMs > 0) "Voice note · ${JournalMedia.formatClock(durationMs)}" else "Voice note",
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete voice note") }
            }
            else -> OutlinedButton(onClick = onRecord) {
                Icon(Icons.Filled.Mic, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Record a voice note")
            }
        }
    }
}
