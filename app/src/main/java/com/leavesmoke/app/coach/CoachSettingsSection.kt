package com.leavesmoke.app.coach

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.coach.engine.EnginePreference
import com.leavesmoke.app.coach.model.DownloadState
import com.leavesmoke.app.coach.model.ModelDownloader
import com.leavesmoke.app.coach.model.ModelPresets
import com.leavesmoke.app.coach.ui.CoachSettingsViewModel
import com.leavesmoke.app.coach.ui.NanoDownloadUi
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.theme.Leaf

/**
 * AI coach settings (enable/disable, engine choice, model download/import). Embedded in the
 * Settings screen inside a Column. Implemented by the coach feature.
 */
@Composable
fun CoachSettingsSection() {
    val vm = appViewModel { c -> CoachSettingsViewModel(c) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val statuses by vm.statuses.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose { }
    }
    val p = prefs ?: return

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text("AI coach", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        SwitchRow(
            title = "Coach enabled",
            subtitle = "Chat with a supportive coach about cravings, slips and progress. Everything stays on this phone.",
            checked = p.aiCoachEnabled,
            onChange = vm::setEnabled,
        )
        if (!p.aiCoachEnabled) return@Column

        Spacer(Modifier.height(12.dp))
        Text("Coach engine", style = MaterialTheme.typography.titleSmall)
        Text(
            "All options run on your phone. Nothing you write is sent anywhere.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val selected = EnginePreference.from(p.aiEnginePreference)
        EnginePreference.entries.forEach { pref ->
            val detail = when (pref) {
                EnginePreference.AUTO -> statuses.autoKind?.let { "Picks the best option on this phone. Right now: ${it.label}." }
                    ?: "Picks the best option on this phone."
                EnginePreference.GEMINI_NANO -> statuses.nano?.detail ?: "Checking…"
                EnginePreference.LOCAL_MODEL -> statuses.local?.detail ?: "Checking…"
                EnginePreference.RULES -> "Always available. Fast, private and needs no download."
            }
            val available = when (pref) {
                EnginePreference.GEMINI_NANO -> statuses.nano?.available
                EnginePreference.LOCAL_MODEL -> statuses.local?.available
                else -> true
            }
            EngineRow(pref.label, detail, available, selected == pref) { vm.setPreference(pref) }
            if (pref == EnginePreference.GEMINI_NANO) NanoDownloadRow(vm, statuses.nano?.downloadable == true)
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider()
        Spacer(Modifier.height(12.dp))
        LocalModelSection(vm)
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun EngineRow(title: String, detail: String, available: Boolean?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (available != null) {
                    Icon(
                        if (available) Icons.Filled.CheckCircle else Icons.Filled.Info,
                        contentDescription = if (available) "Available" else "Not available",
                        tint = if (available) Leaf else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                }
                Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun NanoDownloadRow(vm: CoachSettingsViewModel, downloadable: Boolean) {
    val state by vm.nanoDownload.collectAsStateWithLifecycle()
    Column(Modifier.padding(start = 52.dp)) {
        when (val s = state) {
            is NanoDownloadUi.Running -> {
                Text("Android is downloading Gemini Nano…", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(4.dp))
                if (s.total > 0) LinearProgressIndicator(progress = { (s.downloaded.toFloat() / s.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            NanoDownloadUi.Done -> Text("Gemini Nano download finished.", style = MaterialTheme.typography.bodySmall, color = Leaf)
            is NanoDownloadUi.Failed -> Text(s.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            null -> Unit
        }
        if (downloadable && state !is NanoDownloadUi.Running) {
            TextButton(onClick = vm::downloadNano) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Download Gemini Nano")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalModelSection(vm: CoachSettingsViewModel) {
    val models by vm.models.collectAsStateWithLifecycle()
    val active by vm.activeModelPath.collectAsStateWithLifecycle()
    val download by vm.download.collectAsStateWithLifecycle()
    val importing by vm.importing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()

    var url by rememberSaveable { mutableStateOf(ModelPresets.DEFAULT.url) }
    var wifiOnly by rememberSaveable { mutableStateOf(true) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmDownload by rememberSaveable { mutableStateOf(false) }
    var confirmDelete by rememberSaveable { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }

    LaunchedEffect(download) {
        if (download is DownloadState.Done) vm.refresh()
    }

    Text("Local model", style = MaterialTheme.typography.titleSmall)
    Text(
        "Download a small AI model once and the coach can write its own replies, fully offline.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (vm.ram.ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (vm.ram.ok) Leaf else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(18.dp).padding(top = 2.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(vm.ram.message, style = MaterialTheme.typography.bodySmall)
    }

    Spacer(Modifier.height(8.dp))
    if (models.isEmpty()) {
        Text("No model on this phone yet.", style = MaterialTheme.typography.bodyMedium)
    } else {
        Text("Models on this phone", style = MaterialTheme.typography.labelLarge)
        models.forEach { m ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = m.path == active, role = Role.RadioButton, onClick = { vm.useModel(m.path) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = m.path == active, onClick = null)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.name, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                    Text(ModelDownloader.formatBytes(m.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { confirmDelete = m.path }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete ${m.name}")
                }
            }
        }
    }

    Spacer(Modifier.height(12.dp))
    Text("Download a model", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ModelPresets.all.forEach { preset ->
            FilterChip(
                selected = url == preset.url,
                onClick = { url = preset.url; error = null },
                label = { Text(preset.title) },
            )
        }
    }
    val preset = ModelPresets.all.firstOrNull { it.url == url }
    Text(
        preset?.note ?: "Custom link. Use a MediaPipe .task model file.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    OutlinedTextField(
        value = url,
        onValueChange = { url = it; error = null },
        label = { Text("Model link") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
        enabled = download !is DownloadState.Running,
    )
    SwitchRow(
        title = "Wi-Fi only",
        subtitle = "Avoid using mobile data for the large download.",
        checked = wifiOnly,
        onChange = { wifiOnly = it; error = null },
    )
    Row(verticalAlignment = Alignment.Top) {
        Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        Text(
            "Models are large, about 0.5 to 1.5 GB. They download once and stay in this app's private storage. " +
                "Only the model file is downloaded; nothing about you is sent.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(8.dp))

    when (val d = download) {
        is DownloadState.Running -> {
            val fraction = d.fraction
            if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            Spacer(Modifier.height(4.dp))
            Text(
                if (d.total > 0) "Downloading ${d.fileName}: ${ModelDownloader.formatBytes(d.downloaded)} of ${ModelDownloader.formatBytes(d.total)}"
                else "Downloading ${d.fileName}: ${ModelDownloader.formatBytes(d.downloaded)}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "You can leave this screen. Keep the app open until it finishes.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedButton(onClick = vm::cancelDownload) { Text("Cancel download") }
        }
        else -> {
            when (d) {
                is DownloadState.Done -> StatusLine("Model downloaded and ready to use.", Leaf, onClose = vm::acknowledgeDownload)
                is DownloadState.Failed -> StatusLine(d.message, MaterialTheme.colorScheme.error, onClose = vm::acknowledgeDownload)
                DownloadState.Cancelled -> StatusLine("Download cancelled.", MaterialTheme.colorScheme.onSurfaceVariant, onClose = vm::acknowledgeDownload)
                else -> Unit
            }
            Button(
                onClick = { error = null; confirmDownload = true },
                enabled = vm.ram.ok && importing == null && url.isNotBlank(),
            ) {
                Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Download model")
            }
        }
    }
    error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }

    Spacer(Modifier.height(12.dp))
    Text("Already have a model file?", style = MaterialTheme.typography.labelLarge)
    val imp = importing
    if (imp != null) {
        if (imp.total > 0) LinearProgressIndicator(progress = { (imp.copied.toFloat() / imp.total).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth())
        else LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Copying ${ModelDownloader.formatBytes(imp.copied)}…", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = vm::cancelImport) { Text("Cancel import") }
    } else {
        OutlinedButton(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = vm.ram.ok && download !is DownloadState.Running,
        ) {
            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Import model file")
        }
    }
    message?.let { StatusLine(it, MaterialTheme.colorScheme.onSurface, onClose = vm::clearMessage) }

    if (confirmDownload) {
        val size = preset?.let { "about ${ModelDownloader.formatBytes(it.approxBytes)}" } ?: "usually 0.5 to 1.5 GB"
        val onWifi = vm.isOnWifi()
        AlertDialog(
            onDismissRequest = { confirmDownload = false },
            title = { Text("Download this model?") },
            text = {
                Text(
                    "The file is $size. Make sure you have enough free space." +
                        if (!onWifi && !wifiOnly) " You're not on Wi-Fi, so this will use mobile data." else ""
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDownload = false
                    error = vm.startDownload(url, wifiOnly)
                }) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { confirmDownload = false }) { Text("Cancel") } },
        )
    }
    confirmDelete?.let { path ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this model?") },
            text = { Text("This frees up storage. You can download or import it again later.") },
            confirmButton = { TextButton(onClick = { confirmDelete = null; vm.deleteModel(path) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StatusLine(text: String, color: Color, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = color, modifier = Modifier.weight(1f))
        TextButton(onClick = onClose) { Text("OK") }
    }
}
