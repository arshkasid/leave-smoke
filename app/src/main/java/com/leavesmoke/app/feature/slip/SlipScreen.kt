package com.leavesmoke.app.feature.slip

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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.domain.formatDuration
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

data class SlipForm(
    val count: Int = 1,
    /** null = now, otherwise a time earlier today. */
    val earlierTime: LocalTime? = null,
    val trigger: String? = null,
    val reflection: String = "",
    val saving: Boolean = false,
    val savedSlip: Slip? = null,
)

class SlipViewModel(private val c: AppContainer, private val cravingId: Long?) : ViewModel() {
    private val _form = MutableStateFlow(SlipForm())
    val form: StateFlow<SlipForm> = _form.asStateFlow()

    val slips: StateFlow<List<Slip>> = c.db.slipDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        if (cravingId != null) {
            viewModelScope.launch {
                val craving = c.db.cravingDao().byId(cravingId)
                if (craving != null && _form.value.trigger == null) {
                    _form.update { it.copy(trigger = craving.trigger) }
                }
            }
        }
    }

    fun setCount(n: Int) = _form.update { it.copy(count = n.coerceIn(SlipTips.MIN_COUNT, SlipTips.MAX_COUNT)) }
    fun setEarlier(t: LocalTime?) = _form.update { it.copy(earlierTime = t) }
    fun setTrigger(id: String) = _form.update { it.copy(trigger = if (it.trigger == id) null else id) }
    fun setReflection(s: String) = _form.update { it.copy(reflection = s.take(500)) }
    fun addSuggestion(s: String) = _form.update { it.copy(reflection = SlipTips.appendSuggestion(it.reflection, s).take(500)) }

    fun save() {
        val f = _form.value
        if (f.saving || f.savedSlip != null) return
        _form.update { it.copy(saving = true) }
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val ts = f.earlierTime?.let { SlipTips.earlierTodayMillis(it, now, ZoneId.systemDefault()) } ?: now
            val slip = Slip(
                timestamp = ts,
                count = f.count,
                trigger = f.trigger ?: "other",
                reflection = f.reflection.trim().ifBlank { null },
            )
            val id = c.db.slipDao().insert(slip)
            _form.update { it.copy(saving = false, savedSlip = slip.copy(id = id)) }
        }
    }

    fun delete(slip: Slip) {
        viewModelScope.launch {
            c.db.slipDao().delete(slip)
            if (_form.value.savedSlip?.id == slip.id) _form.value = SlipForm()
        }
    }
}

