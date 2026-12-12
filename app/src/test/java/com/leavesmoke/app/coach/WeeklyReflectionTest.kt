package com.leavesmoke.app.coach

import com.leavesmoke.app.coach.reflection.WeeklyReflection
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyReflectionTest {
    @Test fun computesTrendsAndTemplate() {
        val cravings = listOf(
            craving(10, "coffee", intensity = 2), craving(30, "coffee", intensity = 2),
            craving(50, "stress", Craving.OUTCOME_SLIPPED, intensity = 3),
            craving(9 * 24, "stress", intensity = 4), craving(10 * 24, "stress", intensity = 4),
        )
        val journal = listOf(
            JournalEntry(createdAt = NOW - DAY, mood = 4, text = "ok", tags = listOf("work", "win")),
            JournalEntry(createdAt = NOW - 2 * DAY, mood = 2, text = "meh", tags = listOf("work")),
        )
        val slips = listOf(Slip(timestamp = NOW - 50 * HOUR, count = 2, trigger = "stress"))
        val d = WeeklyReflection.compute(cravings, slips, journal, NOW, "2 days", "$100")
        assertEquals(3, d.cravings)
        assertEquals(2, d.resisted)
        assertEquals(2, d.cravingsPrevWeek)
        assertEquals(1, d.slipEvents)
        assertEquals(2, d.cigarettesInSlips)
        assertEquals(3.0, d.avgMood!!, 0.001)
        assertEquals(listOf("work", "win"), d.topTags)
        assertEquals("Coffee / tea", d.topTrigger)

        val t = WeeklyReflection.template(d)
        assertTrue(t, t.contains("3 cravings") && t.contains("dropped from 4.0 to 2.3"))
        assertTrue(t, t.contains("1 slip") && t.contains("2 journal entries"))
        assertTrue(t, t.contains("coffee / tea"))
        assertTrue(WeeklyReflection.facts(d).contains("Slips this week: 1 (2 cigarettes)."))
    }

    @Test fun emptyWeek() {
        val d = WeeklyReflection.compute(emptyList(), emptyList(), emptyList(), NOW, "5 days", "$50")
        assertTrue(d.isEmpty)
        assertTrue(WeeklyReflection.template(d).contains("quiet week"))
    }

    @Test fun gatherUsesDataSource() = runTest {
        val data = FakeData(cravings = mutableListOf(craving(3, "alcohol")))
        val d = WeeklyReflection.gather(data, NOW)
        assertEquals(1, d.cravings)
        assertEquals("10 days", d.streak)
    }
}
