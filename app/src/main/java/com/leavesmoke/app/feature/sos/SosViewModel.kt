package com.leavesmoke.app.feature.sos

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SosStep { INTENSITY, TOOLS, BREATHING, GAME, REASONS, TIPS, FINISH, CELEBRATE }

data class SosUiState(
    val step: SosStep = SosStep.INTENSITY,
    val intensity: Int? = null,
    val trigger: String? = null,
    val startedAt: Long = System.currentTimeMillis(),
    /** The most recent tool used, stored as the craving's exercise. */
    val lastTool: String? = null,
    val saving: Boolean = false,
    val savedCravingId: Long? = null,
    val finishedAt: Long? = null,
)

class SosViewModel(private val c: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(SosUiState())
    val state: StateFlow<SosUiState> = _state.asStateFlow()

    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val slips: StateFlow<List<Slip>> = c.db.slipDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val resistedCount: StateFlow<Int> = c.db.cravingDao().observeResistedCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /**
     * SOS is a bottom tab whose state is kept while the user is elsewhere. When they come back much
     * later, start a fresh flow instead of showing an old one.
     */
    fun onEnter(now: Long = System.currentTimeMillis()) {
        val s = _state.value
        val staleFinish = s.finishedAt != null && now - s.finishedAt > STALE_FINISH_MS
        val staleFlow = s.finishedAt == null && now - s.startedAt > STALE_FLOW_MS
        if (staleFinish || staleFlow) reset(now)
    }

    fun reset(now: Long = System.currentTimeMillis()) {
        _state.value = SosUiState(startedAt = now)
    }

    fun setIntensity(v: Int) = _state.update { it.copy(intensity = v.coerceIn(1, 5)) }

    fun toggleTrigger(id: String) = _state.update { it.copy(trigger = if (it.trigger == id) null else id) }

    fun go(step: SosStep) = _state.update { it.copy(step = step) }

    fun useTool(tool: String, step: SosStep? = null) =
        _state.update { it.copy(lastTool = tool, step = step ?: it.step) }

    fun back() = _state.update {
        when (it.step) {
            SosStep.TOOLS -> it.copy(step = SosStep.INTENSITY)
            SosStep.INTENSITY, SosStep.CELEBRATE -> it
            else -> it.copy(step = SosStep.TOOLS)
        }
    }

    private fun buildCraving(outcome: String, now: Long): Craving {
        val s = _state.value
        return Craving(
            timestamp = s.startedAt,
            intensity = s.intensity ?: 3,
            trigger = s.trigger ?: "other",
            outcome = outcome,
            exercise = s.lastTool,
            durationSec = WaveTimer.elapsedSec(s.startedAt, now),
        )
    }

    fun saveResisted(now: Long = System.currentTimeMillis()) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = c.db.cravingDao().insert(buildCraving(Craving.OUTCOME_RESISTED, now))
            _state.update { it.copy(saving = false, savedCravingId = id, step = SosStep.CELEBRATE, finishedAt = now) }
        }
    }

    fun saveSlipped(now: Long = System.currentTimeMillis(), onSaved: (Long) -> Unit) {
        if (_state.value.saving) return
        _state.update { it.copy(saving = true) }
        viewModelScope.launch {
            val id = c.db.cravingDao().insert(buildCraving(Craving.OUTCOME_SLIPPED, now))
            reset()
            onSaved(id)
        }
    }

    companion object {
        const val STALE_FINISH_MS = 10 * 60 * 1000L
        const val STALE_FLOW_MS = 60 * 60 * 1000L
    }
}
