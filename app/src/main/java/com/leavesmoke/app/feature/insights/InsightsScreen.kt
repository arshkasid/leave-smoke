package com.leavesmoke.app.feature.insights

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import com.leavesmoke.app.ui.theme.Ember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

class InsightsViewModel(private val c: AppContainer) : ViewModel() {
    val range = MutableStateFlow(InsightRange.WEEK)

    /** Null while loading. */
    val summary: StateFlow<InsightsSummary?> = combine(
        c.db.cravingDao().observeAll(),
        c.db.journalDao().observeAll(),
        range,
    ) { cravings, journal, r ->
        InsightsCalculator.summarize(cravings, journal, r, System.currentTimeMillis(), ZoneId.systemDefault())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val hasAnyCravings: StateFlow<Boolean?> = c.db.cravingDao().observeAll().map { it.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setRange(r: InsightRange) { range.value = r }

    fun delete(craving: Craving) {
        viewModelScope.launch { c.db.cravingDao().delete(craving) }
    }
}

@Composable
fun InsightsScreen(onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> InsightsViewModel(c) }
    val summary by vm.summary.collectAsStateWithLifecycle()
    val range by vm.range.collectAsStateWithLifecycle()
    val hasAny by vm.hasAnyCravings.collectAsStateWithLifecycle()
    var toDelete by remember { mutableStateOf<Craving?>(null) }

    AppScaffold(title = "Insights") { padding ->
        val s = summary
        if (s == null || hasAny == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@AppScaffold
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    InsightRange.entries.forEachIndexed { i, r ->
                        SegmentedButton(
                            selected = r == range,
                            onClick = { vm.setRange(r) },
                            shape = SegmentedButtonDefaults.itemShape(i, InsightRange.entries.size),
                        ) { Text(r.label, maxLines = 1) }
                    }
                }
            }
            if (s.isEmpty) {
                item { EmptyInsights(hasAny == true, onSos = { onNavigate(Routes.SOS) }) }
            } else {
                item { HeadlineCard(s) }
                if (s.insights.isNotEmpty()) item { InsightSentencesCard(s.insights) }
                item { PerDayCard(s) }
                if (s.intensityByDay.isNotEmpty()) item { IntensityCard(s) }
                item { HourCard(s) }
                if (s.topTriggers.isNotEmpty()) item { TriggersCard(s) }
            }
            if (s.moodByDay.isNotEmpty()) item { MoodCard(s) }
            item { MoreToolsRow(onNavigate) }
            if (!s.isEmpty) {
                item {
                    Text(
                        "Craving log",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(s.cravings.take(50), key = { it.id }) { c -> CravingRow(c, onDelete = { toDelete = c }) }
                if (s.cravings.size > 50) {
                    item {
                        Text(
                            "Showing your 50 most recent cravings in this range.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    toDelete?.let { c ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this craving?") },
            text = { Text("It will be removed from your log and charts. This cannot be undone.") },
            confirmButton = { TextButton(onClick = { vm.delete(c); toDelete = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun ChartCard(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun EmptyInsights(hasAnyAtAll: Boolean, onSos: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Outlined.Insights, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(
                if (hasAnyAtAll) "No cravings in this period" else "Your patterns will show up here",
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (hasAnyAtAll) "Nothing logged in this range. Try a longer range, or keep going: quiet weeks are good news."
                else "Next time an urge hits, tap the SOS button. Each craving you log helps you see when and why they happen, and how they fade over time.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onSos) {
                Icon(Icons.Filled.Bolt, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Open SOS")
            }
        }
    }
}

@Composable
private fun HeadlineCard(s: InsightsSummary) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Stat("${s.total}", "cravings")
            Stat("${s.resisted}", "beaten")
            Stat(s.resistRate?.let { "${(it * 100).roundToInt()}%" } ?: "-", "resist rate")
        }
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun InsightSentencesCard(lines: List<String>) {
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("What we noticed", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            lines.forEach {
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp).padding(top = 2.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Spacer(Modifier.width(8.dp))
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
    }
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM")

@Composable
private fun PerDayCard(s: InsightsSummary) {
    val resistedColor = MaterialTheme.colorScheme.primary
    val slippedColor = Ember
    ChartCard("Cravings per day") {
        StackedBarChart(
            bottom = s.perDay.map { it.resisted },
            top = s.perDay.map { it.slipped },
            bottomColor = resistedColor,
            topColor = slippedColor,
            description = "Bar chart of cravings per day. ${s.resisted} beaten and ${s.slipped} slips in this range.",
        )
        if (s.perDay.size <= 7) {
            AxisLabels(s.perDay.map { it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()) })
        } else if (s.perDay.isNotEmpty()) {
            val first = s.perDay.first().date
            val last = s.perDay.last().date
            val mid = s.perDay[s.perDay.size / 2].date
            EdgeLabels(listOf(first.format(shortDate), mid.format(shortDate), last.format(shortDate)))
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            LegendDot(resistedColor, "Beaten")
            LegendDot(slippedColor, "Slipped")
        }
    }
}

@Composable
private fun IntensityCard(s: InsightsSummary) {
    val pts = s.intensityByDay
    val subtitle = if (pts.size >= 2) {
        val a = pts.first().value
        val b = pts.last().value
        when {
            b < a - 0.2f -> "Average strength per day, 1 (mild) to 5 (intense). Trending weaker."
            b > a + 0.2f -> "Average strength per day, 1 (mild) to 5 (intense). A bit stronger lately, that's okay."
            else -> "Average strength per day, 1 (mild) to 5 (intense)."
        }
    } else "Average strength per day, 1 (mild) to 5 (intense)."
    ChartCard("Craving strength", subtitle) {
        LineChart(
            values = pts.map { it.value },
            minY = 1f,
            maxY = 5f,
            color = MaterialTheme.colorScheme.secondary,
            description = "Line chart of average craving strength. Latest day average ${"%.1f".format(pts.last().value)} out of 5.",
        )
        EdgeLabels(
            if (pts.size == 1) listOf(pts.first().date.format(shortDate))
            else listOf(pts.first().date.format(shortDate), pts.last().date.format(shortDate)),
        )
    }
}

@Composable
private fun HourCard(s: InsightsSummary) {
    val risk = s.riskiestHour
    ChartCard(
        "Time of day",
        risk?.let { "Riskiest hour: ${InsightsCalculator.formatHour(it)}" },
    ) {
        BarChart(
            values = s.byHour.map { it.toFloat() },
            color = MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f),
            highlightIndex = risk,
            highlightColor = Ember,
            description = "Bar chart of cravings by hour of day." + (risk?.let { " Most cravings around ${InsightsCalculator.formatHour(it)}." } ?: ""),
        )
        EdgeLabels(listOf("00:00", "06:00", "12:00", "18:00", "23:00"))
    }
}

@Composable
private fun TriggersCard(s: InsightsSummary) {
    val max = s.topTriggers.maxOf { it.count }.toFloat()
    ChartCard("Top triggers") {
        s.topTriggers.take(6).forEachIndexed { i, t ->
            val trig = Triggers.byId(t.triggerId)
            HorizontalBarRow(
                label = "${trig.emoji} ${trig.label}",
                valueText = "${t.count}",
                fraction = t.count / max,
                color = if (i == 0) Ember else MaterialTheme.colorScheme.secondary,
            )
        }
    }
}

@Composable
private fun MoodCard(s: InsightsSummary) {
    val pts = s.moodByDay
    ChartCard("Mood from your journal", "Average mood per day, 1 (very low) to 5 (great).") {
        LineChart(
            values = pts.map { it.value },
            minY = 1f,
            maxY = 5f,
            color = MaterialTheme.colorScheme.primary,
            description = "Line chart of journal mood. Latest average ${"%.1f".format(pts.last().value)} out of 5.",
        )
        EdgeLabels(
            if (pts.size == 1) listOf(pts.first().date.format(shortDate))
            else listOf(pts.first().date.format(shortDate), pts.last().date.format(shortDate)),
        )
    }
}

@Composable
private fun MoreToolsRow(onNavigate: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AssistChip(
            onClick = { onNavigate(Routes.TAPER) },
            label = { Text("Taper plan") },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.TrendingDown, contentDescription = null) },
        )
        AssistChip(
            onClick = { onNavigate(Routes.NRT) },
            label = { Text("NRT tracker") },
            leadingIcon = { Icon(Icons.Filled.Medication, contentDescription = null) },
        )
    }
}

private val logTime = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)

@Composable
private fun CravingRow(c: Craving, onDelete: () -> Unit) {
    val trig = Triggers.byId(c.trigger)
    val resisted = c.outcome == Craving.OUTCOME_RESISTED
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(trig.emoji, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "${trig.label} · strength ${c.intensity}/5",
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    buildString {
                        append(Instant.ofEpochMilli(c.timestamp).atZone(ZoneId.systemDefault()).format(logTime))
                        append(" · ")
                        append(if (resisted) "Beaten" else "Slipped")
                        if (c.durationSec >= 60) append(" · ${c.durationSec / 60} min")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (resisted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onDelete) {
                Icon(Icons.Filled.Delete, contentDescription = "Delete craving")
            }
        }
        HorizontalDivider()
    }
}
