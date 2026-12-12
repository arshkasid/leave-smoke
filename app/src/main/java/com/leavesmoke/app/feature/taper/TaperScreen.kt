package com.leavesmoke.app.feature.taper

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.theme.Ember
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class TaperViewModel(private val c: AppContainer) : ViewModel() {
    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val slips: StateFlow<List<Slip>> = c.db.slipDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val logTrigger = MutableStateFlow("other")

    private val zone: ZoneId get() = ZoneId.systemDefault()

    /** Saved start date, or today when the user hasn't set one yet. */
    fun startDate(p: UserPrefs): LocalDate =
        if (p.taperStartMillis > 0) Instant.ofEpochMilli(p.taperStartMillis).atZone(zone).toLocalDate() else LocalDate.now(zone)

    fun setStartPerDay(n: Int) = update { it.copy(taperStartPerDay = n.coerceIn(TaperPlan.MIN_PER_DAY, TaperPlan.MAX_PER_DAY)) }
    fun setWeeks(n: Int) = update { it.copy(taperWeeks = n.coerceIn(TaperPlan.MIN_WEEKS, TaperPlan.MAX_WEEKS)) }
    fun setStartDate(d: LocalDate) = update { it.copy(taperStartMillis = d.atStartOfDay(zone).toInstant().toEpochMilli()) }

    /** Makes sure the plan has a fixed start date once the user interacts with it. */
    private fun update(f: (UserPrefs) -> UserPrefs) {
        viewModelScope.launch {
            c.prefsStore.update { p ->
                val withStart = if (p.taperStartMillis > 0) p else p.copy(taperStartMillis = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli())
                f(withStart)
            }
        }
    }

    fun setQuitDateToPlanEnd() {
        viewModelScope.launch {
            c.prefsStore.update { p ->
                val start = if (p.taperStartMillis > 0) p.taperStartMillis else LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
                val startDate = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
                val quit = TaperPlan.quitDate(startDate, p.taperWeeks)
                p.copy(taperStartMillis = start, quitDateMillis = quit.atStartOfDay(zone).toInstant().toEpochMilli())
            }
        }
    }

    fun logCigarette() {
        viewModelScope.launch {
            c.db.slipDao().insert(Slip(timestamp = System.currentTimeMillis(), count = 1, trigger = logTrigger.value))
        }
    }

    fun delete(slip: Slip) {
        viewModelScope.launch { c.db.slipDao().delete(slip) }
    }

    fun todaySlips(all: List<Slip>): List<Slip> {
        val today = LocalDate.now(zone)
        return all.filter { Instant.ofEpochMilli(it.timestamp).atZone(zone).toLocalDate() == today }
    }
}

