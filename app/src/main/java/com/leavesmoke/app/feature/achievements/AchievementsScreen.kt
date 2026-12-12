package com.leavesmoke.app.feature.achievements

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Timer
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Icon for an achievement category, shared with the dashboard. */
fun achievementIcon(category: AchievementCategory): ImageVector = when (category) {
    AchievementCategory.TIME -> Icons.Filled.Timer
    AchievementCategory.MONEY -> Icons.Filled.Savings
    AchievementCategory.CRAVINGS -> Icons.Filled.SelfImprovement
    AchievementCategory.JOURNAL -> Icons.AutoMirrored.Filled.MenuBook
    AchievementCategory.PLAN -> Icons.Filled.Flag
}

data class AchievementItem(val achievement: Achievement, val unlockedAt: Long?, val progress: Float)

data class AchievementsUiState(val items: List<AchievementItem>) {
    val unlocked: Int get() = items.count { it.unlockedAt != null }
}

@OptIn(ExperimentalCoroutinesApi::class)
class AchievementsViewModel(private val container: AppContainer) : ViewModel() {
    val state: StateFlow<AchievementsUiState?> = combine(
        container.db.achievementDao().observeAll(),
        container.prefsStore.prefs,
    ) { unlocked, prefs -> unlocked to prefs }
        .mapLatest { (unlocked, prefs) ->
            val inputs = runCatching { AchievementEngine.loadInputs(container) }.getOrNull()
            val unlockedMap = unlocked.associate { it.id to it.unlockedAt }
            val visible = AchievementEngine.all.filter { a ->
                when (a.id) {
                    "taper_done" -> prefs.method == QuitMethod.TAPER.name || a.id in unlockedMap
                    "nrt_28" -> prefs.method == QuitMethod.NRT.name || a.id in unlockedMap
                    else -> true
                }
            }
            AchievementsUiState(
                visible.map { a ->
                    val at = unlockedMap[a.id]
                    AchievementItem(a, at, if (at != null) 1f else inputs?.let { AchievementEngine.progress(a, it) } ?: 0f)
                }
            )
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        viewModelScope.launch { runCatching { AchievementEngine.sync(container) } }
    }
}

@Composable
fun AchievementsScreen(onBack: () -> Unit) {
    val vm = appViewModel { c -> AchievementsViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    AppScaffold(title = "Achievements", onBack = onBack) { padding ->
        val s = state
        if (s == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            return@AppScaffold
        }
        val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 150.dp),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) { Summary(s) }
            AchievementCategory.entries.forEach { cat ->
                val items = s.items.filter { it.achievement.category == cat }
                if (items.isEmpty()) return@forEach
                item(span = { GridItemSpan(maxLineSpan) }, key = "h_${cat.name}") {
                    Text(
                        cat.label,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(items, key = { it.achievement.id }) { item -> AchievementTile(item, dateFmt) }
            }
        }
    }
}

@Composable
private fun Summary(s: AchievementsUiState) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "${s.unlocked} of ${s.items.size} earned",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { if (s.items.isEmpty()) 0f else s.unlocked.toFloat() / s.items.size },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                if (s.unlocked == 0) "Your first badge is on its way. Every smoke-free hour counts."
                else "Each one is proof of what you can do. Keep going at your own pace.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun AchievementTile(item: AchievementItem, dateFmt: DateTimeFormatter) {
    val a = item.achievement
    val unlocked = item.unlockedAt != null
    val dateText = item.unlockedAt?.let {
        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate().format(dateFmt)
    }
    val desc = if (unlocked) "${a.title}, earned $dateText. ${a.description}"
    else "${a.title}, locked, ${(item.progress * 100).toInt()} percent. ${a.description}"
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (unlocked) MaterialTheme.colorScheme.secondaryContainer
            else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clearAndSetSemantics { contentDescription = desc },
    ) {
        Column(
            Modifier.padding(14.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Surface(
                shape = CircleShape,
                color = if (unlocked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(52.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (unlocked) achievementIcon(a.category) else Icons.Filled.Lock,
                        contentDescription = null,
                        tint = if (unlocked) MaterialTheme.colorScheme.onSecondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                a.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                color = if (unlocked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                a.description,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                color = if (unlocked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            if (unlocked) {
                Text(
                    "Earned $dateText",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            } else {
                LinearProgressIndicator(progress = { item.progress }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
