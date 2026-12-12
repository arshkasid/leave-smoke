package com.leavesmoke.app.coach.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.coach.WorkManagerCheckinScheduler
import com.leavesmoke.app.coach.agent.AppCoachDataSource
import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.agent.CoachAgent
import com.leavesmoke.app.coach.agent.CoachPrompts
import com.leavesmoke.app.coach.agent.CoachSafety
import com.leavesmoke.app.coach.agent.CoachToolbox
import com.leavesmoke.app.coach.engine.CoachEngines
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.engine.EnginePreference
import com.leavesmoke.app.coach.engine.EngineSelection
import com.leavesmoke.app.coach.reflection.WeeklyReflection
import com.leavesmoke.app.coach.rules.RulesEngine
import com.leavesmoke.app.data.db.CoachMessage
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** A chat bubble with the action buttons that belong to it. */
data class ChatItem(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val timestamp: Long,
    val actions: List<CoachAction> = emptyList(),
)

data class EngineUi(
    val kind: EngineKind = EngineKind.RULES,
    val checking: Boolean = true,
    /** Shown when the preferred engine was not usable. */
    val note: String? = null,
)

class CoachViewModel(private val c: AppContainer) : ViewModel() {
    private val dao = c.db.coachDao()
    private val data = AppCoachDataSource(c)
    private val toolbox = CoachToolbox(data, WorkManagerCheckinScheduler(c.appContext))
    private val rules = RulesEngine(toolbox)
    private val agent = CoachAgent(toolbox, rules)
    private val selector = CoachEngines.selector(c.appContext, c.prefsStore)
    private val selectMutex = Mutex()
    private var selection: EngineSelection? = null

    val prefs: StateFlow<UserPrefs?> = c.prefsStore.prefs.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val messages: StateFlow<List<ChatItem>> = dao.observeAll().map(::toItems)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    private val _engine = MutableStateFlow(EngineUi())
    val engine: StateFlow<EngineUi> = _engine.asStateFlow()

    private val _reflecting = MutableStateFlow(false)
    val reflecting: StateFlow<Boolean> = _reflecting.asStateFlow()

    init {
        viewModelScope.launch {
            c.prefsStore.prefs.map { it.aiEnginePreference to it.localModelPath }.distinctUntilChanged().collect {
                refreshEngine()
            }
        }
    }

    private suspend fun refreshEngine(): EngineSelection = selectMutex.withLock {
        _engine.update { it.copy(checking = true) }
        val pref = c.prefsStore.current().aiEnginePreference
        val sel = selector.select(pref)
        selection = sel
        if (sel.kind != EngineKind.GEMINI_NANO) CoachEngines.maybeDownloadNano(c.appContext, EnginePreference.from(pref))
        _engine.value = EngineUi(kind = sel.kind, checking = false, note = sel.note)
        sel
    }

    fun recheckEngine() {
        viewModelScope.launch { refreshEngine() }
    }

    fun dismissNote() = _engine.update { it.copy(note = null) }

    fun send(text: String) {
        val t = text.trim().take(MAX_INPUT_CHARS)
        if (t.isEmpty() || _generating.value) return
        _generating.value = true
        viewModelScope.launch {
            try {
                val history = dao.latest(8).reversed()
                    .filter { it.role == ROLE_USER || it.role == ROLE_ASSISTANT }
                    .map { it.role to it.text }
                dao.insert(CoachMessage(timestamp = System.currentTimeMillis(), role = ROLE_USER, text = t))
                val sel = selection ?: refreshEngine()
                val reply = agent.respond(t, history, sel.engine, seed = history.size + t.length)
                val ts = System.currentTimeMillis()
                dao.insert(CoachMessage(timestamp = ts, role = ROLE_ASSISTANT, text = reply.text))
                reply.actions.forEach { a ->
                    dao.insert(CoachMessage(timestamp = ts, role = ROLE_TOOL, text = a.encode(), toolName = CoachAction.TOOL_NAME))
                }
                if (reply.usedFallback) {
                    val fresh = refreshEngine()
                    _engine.update {
                        it.copy(note = fresh.note ?: "The on-device model couldn't answer that time, so the offline coach stepped in.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                dao.insert(
                    CoachMessage(
                        timestamp = System.currentTimeMillis(), role = ROLE_ASSISTANT,
                        text = "Sorry, something went wrong on my side. Please try again in a moment.",
                    )
                )
            } finally {
                _generating.value = false
            }
        }
    }

    fun clearChat() {
        viewModelScope.launch { dao.clear() }
    }

    fun enableCoach() {
        viewModelScope.launch { c.prefsStore.update { it.copy(aiCoachEnabled = true) } }
    }

    fun generateReflection() {
        if (_reflecting.value) return
        _reflecting.value = true
        viewModelScope.launch {
            try {
                val weekly = WeeklyReflection.gather(data)
                val template = WeeklyReflection.template(weekly)
                val engine = (selection ?: refreshEngine()).engine
                val text = if (engine != null && !weekly.isEmpty) {
                    try {
                        val raw = engine.generate(CoachPrompts.REFLECTION_SYSTEM, CoachPrompts.weeklyReflection(WeeklyReflection.facts(weekly)))
                        CoachSafety.review(raw)?.takeIf { it != CoachSafety.SAFE_FALLBACK } ?: template
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        template
                    }
                } else template
                c.prefsStore.update {
                    it.copy(lastWeeklyReflection = text, lastWeeklyReflectionMillis = System.currentTimeMillis())
                }
            } finally {
                _reflecting.value = false
            }
        }
    }

    override fun onCleared() {
        // Free the local model's memory when the coach is not on screen.
        CoachEngines.local(c.appContext, c.prefsStore).close()
    }

    companion object {
        const val ROLE_USER = "user"
        const val ROLE_ASSISTANT = "assistant"
        const val ROLE_TOOL = "tool"
        const val MAX_INPUT_CHARS = 1000

        /** Groups persisted action rows under the assistant message before them. Pure. */
        fun toItems(rows: List<CoachMessage>): List<ChatItem> {
            val out = mutableListOf<ChatItem>()
            for (m in rows) {
                when (m.role) {
                    ROLE_USER -> out += ChatItem(m.id, true, m.text, m.timestamp)
                    ROLE_ASSISTANT -> out += ChatItem(m.id, false, m.text, m.timestamp)
                    ROLE_TOOL -> if (m.toolName == CoachAction.TOOL_NAME) {
                        val action = CoachAction.decode(m.text) ?: continue
                        val idx = out.indexOfLast { !it.fromUser }
                        if (idx >= 0 && action !in out[idx].actions) {
                            out[idx] = out[idx].copy(actions = out[idx].actions + action)
                        }
                    }
                }
            }
            return out
        }
    }
}
