package com.leavesmoke.app.feature.journal

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.io.File
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

enum class JournalView { TIMELINE, CALENDAR }

data class JournalFilters(
    val query: String = "",
    val tag: String? = null,
    val day: LocalDate? = null,
    val view: JournalView = JournalView.TIMELINE,
    val month: YearMonth = YearMonth.now(),
    val dismissedMemoryId: Long? = null,
)

data class JournalUiState(
    val loaded: Boolean = false,
    val totalCount: Int = 0,
    val visible: List<JournalEntry> = emptyList(),
    val filters: JournalFilters = JournalFilters(),
    val searchFailed: Boolean = false,
    val moodByDay: Map<LocalDate, Double> = emptyMap(),
    val memory: JournalLogic.Memory? = null,
    val todayPrompt: JournalPrompt = JournalPrompts.promptForDay(0),
    val daysSinceQuit: Long = 0,
    val checkedInToday: Boolean = false,
) {
    val hasFilters: Boolean get() = filters.query.isNotBlank() || filters.tag != null || filters.day != null
}

private data class SearchResult(val entries: List<JournalEntry>?, val failed: Boolean)

@OptIn(FlowPreview::class)
class JournalViewModel(private val c: AppContainer) : ViewModel() {
    private val dao = c.db.journalDao()
    private val zone: ZoneId get() = ZoneId.systemDefault()

    private val filters = MutableStateFlow(JournalFilters())

    private val entries = dao.observeAll()

    private val search = combine(
        entries,
        filters.map { it.query.trim() }.distinctUntilChanged().debounce(250),
    ) { all, q -> runSearch(all, q) }.onStart { emit(SearchResult(null, false)) }

    val state: StateFlow<JournalUiState> = combine(
        entries,
        filters,
        search,
        c.prefsStore.prefs.onStart { emit(UserPrefs()) },
    ) { all, f, s, prefs -> buildState(all, f, s, prefs) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), JournalUiState())

    private suspend fun runSearch(all: List<JournalEntry>, q: String): SearchResult {
        if (q.isEmpty()) return SearchResult(null, false)
        val fts = JournalLogic.ftsQuery(q) ?: return SearchResult(emptyList(), false)
        return try {
            SearchResult(dao.search(fts), false)
        } catch (e: Exception) {
            // Fall back to a simple contains() search if FTS is unavailable or the query is rejected.
            SearchResult(all.filter { JournalLogic.matchesPlain(it, q) }, true)
        }
    }

    private fun buildState(all: List<JournalEntry>, f: JournalFilters, s: SearchResult, prefs: UserPrefs): JournalUiState {
        val zone = zone
        val today = LocalDate.now(zone)
        val base = if (f.query.isNotBlank()) s.entries ?: all.filter { JournalLogic.matchesPlain(it, f.query) } else all
        val visible = JournalLogic.filter(base, f.tag, f.day, zone)
        val days = JournalLogic.daysSinceQuit(prefs.quitDateMillis, today, zone)
        val memory = JournalLogic.findMemory(all, today, zone)?.takeIf { it.entry.id != f.dismissedMemoryId }
        return JournalUiState(
            loaded = true,
            totalCount = all.size,
            visible = visible,
            filters = f,
            searchFailed = s.failed,
            moodByDay = JournalLogic.averageMoodByDay(all, zone),
            memory = memory,
            todayPrompt = JournalPrompts.promptForDay(days),
            daysSinceQuit = days,
            checkedInToday = all.any { it.promptId == JournalPrompts.DAILY && JournalLogic.dateOf(it.createdAt, zone) == today },
        )
    }

    fun setQuery(q: String) = filters.update { it.copy(query = q.take(200)) }
    fun toggleTag(tag: String) = filters.update { it.copy(tag = if (it.tag == tag) null else tag) }
    fun selectDay(day: LocalDate?) = filters.update { it.copy(day = if (it.day == day) null else day) }
    fun setView(v: JournalView) = filters.update { it.copy(view = v) }
    fun shiftMonth(delta: Long) = filters.update { it.copy(month = it.month.plusMonths(delta)) }
    fun dismissMemory(id: Long) = filters.update { it.copy(dismissedMemoryId = id) }
    fun clearFilters() = filters.update { it.copy(query = "", tag = null, day = null) }

    suspend fun exportText(context: android.content.Context): File = JournalExporter.writeText(context, dao.all())
    suspend fun exportPdf(context: android.content.Context): File = JournalExporter.writePdf(context, dao.all())
}
