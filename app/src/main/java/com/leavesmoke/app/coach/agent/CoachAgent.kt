package com.leavesmoke.app.coach.agent

import com.leavesmoke.app.coach.engine.CoachEngine
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.rules.CoachIntent
import com.leavesmoke.app.coach.rules.IntentDetector
import com.leavesmoke.app.coach.rules.RulesEngine
import com.leavesmoke.app.domain.SafetyScanner
import kotlinx.coroutines.CancellationException

/** One finished coach turn. */
data class AgentReply(
    val text: String,
    val actions: List<CoachAction>,
    /** The engine that actually produced [text]. */
    val engine: EngineKind,
    /** True when the selected LLM failed and the rules coach answered instead. */
    val usedFallback: Boolean = false,
    val toolsUsed: List<String> = emptyList(),
    val crisis: Boolean = false,
)

/**
 * The coach agent. Runs the safety check, then either the rules engine or an LLM tool loop:
 * the model answers with a single JSON tool call or a plain text final answer; tool results are
 * appended to the transcript; at most [maxToolCalls] tool calls before a final answer.
 */
class CoachAgent(
    private val toolbox: CoachToolbox,
    private val rules: RulesEngine,
    private val maxToolCalls: Int = 3,
) {
    /**
     * @param history earlier (role, text) turns, oldest first, without the new message.
     * @param seed varies the rules engine's wording between turns.
     */
    suspend fun respond(
        userText: String,
        history: List<Pair<String, String>>,
        engine: CoachEngine?,
        seed: Int = 0,
    ): AgentReply {
        val level = SafetyScanner.scan(userText)
        if (level == SafetyScanner.Level.CRISIS) {
            val (text, actions) = CoachSafety.crisisReply(userText)
            return AgentReply(text, actions, EngineKind.RULES, crisis = true)
        }
        val distress = level == SafetyScanner.Level.DISTRESS

        if (engine == null || engine.kind == EngineKind.RULES) {
            return rulesReply(userText, seed, distress, usedFallback = false)
        }
        return try {
            val r = llmLoop(userText, history, engine)
            if (r == null) {
                rulesReply(userText, seed, distress, usedFallback = true)
            } else {
                val extra = listOfNotNull(
                    CoachAction.RESOURCES.takeIf { distress },
                    intentAction(userText),
                )
                r.copy(actions = (r.actions + extra).distinct())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            rulesReply(userText, seed, distress, usedFallback = true)
        }
    }

    private suspend fun rulesReply(text: String, seed: Int, distress: Boolean, usedFallback: Boolean): AgentReply {
        val r = if (distress) rules.distressReply(seed) else rules.reply(text, seed)
        return AgentReply(r.text, r.actions.distinct(), EngineKind.RULES, usedFallback = usedFallback, toolsUsed = emptyList())
    }

    /** Returns null when the model produced nothing usable. */
    private suspend fun llmLoop(userText: String, history: List<Pair<String, String>>, engine: CoachEngine): AgentReply? {
        val system = CoachPrompts.system(toolbox.prefs().name)
        val transcript = StringBuilder(CoachPrompts.history(history))
        transcript.append("User: ").append(userText.trim()).append('\n')
        val actions = mutableListOf<CoachAction>()
        val used = mutableListOf<String>()
        val seen = mutableMapOf<String, ToolResult>()
        var calls = 0

        for (step in 0..maxToolCalls) {
            val raw = engine.generate(system, "$transcript" + "Coach:")
            val call = ToolCallParser.parse(raw)
            if (call == null) {
                val text = CoachSafety.review(raw) ?: return null
                return AgentReply(text, actions.distinct(), engine.kind, toolsUsed = used)
            }
            if (calls >= maxToolCalls) break
            val key = call.toJson()
            val result = seen[key] ?: execute(call, userText).also { seen[key] = it }
            calls++
            used += call.name
            result.action?.let { actions += it }
            transcript.append("Coach: ").append(key).append('\n')
            transcript.append("Tool result (").append(call.name).append("): ").append(result.text).append('\n')
            if (calls >= maxToolCalls) transcript.append(CoachPrompts.FINAL_NUDGE).append('\n')
        }
        // Tool budget used up and the model still wants tools: one last plain-text attempt.
        val raw = engine.generate(system, "$transcript${CoachPrompts.FINAL_NUDGE}\nCoach:")
        if (ToolCallParser.parse(raw) != null) return null
        val text = CoachSafety.review(raw) ?: return null
        return AgentReply(text, actions.distinct(), engine.kind, toolsUsed = used)
    }

    /** Buttons that always help for some messages, even if the model forgot to call the tool. */
    private fun intentAction(userText: String): CoachAction? = when (IntentDetector.detect(userText).primary) {
        CoachIntent.CRAVING_NOW -> CoachAction.SOS
        CoachIntent.SLIPPED -> CoachAction.LOG_SLIP
        CoachIntent.MEDICAL -> CoachAction.RESOURCES
        else -> null
    }

    /** Runs a tool with agent-level guards (e.g. never log a craving the user did not report). */
    suspend fun execute(call: ToolCall, userText: String): ToolResult {
        if (call.name == "log_craving" && !IntentDetector.mentionsBeatingCraving(userText)) {
            return ToolResult("Not logged: only log a craving when the user says they got through one.")
        }
        return toolbox.dispatch(call)
    }
}
