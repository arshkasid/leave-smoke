package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.agent.CoachAgent
import com.leavesmoke.app.coach.agent.CoachSafety
import com.leavesmoke.app.coach.engine.CoachEngineException
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.rules.RulesEngine
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoachAgentTest {
    private fun agent(data: FakeData = FakeData()): CoachAgent {
        val tb = toolbox(data)
        return CoachAgent(tb, RulesEngine(tb))
    }

    @Test fun toolCallThenFinalAnswer() = runTest {
        val engine = ScriptedEngine(
            """{"tool":"get_stats","args":{}}""",
            "Coach: You're 10 days in and have saved real money. Keep going!",
        )
        val r = agent().respond("How am I doing?", emptyList(), engine)
        assertEquals("You're 10 days in and have saved real money. Keep going!", r.text)
        assertEquals(listOf("get_stats"), r.toolsUsed)
        assertEquals(EngineKind.LOCAL_MODEL, r.engine)
        assertTrue(engine.prompts[1].contains("Tool result (get_stats): Smoke-free streak: 10 days"))
    }

    @Test fun actionToolsBecomeButtons() = runTest {
        val engine = ScriptedEngine(
            """```json
            {"tool":"start_exercise","args":{}}
            ```""",
            "Let's breathe through this together. Tap the button below.",
        )
        val r = agent().respond("I'm craving right now", emptyList(), engine)
        assertEquals(listOf(CoachAction.SOS), r.actions)
    }

    @Test fun stopsAfterMaxToolCalls() = runTest {
        val tool = """{"tool":"get_reason","args":{}}"""
        val engine = ScriptedEngine(tool, """{"tool":"get_stats"}""", """{"tool":"get_next_milestone"}""", tool, "Final words here.")
        val r = agent().respond("Why am I doing this?", emptyList(), engine)
        assertEquals(3, r.toolsUsed.size)
        assertEquals("Final words here.", r.text)
        assertEquals(5, engine.prompts.size)
        assertTrue(engine.prompts.last().contains("no JSON"))
    }

    @Test fun fallsBackToRulesWhenModelKeepsCallingTools() = runTest {
        val tool = """{"tool":"get_reason","args":{}}"""
        val engine = ScriptedEngine(tool, tool, tool, tool, tool)
        val r = agent().respond("How am I doing?", emptyList(), engine)
        assertTrue(r.usedFallback)
        assertEquals(EngineKind.RULES, r.engine)
    }

    @Test fun crisisNeverReachesTheModel() = runTest {
        val engine = ScriptedEngine("should not be used")
        val r = agent().respond("I want to end my life", emptyList(), engine)
        assertTrue(r.crisis)
        assertTrue(engine.prompts.isEmpty())
        assertEquals(listOf(CoachAction.RESOURCES), r.actions)
        assertFalse(r.text.contains("emergency number right now"))
    }

    @Test fun medicalEmergencyUrgesEmergencyServices() = runTest {
        val r = agent().respond("I have chest pain and feel dizzy", emptyList(), ScriptedEngine())
        assertTrue(r.crisis)
        assertTrue(r.text.contains("emergency number"))
    }

    @Test fun engineErrorFallsBackToRules() = runTest {
        val engine = ScriptedEngine().apply { throwOnGenerate = CoachEngineException("boom") }
        val r = agent().respond("I slipped", emptyList(), engine)
        assertTrue(r.usedFallback)
        assertEquals(EngineKind.RULES, r.engine)
        assertTrue(r.actions.contains(CoachAction.LOG_SLIP))
    }

    @Test fun unsafeOutputIsReplaced() = runTest {
        val engine = ScriptedEngine("Just use a 21 mg patch and add 4 mg gum every 2 hours.")
        val r = agent().respond("Which patch should I use?", emptyList(), engine)
        assertEquals(CoachSafety.SAFE_FALLBACK, r.text)
    }

    @Test fun logCravingGuardedByUserText() = runTest {
        val data = FakeData()
        val engine = ScriptedEngine("""{"tool":"log_craving","args":{"intensity":3,"trigger":"stress"}}""", "Okay.")
        agent(data).respond("How am I doing?", emptyList(), engine)
        assertTrue(data.cravings.isEmpty())

        val engine2 = ScriptedEngine("""{"tool":"log_craving","args":{"intensity":3,"trigger":"stress"}}""", "Well done!")
        agent(data).respond("I just resisted a craving at work", emptyList(), engine2)
        assertEquals(1, data.cravings.size)
    }

    @Test fun distressAddsResources() = runTest {
        val r = agent().respond("I feel hopeless today", emptyList(), ScriptedEngine("I'm here with you."))
        assertEquals(CoachAction.RESOURCES, r.actions.first())
        val rules = agent().respond("I feel hopeless today", emptyList(), null)
        assertTrue(rules.actions.contains(CoachAction.RESOURCES))
    }

    @Test fun historyIsIncludedInPrompt() = runTest {
        val engine = ScriptedEngine("Sure thing.")
        agent().respond("And now?", listOf("user" to "Hi", "assistant" to "Hello!"), engine)
        assertTrue(engine.prompts.single().startsWith("User: Hi\nCoach: Hello!\nUser: And now?\nCoach:"))
    }

    @Test fun rulesEngineUsedWhenNoModel() = runTest {
        val r = agent().respond("How much money have I saved?", emptyList(), null)
        assertEquals(EngineKind.RULES, r.engine)
        assertFalse(r.usedFallback)
        assertTrue(r.text, r.text.contains("1,000"))
    }
}
