package com.leavesmoke.app.feature.nrt

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MedicalInformation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.NrtDose
import com.leavesmoke.app.feature.insights.BarChart
import com.leavesmoke.app.feature.insights.EdgeLabels
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class NrtViewModel(private val c: AppContainer) : ViewModel() {
    val doses: StateFlow<List<NrtDose>?> = c.db.nrtDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun log(type: NrtType, strengthMg: Float, note: String) {
        viewModelScope.launch {
            c.db.nrtDao().insert(
                NrtDose(timestamp = System.currentTimeMillis(), type = type.name, strengthMg = strengthMg, note = note.trim().ifBlank { null }),
            )
        }
    }

    fun delete(d: NrtDose) {
        viewModelScope.launch { c.db.nrtDao().delete(d) }
    }
}

private val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val shortDate = DateTimeFormatter.ofPattern("d MMM")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NrtScreen(onBack: () -> Unit) {
    val vm = appViewModel { c -> NrtViewModel(c) }
    val dosesOrNull by vm.doses.collectAsStateWithLifecycle()
    val doses = dosesOrNull.orEmpty()
    var typeName by rememberSaveable { mutableStateOf(NrtType.PATCH.name) }
    val type = NrtType.from(typeName)
    val loaded = dosesOrNull != null
    // Default the picker to the product and strength the user logged most recently.
    var defaulted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(loaded) {
        if (loaded && !defaulted) {
            defaulted = true
            doses.firstOrNull()?.let { typeName = NrtType.from(it.type).name }
        }
    }
    val lastForType = doses.firstOrNull { it.type == typeName }?.strengthMg?.takeIf { it in type.strengthsMg }
    var strength by rememberSaveable(typeName, loaded) { mutableStateOf(lastForType ?: type.strengthsMg.first()) }
    var note by rememberSaveable { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<NrtDose?>(null) }

    val zone = ZoneId.systemDefault()
    val now = System.currentTimeMillis()
    val today = NrtStats.today(doses, now, zone)
    val daily = NrtStats.dailyCounts(doses, 14, now, zone)

    AppScaffold(title = "NRT tracker", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.MedicalInformation, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Follow your own plan", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        Text(NrtStats.CAUTION, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
                    }
                }
            }

            Text("Log a dose", style = MaterialTheme.typography.titleLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NrtType.entries.forEach { t ->
                    FilterChip(selected = t == type, onClick = { typeName = t.name }, label = { Text(t.label) })
                }
            }
            Text("Strength", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                type.strengthsMg.forEach { mg ->
                    FilterChip(selected = mg == strength, onClick = { strength = mg }, label = { Text(NrtStats.formatMg(mg)) })
                }
            }
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(200) },
                label = { Text("Note (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { vm.log(type, strength, note); note = "" },
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Log ${type.unit} (${NrtStats.formatMg(strength)})")
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Today", style = MaterialTheme.typography.titleMedium)
                    if (today.isEmpty()) {
                        Text(
                            "No doses logged today.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            "${today.size} ${if (today.size == 1) "dose" else "doses"}, ${NrtStats.formatMg(NrtStats.totalMg(today))} in total",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(4.dp))
                        today.forEach { d -> DoseRow(d, zone) { toDelete = d } }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Last 14 days", style = MaterialTheme.typography.titleMedium)
                    Text("Doses logged per day", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(12.dp))
                    BarChart(
                        values = daily.map { it.count.toFloat() },
                        color = MaterialTheme.colorScheme.secondary,
                        highlightIndex = daily.lastIndex,
                        highlightColor = MaterialTheme.colorScheme.primary,
                        description = "Bar chart of NRT doses per day for the last 14 days. ${daily.sumOf { it.count }} doses in total, ${daily.last().count} today.",
                    )
                    EdgeLabels(listOf(daily.first().date.format(shortDate), daily[daily.size / 2].date.format(shortDate), "Today"))
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("About stepping down: ${type.label.lowercase()}", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(type.guidance, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "This is general information. Your pharmacist, doctor and the product label are the right guide for your dose and timing. " +
                            "Combining two products (for example a patch with gum) is common, but only as advised by a professional.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val older = doses.filter { it !in today }.take(20)
            if (older.isNotEmpty()) {
                Text("Earlier doses", style = MaterialTheme.typography.titleMedium)
                Column { older.forEach { d -> DoseRow(d, zone, showDate = true) { toDelete = d } } }
            }
        }
    }

    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this dose?") },
            text = { Text("It will be removed from your log.") },
            confirmButton = { TextButton(onClick = { vm.delete(d); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

private val dateTimeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

@Composable
private fun DoseRow(d: NrtDose, zone: ZoneId, showDate: Boolean = false, onDelete: () -> Unit) {
    val t = NrtType.from(d.type)
    val time = Instant.ofEpochMilli(d.timestamp).atZone(zone)
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${t.label} · ${NrtStats.formatMg(d.strengthMg)}", style = MaterialTheme.typography.bodyLarge)
                Text(
                    (if (showDate) time.format(dateTimeFormat) else time.format(timeFormat)) + (d.note?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, contentDescription = "Delete dose") }
        }
        HorizontalDivider()
    }
}
