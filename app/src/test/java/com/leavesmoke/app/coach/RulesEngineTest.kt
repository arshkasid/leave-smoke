package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.rules.CoachIntent
import com.leavesmoke.app.coach.rules.RulesEngine
import com.leavesmoke.app.data.db.Craving
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesEngineTest {
    private fun rules(data: FakeData = FakeData(), sched: FakeScheduler = FakeScheduler()) = RulesEngine(toolbox(data, sched))

    @Test fun cravingNowOffersExercise() = runTest {
        val r = rules().reply("I'm craving right now", seed = 0)
        assertEquals(CoachIntent.CRAVING_NOW, r.intent)
        assertEquals(CoachAction.SOS, r.actions.first())
        assertTrue(r.text, r.text.contains("10 days") || r.text.contains("my kids"))
    }

    @Test fun cravingWithCoffeeGetsTip() = runTest {
        val r = rules().reply("I'm craving a cigarette with my coffee", seed = 1)
        assertTrue(r.text, r.text.contains("Coffee is a strong cue"))
    }

    @Test fun beatenCravingIsLogged() = runTest {
        val data = FakeData()
        val r = rules(data).reply("I got through a really strong craving after coffee")
        assertEquals(CoachIntent.CRAVING_BEATEN, r.intent)
        val c = data.cravings.single()
        assertEquals(Craving.OUTCOME_RESISTED, c.outcome)
        assertEquals("coffee", c.trigger)
        assertEquals(4, c.intensity)
    }

    @Test fun smokeFreeDayIsCelebratedButNotLogged() = runTest {
        val data = FakeData()
        val r = rules(data).reply("I didn't smoke today")
        assertEquals(CoachIntent.CRAVING_BEATEN, r.intent)
        assertTrue(data.cravings.isEmpty())
    }

    @Test fun slipIsKindAndOffersLogging() = runTest {
        val r = rules().reply("I slipped and had a cigarette")
        assertTrue(r.actions.contains(CoachAction.LOG_SLIP))
        assertFalse(r.text.lowercase().contains("fail"))
        assertTrue(r.text.contains("100"))
    }

    @Test fun statsAndMoneyUseNumbers() = runTest {
        val s = rules().reply("How am I doing?")
        assertTrue(s.text, s.text.contains("10 days") && s.text.contains("100 cigarettes"))
        val m = rules().reply("how much money have I saved")
        assertTrue(m.text, m.text.contains("1,000") && m.text.contains("3,000") && m.text.contains("36,500"))
    }

    @Test fun noQuitDateHandled() = runTest {
        val data = FakeData().apply { prefs = prefs.copy(quitDateMillis = 0) }
        assertTrue(rules(data).reply("How am I doing?").text.contains("set your quit date"))
    }

    @Test fun futureQuitDateHandled() = runTest {
        val data = FakeData().apply { prefs = prefs.copy(quitDateMillis = NOW + 3 * DAY) }
        assertTrue(rules(data).reply("How am I doing?").text.contains("in 3 days"))
    }

    @Test fun patternsSummary() = runTest {
        val data = FakeData(cravings = mutableListOf(craving(2, "coffee"), craving(26, "coffee"), craving(5, "stress", Craving.OUTCOME_SLIPPED)))
        val r = rules(data).reply("What are my triggers?")
        assertTrue(r.text, r.text.contains("3 cravings") && r.text.contains("got through 2") && r.text.contains("coffee / tea"))
    }

    @Test fun checkinSchedules() = runTest {
        val sched = FakeScheduler()
        val r = rules(sched = sched).reply("Can you check on me in 45 minutes?")
        assertEquals(listOf(45), sched.scheduled)
        assertTrue(r.text.contains("45 minutes"))
    }

    @Test fun medicalPointsToProfessionals() = runTest {
        val r = rules().reply("What dose of nicotine gum should I take?")
        assertEquals(CoachIntent.MEDICAL, r.intent)
        assertTrue(r.text.contains("doctor or pharmacist"))
        assertTrue(r.actions.contains(CoachAction.RESOURCES))
    }

    @Test fun greetingUsesFirstName() = runTest {
        assertTrue(rules().reply("hi").text.startsWith("Hi Sam!"))
    }

    @Test fun repliesNeverContainEmDashes() = runTest {
        val inputs = listOf(
            "I'm craving right now", "I slipped", "how am I doing", "money", "my lungs", "why bother", "stressed",
            "can't sleep", "bored", "beer", "coffee", "weight gain", "headache", "hello", "thanks", "xyz",
        )
        for (seed in 0..2) for (i in inputs) {
            val t = rules().reply(i, seed).text
            assertFalse(t, t.contains("—"))
            assertTrue(t.isNotBlank())
        }
    }
}
