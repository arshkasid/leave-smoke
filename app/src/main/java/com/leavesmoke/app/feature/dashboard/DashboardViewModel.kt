package com.leavesmoke.app.feature.dashboard

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.domain.HealthMilestone
import com.leavesmoke.app.domain.HealthMilestones
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.feature.achievements.Achievement
import com.leavesmoke.app.feature.achievements.AchievementEngine
import com.leavesmoke.app.widget.QuitWidget
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DashboardState(
    val prefs: UserPrefs,
    val now: Long,
    val stats: QuitStats,
    val hasSlips: Boolean,
    val cravingsResisted: Int,
    val nextMilestone: HealthMilestone?,
    val nextMilestoneProgress: Float,
    val millisToNextMilestone: Long,
    val milestonesReached: Int,
    /** Most recent first. */
    val recentAchievements: List<Pair<Achievement, Long>>,
    val unlockedCount: Int,
) {
    val beforeQuit: Boolean get() = prefs.quitDateMillis > now
    val millisUntilQuit: Long get() = (prefs.quitDateMillis - now).coerceAtLeast(0)
    val moneyPerDay: Double
        get() = if (prefs.packSize > 0) prefs.cigsPerDay.toDouble() / prefs.packSize * prefs.packPrice else 0.0
}

class DashboardViewModel(private val container: AppContainer) : ViewModel() {
    private val db = container.db
    private val prefsFlow = container.prefsStore.prefs
    private val slipsFlow = db.slipDao().observeAll()
    private val resistedFlow = db.cravingDao().observeResistedCount()

    private val secondTicker: Flow<Long> = flow {
        while (true) {
            val now = System.currentTimeMillis()
            emit(now)
            delay(1000 - now % 1000)
        }
    }

    private val minuteTicker: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }

    val state: StateFlow<DashboardState?> = combine(
        prefsFlow, slipsFlow, resistedFlow, db.achievementDao().observeAll(), secondTicker,
    ) { prefs, slips, resisted, unlocked, now ->
        val stats = QuitStats.compute(prefs, slips, now)
        val elapsedMinutes = if (prefs.quitDateMillis in 1..now) (now - prefs.quitDateMillis) / 60_000 else 0L
        val next = HealthMilestones.next(elapsedMinutes)
        val millisToNext = if (next != null && prefs.quitDateMillis > 0) {
            (prefs.quitDateMillis + next.offsetMinutes * 60_000 - now).coerceAtLeast(0)
        } else 0L
        val recent = unlocked.sortedByDescending { it.unlockedAt }
            .mapNotNull { u -> AchievementEngine.byId(u.id)?.let { it to u.unlockedAt } }
        DashboardState(
            prefs = prefs,
            now = now,
            stats = stats,
            hasSlips = slips.any { it.timestamp >= prefs.quitDateMillis },
            cravingsResisted = resisted,
            nextMilestone = next,
            nextMilestoneProgress = next?.let { HealthMilestones.progress(it, elapsedMinutes) } ?: 1f,
            millisToNextMilestone = millisToNext,
            milestonesReached = HealthMilestones.reached(elapsedMinutes).size,
            recentAchievements = recent.take(8),
            unlockedCount = recent.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _celebration = MutableStateFlow<List<Achievement>>(emptyList())
    /** Achievements unlocked while the dashboard was open, to show a short celebration. */
    val celebration: StateFlow<List<Achievement>> = _celebration.asStateFlow()

    fun celebrationShown() {
        _celebration.value = emptyList()
    }

    init {
        // Re-check achievements whenever the underlying data changes, and every minute for time-based ones.
        viewModelScope.launch {
            combine(
                prefsFlow, slipsFlow, resistedFlow, db.journalDao().observeAll().map { it.size }, minuteTicker,
            ) { _, _, _, _, _ -> Unit }
                .conflate()
                .collect {
                    val fresh = runCatching { AchievementEngine.sync(container) }.getOrDefault(emptyList())
                    if (fresh.isNotEmpty()) _celebration.value = _celebration.value + fresh
                }
        }
        // Keep the home-screen widget in step with profile and slip changes.
        viewModelScope.launch {
            combine(prefsFlow, slipsFlow) { p, s ->
                listOf(p.onboarded, p.quitDateMillis, p.cigsPerDay, p.packPrice, p.packSize, p.currencyCode, s.map { it.timestamp to it.count })
            }
                .distinctUntilChanged()
                .collect { runCatching { QuitWidget.updateAll(container.appContext) } }
        }
    }
}
