package com.leavesmoke.app.feature.milestones

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.domain.HealthMilestone
import com.leavesmoke.app.domain.HealthMilestones
import com.leavesmoke.app.domain.formatDuration
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

data class MilestonesUiState(
    val quitDateMillis: Long,
    val now: Long,
    val hasSlips: Boolean,
) {
    val started: Boolean get() = quitDateMillis in 1..now
    val elapsedMinutes: Long get() = if (started) (now - quitDateMillis) / 60_000 else 0L
}

class MilestonesViewModel(container: AppContainer) : ViewModel() {
    private val ticker = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(30_000)
        }
    }

    val state: StateFlow<MilestonesUiState?> = combine(
        container.prefsStore.prefs,
        container.db.slipDao().observeAll(),
        ticker,
    ) { prefs, slips, now ->
        MilestonesUiState(prefs.quitDateMillis, now, slips.any { it.timestamp >= prefs.quitDateMillis && prefs.quitDateMillis > 0 })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun MilestonesScreen(onBack: () -> Unit) {
    val vm = appViewModel { c -> MilestonesViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    AppScaffold(title = "Health timeline", onBack = onBack) { padding ->
        val s = state
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@AppScaffold
        }
        val milestones = HealthMilestones.all
        val elapsed = s.elapsedMinutes
        val next = if (s.started) HealthMilestones.next(elapsed) else milestones.first()
        val reachedCount = if (s.started) HealthMilestones.reached(elapsed).size else 0
        LazyColumn(
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item {
                Header(s, reachedCount, milestones.size)
                Spacer(Modifier.height(16.dp))
            }
            itemsIndexed(milestones, key = { _, m -> m.id }) { index, m ->
                val reached = s.started && m.offsetMinutes <= elapsed
                TimelineRow(
                    milestone = m,
                    reached = reached,
                    isNext = m == next,
                    progress = if (s.started) HealthMilestones.progress(m, elapsed) else 0f,
                    quitDateMillis = s.quitDateMillis,
                    now = s.now,
                    isFirst = index == 0,
                    isLast = index == milestones.lastIndex,
                    lineReachedBelow = s.started && index < milestones.lastIndex && milestones[index + 1].offsetMinutes <= elapsed,
                )
            }
            item {
                Spacer(Modifier.height(16.dp))
                Disclaimer(s.hasSlips)
            }
        }
    }
}

@Composable
private fun Header(s: MilestonesUiState, reached: Int, total: Int) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            val title = when {
                s.quitDateMillis <= 0L -> "Your timeline starts on your quit day"
                !s.started -> "Your body starts healing on quit day"
                else -> "$reached of $total milestones reached"
            }
            Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.height(4.dp))
            Text(
                if (s.started) "Your body begins to recover within minutes of your last cigarette, and keeps going for years."
                else "The first changes happen within 20 minutes. Here is what to look forward to.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun TimelineRow(
    milestone: HealthMilestone,
    reached: Boolean,
    isNext: Boolean,
    progress: Float,
    quitDateMillis: Long,
    now: Long,
    isFirst: Boolean,
    isLast: Boolean,
    lineReachedBelow: Boolean,
) {
    val reachedColor = MaterialTheme.colorScheme.primary
    val pendingColor = MaterialTheme.colorScheme.outlineVariant
    val lineAbove = if (reached) reachedColor else pendingColor
    val lineBelow = if (lineReachedBelow) reachedColor else pendingColor
    val status = when {
        reached -> "reached"
        isNext -> "in progress, ${(progress * 100).toInt()} percent"
        else -> "not reached yet"
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .semantics(mergeDescendants = true) { stateDescription = status },
    ) {
        Box(
            Modifier
                .width(36.dp)
                .fillMaxHeight()
                .drawBehind {
                    val x = size.width / 2
                    val dotY = 30.dp.toPx()
                    val stroke = 3.dp.toPx()
                    if (!isFirst) drawLine(lineAbove, Offset(x, 0f), Offset(x, dotY), stroke)
                    if (!isLast) drawLine(lineBelow, Offset(x, dotY), Offset(x, size.height), stroke)
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(
                Modifier
                    .padding(top = 18.dp)
                    .size(24.dp)
                    .background(
                        when {
                            reached -> reachedColor
                            isNext -> MaterialTheme.colorScheme.tertiary
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (reached) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        Card(
            colors = CardDefaults.cardColors(
                containerColor = when {
                    isNext -> MaterialTheme.colorScheme.tertiaryContainer
                    reached -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                },
            ),
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 6.dp),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        milestone.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        color = if (isNext) MaterialTheme.colorScheme.onTertiaryContainer else Color.Unspecified,
                    )
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            "Source: ${milestone.source}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
                Text(
                    milestone.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isNext) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                when {
                    reached && quitDateMillis > 0 -> {
                        val at = Instant.ofEpochMilli(quitDateMillis + milestone.offsetMinutes * 60_000)
                            .atZone(ZoneId.systemDefault()).toLocalDate()
                            .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                        Text("Reached $at", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    isNext -> {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                        if (quitDateMillis in 1..now) {
                            val left = quitDateMillis + milestone.offsetMinutes * 60_000 - now
                            Text(
                                "${formatDuration(left.coerceAtLeast(0))} to go",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Disclaimer(hasSlips: Boolean) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp)) {
            Icon(Icons.Outlined.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(HealthMilestones.DISCLAIMER, style = MaterialTheme.typography.bodySmall)
                if (hasSlips) {
                    Text(
                        "This timeline counts from your quit date. After a slip, short-term changes like carbon monoxide and nicotine levels start again from your last cigarette, while the longer-term benefits keep building as you stay smoke-free.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    "If you have symptoms or questions about your health, please talk to a doctor.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}
