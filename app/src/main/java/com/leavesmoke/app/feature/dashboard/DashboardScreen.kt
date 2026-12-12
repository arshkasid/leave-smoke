package com.leavesmoke.app.feature.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmokeFree
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.domain.formatCurrency
import com.leavesmoke.app.domain.formatDuration
import com.leavesmoke.app.feature.achievements.AchievementEngine
import com.leavesmoke.app.feature.achievements.achievementIcon
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.buddy.BuddiesDashboardCard
import com.leavesmoke.app.ui.nav.Routes
import java.text.NumberFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> DashboardViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val celebration by vm.celebration.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(celebration) {
        if (celebration.isNotEmpty()) {
            val msg = if (celebration.size == 1) "Achievement unlocked: ${celebration[0].title}"
            else "You earned ${celebration.size} new achievements"
            vm.celebrationShown()
            snackbar.showSnackbar(msg)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Leave Smoke") },
                actions = {
                    IconButton(onClick = { onNavigate(Routes.SETTINGS) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        // The bottom navigation bar of the host already accounts for the system navigation inset.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        val s = state
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Greeting(s)
            if (s.beforeQuit) CountdownCard(s) else CounterCard(s)
            ReasonCard(s.prefs.reason, onEdit = { onNavigate(Routes.SETTINGS) })
            SosButton { onNavigate(Routes.SOS) }
            StatsGrid(s)
            if (!s.beforeQuit) StreakCard(s)
            MilestoneCard(s) { onNavigate(Routes.MILESTONES) }
            BuddiesDashboardCard { onNavigate(Routes.BUDDIES) }
            AchievementsRow(s) { onNavigate(Routes.ACHIEVEMENTS) }
            QuickActions(s, onNavigate)
            MoneyGoalCard(s)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun Greeting(s: DashboardState) {
    val hour = Instant.ofEpochMilli(s.now).atZone(ZoneId.systemDefault()).hour
    val part = when (hour) {
        in 5..11 -> "Good morning"
        in 12..16 -> "Good afternoon"
        in 17..21 -> "Good evening"
        else -> "Hello"
    }
    val name = s.prefs.name.trim()
    Column {
        Text(
            if (name.isNotEmpty()) "$part, $name" else part,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            when {
                s.beforeQuit -> "Every bit of preparation makes quit day easier."
                s.stats.days == 0L -> "Day one. You are already doing it."
                else -> "One day at a time. You are doing great."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun CounterCard(s: DashboardState) {
    val total = s.stats.elapsedMillis / 1000
    val parts = listOf(
        total / 86400 to "days",
        (total % 86400) / 3600 to "hours",
        (total % 3600) / 60 to "min",
        total % 60 to "sec",
    )
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics {
                contentDescription = "Smoke-free for ${parts[0].first} days, ${parts[1].first} hours and ${parts[2].first} minutes"
            },
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SmokeFree, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                Spacer(Modifier.width(8.dp))
                Text("Smoke-free for", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Spacer(Modifier.height(12.dp))
            TimeUnits(parts, MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun CountdownCard(s: DashboardState) {
    val total = s.millisUntilQuit / 1000
    val parts = listOf(
        total / 86400 to "days",
        (total % 86400) / 3600 to "hours",
        (total % 3600) / 60 to "min",
        total % 60 to "sec",
    )
    val date = Instant.ofEpochMilli(s.prefs.quitDateMillis).atZone(ZoneId.systemDefault())
        .format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Before quit date", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(date, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Spacer(Modifier.height(12.dp))
            Box(Modifier.clearAndSetSemantics {
                contentDescription = "${parts[0].first} days, ${parts[1].first} hours and ${parts[2].first} minutes until quit day"
            }) {
                TimeUnits(parts, MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Use this time to prepare: tell someone you trust, clear away lighters and ashtrays, and plan what you will do at your usual smoking moments.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun TimeUnits(parts: List<Pair<Long, String>>, color: Color) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        parts.forEach { (value, label) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                Text(
                    if (label == "days") value.toString() else value.toString().padStart(2, '0'),
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Bold,
                    color = color,
                    maxLines = 1,
                )
                Text(label, style = MaterialTheme.typography.labelMedium, color = color)
            }
        }
    }
}

@Composable
private fun ReasonCard(reason: String, onEdit: () -> Unit) {
    if (reason.isBlank()) {
        Card(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onEdit)) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.FavoriteBorder, contentDescription = null)
                Spacer(Modifier.width(12.dp))
                Text("Add your reason for quitting in settings. It helps on hard days.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        return
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("My reason", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onTertiaryContainer)
                Text(
                    reason,
                    style = MaterialTheme.typography.titleMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
            }
        }
    }
}

@Composable
private fun SosButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
        ),
        shape = RoundedCornerShape(20.dp),
        contentPadding = PaddingValues(vertical = 18.dp, horizontal = 20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
    ) {
        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(12.dp))
        Column {
            Text("SOS: I have a craving", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("Get through the next few minutes", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsGrid(s: DashboardState) {
    val nf = NumberFormat.getIntegerInstance()
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        maxItemsInEachRow = 2,
        modifier = Modifier.fillMaxWidth(),
    ) {
        val mod = Modifier.weight(1f).widthIn(min = 140.dp)
        StatCard(Icons.Filled.Savings, "Money saved", s.stats.formatMoney(), mod)
        StatCard(Icons.AutoMirrored.Filled.TrendingDown, "Cigarettes avoided", nf.format(s.stats.cigarettesAvoided), mod)
        StatCard(Icons.Filled.Favorite, "Life regained", lifeText(s.stats.lifeRegainedMinutes), mod)
        StatCard(Icons.Filled.SelfImprovement, "Cravings beaten", nf.format(s.cravingsResisted.toLong()), mod)
    }
}

private fun lifeText(minutes: Long): String = when {
    minutes < 60 -> "${minutes}m"
    else -> formatDuration(minutes * 60_000)
}

@Composable
private fun StatCard(icon: ImageVector, label: String, value: String, modifier: Modifier) {
    Card(modifier.semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(8.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun StreakCard(s: DashboardState) {
    Card(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.LocalFireDepartment, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text("Streaks", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text(formatDuration(s.stats.currentStreakMillis), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Current streak", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(Modifier.weight(1f)) {
                    Text(formatDuration(s.stats.longestStreakMillis), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("Longest streak", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (s.hasSlips) {
                Spacer(Modifier.height(10.dp))
                Text(
                    "Slips do not erase your progress. Your total smoke-free time, money saved and health gains all still count.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, onClick: () -> Unit, trailing: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun MilestoneCard(s: DashboardState, onClick: () -> Unit) {
    val m = s.nextMilestone
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Next health milestone", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Open health timeline")
            }
            if (m == null) {
                Text("You have reached every milestone on the timeline.", style = MaterialTheme.typography.titleMedium)
                Text("Your body keeps thanking you every day.", style = MaterialTheme.typography.bodyMedium)
            } else {
                Text(m.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(m.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinearProgressIndicator(
                    progress = { if (s.beforeQuit) 0f else s.nextMilestoneProgress },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                )
                Text(
                    if (s.beforeQuit) "Starts counting on quit day"
                    else "${formatDuration(s.millisToNextMilestone)} to go  ·  ${s.milestonesReached} reached so far",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AchievementsRow(s: DashboardState, onClick: () -> Unit) {
    Column {
        SectionHeader("Achievements", onClick, trailing = "${s.unlockedCount} of ${AchievementEngine.all.size}")
        Spacer(Modifier.height(6.dp))
        if (s.recentAchievements.isEmpty()) {
            Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.EmojiEvents, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        if (s.beforeQuit) "Your first badge comes after 24 hours smoke-free."
                        else "Your first badge is close. Keep going, every hour counts.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        } else {
            val fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(s.recentAchievements, key = { it.first.id }) { (a, at) ->
                    val date = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().format(fmt)
                    Card(
                        onClick = onClick,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        modifier = Modifier.width(132.dp),
                    ) {
                        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(40.dp)) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(achievementIcon(a.category), contentDescription = null, tint = MaterialTheme.colorScheme.onSecondary)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                a.title,
                                style = MaterialTheme.typography.labelLarge,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
            }
        }
    }
}

private data class QuickAction(val label: String, val icon: ImageVector, val route: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickActions(s: DashboardState, onNavigate: (String) -> Unit) {
    val actions = buildList {
        add(QuickAction("Journal check-in", Icons.Filled.EditNote, Routes.journalEdit(prompt = "daily")))
        add(QuickAction("Log a slip", Icons.AutoMirrored.Filled.Undo, Routes.slip()))
        if (s.prefs.method == QuitMethod.TAPER.name) add(QuickAction("Taper plan", Icons.AutoMirrored.Filled.TrendingDown, Routes.TAPER))
        if (s.prefs.method == QuitMethod.NRT.name) add(QuickAction("NRT tracker", Icons.Filled.Medication, Routes.NRT))
        add(QuickAction("Get support", Icons.Filled.SupportAgent, Routes.RESOURCES))
    }
    Column {
        Text("Quick actions", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            maxItemsInEachRow = 2,
            modifier = Modifier.fillMaxWidth(),
        ) {
            actions.forEach { a ->
                Card(
                    onClick = { onNavigate(a.route) },
                    modifier = Modifier.weight(1f).widthIn(min = 140.dp).heightIn(min = 56.dp),
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(a.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(a.label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun MoneyGoalCard(s: DashboardState) {
    val perDay = s.moneyPerDay
    if (perDay <= 0.0) return
    val code = s.prefs.currencyCode
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lightbulb, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                Spacer(Modifier.width(8.dp))
                Text("What could you buy?", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Every smoke-free day keeps about ${formatCurrency(perDay, code)} in your pocket. " +
                    "That is ${formatCurrency(perDay * 30, code)} a month and ${formatCurrency(perDay * 365, code)} a year.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (s.stats.moneySaved > 0) "You already have ${s.stats.formatMoney()}. Pick something to save it for: a trip, a gift for someone you love, or a treat just for you."
                else "Pick something to save it for: a trip, a gift for someone you love, or a treat just for you.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