private val dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
private val shortDate = DateTimeFormatter.ofPattern("d MMM")
private val timeFormat = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TaperScreen(onBack: () -> Unit) {
    val vm = appViewModel { c -> TaperViewModel(c) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val slips by vm.slips.collectAsStateWithLifecycle()
    val logTrigger by vm.logTrigger.collectAsStateWithLifecycle()
    var showDatePicker by remember { mutableStateOf(false) }
    var confirmQuitDate by remember { mutableStateOf(false) }

    val p = prefs
    AppScaffold(
        title = "Taper plan",
        onBack = onBack,
        floatingActionButton = {
            LargeFloatingActionButton(onClick = vm::logCigarette) {
                Icon(Icons.Filled.Add, contentDescription = "Log one cigarette")
            }
        },
    ) { padding ->
        if (p == null) return@AppScaffold
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val start = vm.startDate(p)
        val weeks = p.taperWeeks.coerceIn(TaperPlan.MIN_WEEKS, TaperPlan.MAX_WEEKS)
        val perDay = p.taperStartPerDay.coerceIn(TaperPlan.MIN_PER_DAY, TaperPlan.MAX_PER_DAY)
        val schedule = TaperPlan.schedule(perDay, weeks, start)
        val quitDate = TaperPlan.quitDate(start, weeks)
        val status = TaperPlan.status(today, perDay, weeks, start)
        val todays = vm.todaySlips(slips)
        val smokedToday = todays.sumOf { it.count }
        val currentQuit = p.quitDateMillis.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "Cutting down step by step lets your body and habits adjust. Each week your daily allowance drops a little, " +
                    "until you reach zero on your quit date. Log each cigarette with the + button so you can see how today is going.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            TodayCard(status, smokedToday, quitDate)

            if (todays.isNotEmpty()) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("Logged today", style = MaterialTheme.typography.titleSmall)
                        todays.forEach { s ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${Instant.ofEpochMilli(s.timestamp).atZone(zone).format(timeFormat)} · ${s.count} · ${Triggers.byId(s.trigger).label}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { vm.delete(s) }) { Icon(Icons.Filled.Close, contentDescription = "Remove this entry") }
                            }
                        }
                    }
                }
            }

            Text("What prompted it? (used for the + button)", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Triggers.all.forEach { t ->
                    FilterChip(selected = logTrigger == t.id, onClick = { vm.logTrigger.value = t.id }, label = { Text("${t.emoji} ${t.label}") })
                }
            }

            HorizontalDivider()
            Text("Your plan", style = MaterialTheme.typography.titleLarge)

            Text("Starting cigarettes per day", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { vm.setStartPerDay(perDay - 1) }, enabled = perDay > TaperPlan.MIN_PER_DAY) {
                    Icon(Icons.Filled.Remove, contentDescription = "Fewer per day")
                }
                Text(
                    "$perDay",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 24.dp).semantics { contentDescription = "$perDay cigarettes per day to start" },
                )
                FilledTonalIconButton(onClick = { vm.setStartPerDay(perDay + 1) }, enabled = perDay < TaperPlan.MAX_PER_DAY) {
                    Icon(Icons.Filled.Add, contentDescription = "More per day")
                }
            }

            var sliderWeeks by remember(weeks) { mutableFloatStateOf(weeks.toFloat()) }
            Text("Length: ${sliderWeeks.toInt()} ${if (sliderWeeks.toInt() == 1) "week" else "weeks"}", style = MaterialTheme.typography.titleSmall)
            Slider(
                value = sliderWeeks,
                onValueChange = { sliderWeeks = it },
                onValueChangeFinished = { vm.setWeeks(sliderWeeks.toInt()) },
                valueRange = TaperPlan.MIN_WEEKS.toFloat()..TaperPlan.MAX_WEEKS.toFloat(),
                steps = TaperPlan.MAX_WEEKS - TaperPlan.MIN_WEEKS - 1,
            )

            Text("Start date", style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = { showDatePicker = true }) {
                Icon(Icons.Filled.CalendarMonth, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(start.format(dateFormat))
            }

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Target quit date: ${quitDate.format(dateFormat)}",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                    Text(
                        if (currentQuit == quitDate) "Your quit date already matches the end of this plan."
                        else "Your current quit date is ${currentQuit?.format(dateFormat) ?: "not set"}. You can line it up with the end of this plan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    if (currentQuit != quitDate) {
                        Button(onClick = { confirmQuitDate = true }) { Text("Set my quit date to the end of the plan") }
                    }
                }
            }

            Text("Week by week", style = MaterialTheme.typography.titleLarge)
            schedule.forEach { w -> WeekRow(w, isCurrent = !today.isBefore(w.startDate) && !today.isAfter(w.endDate), maxPerDay = perDay) }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Flag, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text("From ${quitDate.format(shortDate)}: smoke-free", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
            Text(
                "If a week feels too hard, it's fine to repeat it by moving the start date. Steady progress beats perfect progress. " +
                    "A pharmacist or quitline can also help you combine cutting down with nicotine replacement.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(80.dp))
        }

        if (showDatePicker) {
            val initialUtc = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val dp = rememberDatePickerState(initialSelectedDateMillis = initialUtc)
            DatePickerDialog(
                onDismissRequest = { showDatePicker = false },
                confirmButton = {
                    TextButton(onClick = {
                        dp.selectedDateMillis?.let { vm.setStartDate(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
                        showDatePicker = false
                    }) { Text("OK") }
                },
                dismissButton = { TextButton(onClick = { showDatePicker = false }) { Text("Cancel") } },
            ) { DatePicker(state = dp) }
        }

        if (confirmQuitDate) {
            AlertDialog(
                onDismissRequest = { confirmQuitDate = false },
                title = { Text("Set quit date?") },
                text = { Text("Your quit date will become ${quitDate.format(dateFormat)}. Your progress stats will count from that day.") },
                confirmButton = { TextButton(onClick = { vm.setQuitDateToPlanEnd(); confirmQuitDate = false }) { Text("Set date") } },
                dismissButton = { TextButton(onClick = { confirmQuitDate = false }) { Text("Cancel") } },
            )
        }
    }
}

@Composable
private fun TodayCard(status: TaperStatus, smokedToday: Int, quitDate: LocalDate) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val on = MaterialTheme.colorScheme.onPrimaryContainer
            when (status) {
                is TaperStatus.NotStarted -> {
                    Text("Your plan starts in ${status.daysUntilStart} ${if (status.daysUntilStart == 1L) "day" else "days"}", style = MaterialTheme.typography.titleLarge, color = on)
                    Text("Until then, try noticing when you smoke. Logging cigarettes now helps you see your starting point.", style = MaterialTheme.typography.bodyMedium, color = on)
                    Text("Logged today: $smokedToday", style = MaterialTheme.typography.titleMedium, color = on)
                }
                is TaperStatus.Active -> {
                    val allowance = status.week.allowancePerDay
                    val remaining = TaperPlan.remaining(allowance, smokedToday)
                    Text("Week ${status.week.number} · day ${status.dayOfPlan} of ${status.totalDays}", style = MaterialTheme.typography.labelLarge, color = on)
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("$smokedToday", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = if (smokedToday > allowance) Ember else on)
                        Text(" of $allowance today", style = MaterialTheme.typography.titleLarge, color = on, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    LinearProgressIndicator(
                        progress = { if (allowance == 0) 1f else (smokedToday.toFloat() / allowance).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = if (smokedToday > allowance) Ember else MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        when {
                            smokedToday > allowance -> "You're over today's allowance. That's okay, tomorrow is a fresh start. Notice what made today harder."
                            remaining == 0 -> "You've reached today's allowance. Try riding out the next urge with the SOS tools."
                            else -> "$remaining left for today. Try to space them out and delay each one a little."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = on,
                    )
                }
                is TaperStatus.Finished -> {
                    Text("Your plan reached zero on ${quitDate.format(dateFormat)}", style = MaterialTheme.typography.titleLarge, color = on)
                    Text(
                        if (smokedToday == 0) "Today's allowance is zero, and you're on track. Well done."
                        else "Today's allowance is zero and you've logged $smokedToday. A slip is a chance to learn, not a reason to stop. You can also restart the plan with a new start date.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = on,
                    )
                }
            }
        }
    }
}

@Composable
private fun WeekRow(w: TaperWeek, isCurrent: Boolean, maxPerDay: Int) {
    val highlight = if (isCurrent) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.surfaceVariant
    Card(colors = CardDefaults.cardColors(containerColor = highlight), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Week ${w.number}${if (isCurrent) " (this week)" else ""}", style = MaterialTheme.typography.titleSmall)
                Text("${w.startDate.format(shortDate)} to ${w.endDate.format(shortDate)}", style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { if (maxPerDay == 0) 0f else w.allowancePerDay.toFloat() / maxPerDay },
                    modifier = Modifier.fillMaxWidth(0.8f),
                )
            }
            Text("${w.allowancePerDay}/day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}
