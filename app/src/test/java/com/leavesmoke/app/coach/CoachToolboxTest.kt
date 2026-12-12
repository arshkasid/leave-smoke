package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.agent.CoachToolbox
import com.leavesmoke.app.coach.agent.ToolCall
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class CoachToolboxTest {
    private fun call(name: String, vararg args: Pair<String, Any>) =
        ToolCall(name, JsonObject(args.associate { (k, v) -> k to if (v is Number) JsonPrimitive(v) else JsonPrimitive(v.toString()) }))

    @Test fun statsUseRealNumbers() = runTest {
        val tb = toolbox()
        val r = tb.dispatch(call("get_stats"))
        assertTrue(r.text, r.text.contains("10 days"))
        assertTrue(r.text, r.text.contains("Cigarettes avoided: 100"))
        assertTrue(r.text, r.text.contains("100"))
        assertNull(r.action)
    }

    @Test fun statsWithoutQuitDate() = runTest {
        val data = FakeData().apply { prefs = prefs.copy(quitDateMillis = 0) }
        assertEquals("No quit date is set yet.", toolbox(data).dispatch(call("get_stats")).text)
    }

    @Test fun streakResetsAfterSlip() = runTest {
        val data = FakeData(slips = mutableListOf(Slip(timestamp = NOW - 2 * DAY, trigger = "stress")))
        val s = toolbox(data).stats()
        assertEquals("2 days", s.streakText)
        assertEquals(1, s.slipsSinceQuit)
    }

    @Test fun milestoneAndReason() = runTest {
        val tb = toolbox()
        val m = tb.dispatch(call("get_next_milestone")).text
        assertTrue(m, m.startsWith("Next milestone: 2 weeks in 4 days"))
        assertEquals("The user's reason for quitting: \"my kids\"", tb.dispatch(call("get_reason")).text)
    }

    @Test fun cravingPatterns() = runTest {
        val data = FakeData(cravings = mutableListOf(
            craving(1, "coffee"), craving(25, "coffee"), craving(49, "stress", Craving.OUTCOME_SLIPPED),
            craving(20 * 24, "alcohol"), // older than 14 days, ignored
        ))
        val p = toolbox(data).cravingPatterns()
        assertEquals(3, p.total)
        assertEquals(2, p.resisted)
        assertEquals(67, p.resistRatePercent)
        assertEquals("coffee", p.topTriggers.first().id)
        assertEquals(11, p.riskiestHour) // 11:00 UTC is the most common hour
    }

    @Test fun searchJournalSanitizesAndLimits() = runTest {
        val data = FakeData(journal = (1..5).map {
            JournalEntry(id = it.toLong(), createdAt = NOW - it * DAY, mood = 3, text = "Work was hard today number $it")
        }.toMutableList())
        val tb = toolbox(data)
        val r = tb.dispatch(call("search_journal", "query" to "what did I write about \"work\" OR NEAR* meeting"))
        assertEquals("work* OR meeting*", data.searches.single())
        assertEquals(3, r.text.lines().size)
        assertTrue(tb.searchJournal("the and of").isEmpty())
        assertEquals(1, data.searches.size) // no query sent for stop words only
    }

    @Test fun logCravingInsertsResistedOnly() = runTest {
        val data = FakeData()
        val r = toolbox(data).dispatch(call("log_craving", "intensity" to 9, "trigger" to "Coffee / tea"))
        val c = data.cravings.single()
        assertEquals(Craving.OUTCOME_RESISTED, c.outcome)
        assertEquals(5, c.intensity)
        assertEquals("coffee", c.trigger)
        assertTrue(r.text.contains("Coffee"))
    }

    @Test fun actionTools() = runTest {
        val tb = toolbox()
        assertEquals(CoachAction.SOS, tb.dispatch(call("start_exercise")).action)
        assertEquals(CoachAction.JOURNAL, tb.dispatch(call("open_journal")).action)
        assertEquals("journal/edit?entryId=-1&cravingId=-1&slipId=-1&prompt=craving", CoachAction.JOURNAL.route)
    }

    @Test fun scheduleCheckinClampsAndReportsNotifications() = runTest {
        val sched = FakeScheduler(allowed = false)
        val tb = toolbox(scheduler = sched)
        val r = tb.dispatch(call("schedule_checkin", "minutes" to 1))
        assertEquals(listOf(5), sched.scheduled)
        assertTrue(r.text.contains("notifications are turned off"))
        tb.dispatch(call("schedule_checkin"))
        assertEquals(30, sched.scheduled.last())
        tb.dispatch(call("schedule_checkin", "minutes" to 99999))
        assertEquals(24 * 60, sched.scheduled.last())
    }

    @Test fun unknownToolIsHandled() = runTest {
        assertTrue(toolbox().dispatch(call("launch_rocket")).text.startsWith("There is no tool"))
    }

    @Test fun normalizeTrigger() {
        assertEquals("coffee", CoachToolbox.normalizeTrigger("coffee"))
        assertEquals("after_meal", CoachToolbox.normalizeTrigger("After dinner"))
        assertEquals("stress", CoachToolbox.normalizeTrigger("work stress"))
        assertEquals("driving", CoachToolbox.normalizeTrigger("stuck in traffic while driving"))
        assertEquals("other", CoachToolbox.normalizeTrigger("careful"))
        assertEquals("other", CoachToolbox.normalizeTrigger(null))
    }

    @Test fun snippetAroundMatch() {
        val text = "a".repeat(200) + " the meeting at work was rough " + "b".repeat(200)
        val s = CoachToolbox.snippet(text, listOf("work"))
        assertTrue(s, s.contains("work"))
        assertTrue(s.startsWith("…") && s.endsWith("…"))
        assertTrue(s.length <= 145)
        assertEquals("short text", CoachToolbox.snippet("short   text", listOf("x")))
    }

    @Test fun hourLabels() {
        assertEquals("12 am", CoachToolbox.hourLabel(0))
        assertEquals("12 pm", CoachToolbox.hourLabel(12))
        assertEquals("8 pm", CoachToolbox.hourLabel(20))
    }

    @Test fun analyzeEmpty() {
        val p = CoachToolbox.analyzeCravings(emptyList(), 14, TimeZone.getTimeZone("UTC"))
        assertEquals(0, p.total)
        assertNull(p.riskiestHour)
        assertEquals(0, p.resistRatePercent)
    }
}