@Composable
fun SlipScreen(cravingId: Long?, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    val vm = appViewModel(key = "slip-${cravingId ?: -1}") { c -> SlipViewModel(c, cravingId) }
    val form by vm.form.collectAsStateWithLifecycle()
    val slips by vm.slips.collectAsStateWithLifecycle()
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<Slip?>(null) }

    AppScaffold(title = if (form.savedSlip == null) "Log a slip" else "Slip logged", onBack = onBack) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val saved = form.savedSlip
            if (saved == null) {
                SlipFormContent(form, vm)
            } else {
                SlipResult(saved, slips, prefs, onNavigate)
            }
            PastSlips(slips, onDelete = { toDelete = it })
        }
    }

    toDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this slip?") },
            text = { Text("It will be removed from your history and your stats will be recalculated.") },
            confirmButton = { TextButton(onClick = { vm.delete(s); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SlipFormContent(form: SlipForm, vm: SlipViewModel) {
    var showTimePicker by remember { mutableStateOf(false) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Spa, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    "A slip is not a relapse",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    "Most people who quit for good have slipped along the way. Your progress isn't erased, and being honest here helps you spot what to plan for next time.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }

    Text("How many cigarettes?", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { vm.setCount(form.count - 1) }, enabled = form.count > SlipTips.MIN_COUNT) {
            Icon(Icons.Filled.Remove, contentDescription = "One fewer")
        }
        Text(
            "${form.count}",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 24.dp).semantics { contentDescription = "${form.count} cigarettes" },
        )
        FilledTonalIconButton(onClick = { vm.setCount(form.count + 1) }, enabled = form.count < SlipTips.MAX_COUNT) {
            Icon(Icons.Filled.Add, contentDescription = "One more")
        }
    }

    Text("When?", style = MaterialTheme.typography.titleMedium)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        SegmentedButton(
            selected = form.earlierTime == null,
            onClick = { vm.setEarlier(null) },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
        ) { Text("Just now") }
        SegmentedButton(
            selected = form.earlierTime != null,
            onClick = { showTimePicker = true },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
        ) {
            Text(form.earlierTime?.let { "Today ${it.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))}" } ?: "Earlier today", maxLines = 1)
        }
    }

    Text("What was going on?", style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Triggers.all.forEach { t ->
            FilterChip(selected = form.trigger == t.id, onClick = { vm.setTrigger(t.id) }, label = { Text("${t.emoji} ${t.label}") })
        }
    }

    Text("What would you do differently next time?", style = MaterialTheme.typography.titleMedium)
    OutlinedTextField(
        value = form.reflection,
        onValueChange = vm::setReflection,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text("Optional, a sentence is plenty") },
        minLines = 2,
        maxLines = 5,
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SlipTips.reflectionSuggestions.forEach { s ->
            AssistChip(onClick = { vm.addSuggestion(s) }, label = { Text(s) })
        }
    }

    Button(onClick = vm::save, enabled = !form.saving, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Text("Save and move forward")
    }

    if (showTimePicker) {
        val now = LocalTime.now()
        val initial = form.earlierTime ?: now.minusHours(1).let { if (it.isAfter(now)) LocalTime.MIDNIGHT else it }
        val tp = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute)
        var error by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("When did it happen?") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    TimePicker(state = tp)
                    if (error) {
                        Text("Pick a time earlier today.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val t = LocalTime.of(tp.hour, tp.minute)
                    if (t.isAfter(LocalTime.now())) {
                        error = true
                    } else {
                        vm.setEarlier(t)
                        showTimePicker = false
                    }
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun SlipResult(saved: Slip, slips: List<Slip>, prefs: UserPrefs?, onNavigate: (String) -> Unit) {
    val now = System.currentTimeMillis()
    val stats = prefs?.let { QuitStats.compute(it, slips, now) }
    val trig = Triggers.byId(saved.trigger)

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Thank you for being honest", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                "One slip doesn't undo the work you've put in. What matters most is what you do next.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }

    if (stats != null && prefs.quitDateMillis in 1..now) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Where you stand", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Your current streak starts again from this slip (${formatDuration(stats.currentStreakMillis)} so far). " +
                        "Your longest streak of ${formatDuration(stats.longestStreakMillis)} still stands.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "Your quit journey keeps counting: ${stats.days} ${if (stats.days == 1L) "day" else "days"} since your quit date, " +
                        "${stats.cigarettesAvoided} cigarettes avoided and ${stats.formatMoney()} saved.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.Top) {
            Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("For next time: ${trig.label.lowercase()}", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                Text(SlipTips.tipFor(saved.trigger), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
        }
    }

    Button(onClick = { onNavigate(Routes.journalEdit(slipId = saved.id, prompt = "slip")) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Icon(Icons.Filled.Edit, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Write about it")
    }
    OutlinedButton(onClick = { onNavigate(Routes.HOME) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Icon(Icons.Filled.Home, contentDescription = null)
        Spacer(Modifier.width(8.dp))
        Text("Back to home")
    }
}

private val slipTimeFormat = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

@Composable
private fun PastSlips(slips: List<Slip>, onDelete: (Slip) -> Unit) {
    if (slips.isEmpty()) return
    Spacer(Modifier.height(8.dp))
    Text("Past slips", style = MaterialTheme.typography.titleMedium)
    Text(
        "Looking back at these can show patterns. They're part of your story, not the end of it.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column {
        slips.take(30).forEach { s ->
            val trig = Triggers.byId(s.trigger)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(trig.emoji, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "${s.count} ${if (s.count == 1) "cigarette" else "cigarettes"} · ${trig.label}",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        Instant.ofEpochMilli(s.timestamp).atZone(ZoneId.systemDefault()).format(slipTimeFormat),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    s.reflection?.let {
                        Text("Next time: $it", style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = { onDelete(s) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete slip") }
            }
            HorizontalDivider()
        }
    }
}
