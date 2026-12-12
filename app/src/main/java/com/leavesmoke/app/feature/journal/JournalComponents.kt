package com.leavesmoke.app.feature.journal

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.ui.theme.Danger
import com.leavesmoke.app.ui.theme.Ember
import com.leavesmoke.app.ui.theme.Leaf
import com.leavesmoke.app.ui.theme.LeafLight
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

private val moodStops = listOf(Danger, Ember, Color(0xFFE2B93B), LeafLight, Leaf)

/** Color for a (possibly averaged) mood between 1 and 5. */
fun moodColor(mood: Double): Color {
    val m = mood.coerceIn(1.0, 5.0) - 1.0
    val i = m.toInt().coerceAtMost(3)
    return lerp(moodStops[i], moodStops[i + 1], (m - i).toFloat())
}

private val timeFmt: DateTimeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)

fun formatEntryDate(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val dt = java.time.Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val day = when (val d = dt.toLocalDate()) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> if (d.year == today.year) DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault()).format(d)
        else DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(d)
    }
    return "$day, ${timeFmt.format(dt)}"
}

fun formatTime(millis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    timeFmt.format(java.time.Instant.ofEpochMilli(millis).atZone(zone))

@Composable
fun SmallBadge(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, container: Color = MaterialTheme.colorScheme.surfaceVariant) {
    Surface(shape = RoundedCornerShape(50), color = container) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(text, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun JournalEntryCard(entry: JournalEntry, onClick: () -> Unit) {
    val thumb by rememberPhoto(entry.photoUri, 192)
    val summary = remember(entry) {
        buildString {
            append(formatEntryDate(entry.createdAt)).append(". Mood ").append(Moods.label(entry.mood)).append(". ")
            entry.cravingLevel?.let { append("Craving level $it of 5. ") }
            if (entry.voiceUri != null) append("Has a voice note. ")
            if (entry.photoUri != null) append("Has a photo. ")
        }
    }
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth().semantics { contentDescription = summary }) {
        Row(Modifier.padding(14.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(Moods.emoji(entry.mood), style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        formatEntryDate(entry.createdAt),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry.voiceUri != null) Icon(Icons.Filled.Mic, contentDescription = "Voice note", modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    entry.cravingLevel?.let { SmallBadge("Craving $it/5") }
                    when {
                        entry.linkedCravingId != null -> SmallBadge("From a craving", Icons.Filled.Link, MaterialTheme.colorScheme.tertiaryContainer)
                        entry.linkedSlipId != null -> SmallBadge("From a slip", Icons.Filled.Link, MaterialTheme.colorScheme.tertiaryContainer)
                    }
                    entry.tags.forEach { SmallBadge("#" + JournalExportFormat.tagLabel(it).lowercase(), container = MaterialTheme.colorScheme.secondaryContainer) }
                }
                val prompt = JournalPrompts.byId(entry.promptId)
                if (entry.text.isNotBlank()) {
                    Text(
                        JournalLogic.preview(entry.text, 240),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        prompt?.title ?: "Mood check-in",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (entry.photoUri != null) {
                Spacer(Modifier.width(12.dp))
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumb
                    if (bmp != null) Image(bmp, contentDescription = "Attached photo", contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp))
                    else Icon(Icons.Filled.Photo, contentDescription = "Attached photo")
                }
            }
        }
    }
}

@Composable
fun MoodCalendar(
    month: YearMonth,
    moodByDay: Map<LocalDate, Double>,
    selected: LocalDate?,
    onSelect: (LocalDate) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val firstDow: DayOfWeek = remember { WeekFields.of(Locale.getDefault()).firstDayOfWeek }
    val cells = remember(month, firstDow) { JournalLogic.monthGrid(month, firstDow) }
    val today = LocalDate.now()
    val title = month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.getDefault()) + " " + month.year
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onPrev) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month") }
                Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                IconButton(onClick = onNext, enabled = month < YearMonth.now()) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
                }
            }
            Row(Modifier.fillMaxWidth()) {
                JournalLogic.weekDays(firstDow).forEach { d ->
                    Text(
                        d.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            Spacer(Modifier.size(4.dp))
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                            if (date != null) DayCell(date, moodByDay[date], date == today, date == selected, date.isAfter(today)) { onSelect(date) }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Mood ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                (1..5).forEach { m ->
                    Box(Modifier.padding(horizontal = 3.dp).size(14.dp).clip(CircleShape).background(moodColor(m.toDouble())))
                    Text(Moods.emoji(m), style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.width(4.dp))
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, mood: Double?, isToday: Boolean, isSelected: Boolean, isFuture: Boolean, onClick: () -> Unit) {
    val bg = mood?.let { moodColor(it) } ?: Color.Transparent
    val fg = when {
        mood != null -> if (bg.luminance() > 0.45f) Color.Black else Color.White
        isFuture -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val border = when {
        isSelected -> BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface)
        isToday -> BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        else -> null
    }
    val label = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)) +
        (mood?.let { ", average mood ${Moods.label(Math.round(it).toInt())}" } ?: ", no entries") +
        (if (isSelected) ", selected" else "")
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .clip(CircleShape)
            .background(bg)
            .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
            .clickable(enabled = !isFuture, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            date.dayOfMonth.toString(),
            color = fg,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (isToday || isSelected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}
