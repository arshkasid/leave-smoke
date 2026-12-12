package com.leavesmoke.app.cravings

import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.feature.insights.InsightRange
import com.leavesmoke.app.feature.insights.InsightsCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class InsightsCalculatorTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private val now = at(2026, 3, 15, 12, 0)

    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0): Long =
        LocalDateTime.of(y, m, d, h, min).atZone(zone).toInstant().toEpochMilli()

    private var nextId = 1L
    private fun craving(
        ts: Long,
        intensity: Int = 3,
        trigger: String = "stress",
        outcome: String = Craving.OUTCOME_RESISTED,
    ) = Craving(id = nextId++, timestamp = ts, intensity = intensity, trigger = trigger, outcome = outcome)

    private fun journal(ts: Long, mood: Int) = JournalEntry(id = nextId++, createdAt = ts, mood = mood, text = "x")

    @Test fun filter_week_includesStartOfFirstDay_excludesOlderAndFuture() {
        val list = listOf(
            craving(at(2026, 3, 9, 0, 0)), // first day of 7-day range (9..15)
            craving(at(2026, 3, 8, 23, 59)), // too old
            craving(at(2026, 3, 15, 11, 0)),
            craving(at(2026, 3, 15, 13, 0)), // after now
        )
        val out = InsightsCalculator.filter(list, InsightRange.WEEK, now, zone)
        assertEquals(2, out.size)
    }

    @Test fun filter_all_keepsEverythingUpToNow() {
        val list = listOf(craving(at(2020, 1, 1, 1)), craving(at(2026, 3, 15, 13)))
        assertEquals(1, InsightsCalculator.filter(list, InsightRange.ALL, now, zone).size)
    }

    @Test fun perDay_week_hasSevenContinuousDaysWithStackedCounts() {
        val list = listOf(
            craving(at(2026, 3, 10, 9)),
            craving(at(2026, 3, 10, 10), outcome = Craving.OUTCOME_SLIPPED),
            craving(at(2026, 3, 15, 8)),
        )
        val days = InsightsCalculator.perDay(list, InsightRange.WEEK, now, zone)
        assertEquals(7, days.size)
        assertEquals(LocalDate.of(2026, 3, 9), days.first().date)
        assertEquals(LocalDate.of(2026, 3, 15), days.last().date)
        val d10 = days.first { it.date == LocalDate.of(2026, 3, 10) }
        assertEquals(1, d10.resisted)
        assertEquals(1, d10.slipped)
        assertEquals(2, d10.total)
        assertEquals(0, days[2].total)
        assertEquals(1, days.last().resisted)
    }

    @Test fun perDay_month_has30Days() {
        assertEquals(30, InsightsCalculator.perDay(emptyList(), InsightRange.MONTH, now, zone).size)
    }

    @Test fun perDay_all_startsAtFirstCraving_andEmptyWhenNoData() {
        assertTrue(InsightsCalculator.perDay(emptyList(), InsightRange.ALL, now, zone).isEmpty())
        val days = InsightsCalculator.perDay(listOf(craving(at(2026, 3, 1, 10))), InsightRange.ALL, now, zone)
        assertEquals(15, days.size)
        assertEquals(LocalDate.of(2026, 3, 1), days.first().date)
    }

    @Test fun perDay_all_isCappedForVeryOldHistory() {
        val days = InsightsCalculator.perDay(listOf(craving(at(2020, 1, 1, 10))), InsightRange.ALL, now, zone)
        assertEquals(InsightsCalculator.MAX_ALL_TIME_DAYS, days.size)
        assertEquals(LocalDate.of(2026, 3, 15), days.last().date)
    }

    @Test fun intensityByDay_averagesPerDay_sortedOldestFirst() {
        val list = listOf(
            craving(at(2026, 3, 14, 9), intensity = 2),
            craving(at(2026, 3, 12, 9), intensity = 5),
            craving(at(2026, 3, 12, 18), intensity = 4),
        )
        val pts = InsightsCalculator.intensityByDay(list, zone)
        assertEquals(2, pts.size)
        assertEquals(LocalDate.of(2026, 3, 12), pts[0].date)
        assertEquals(4.5f, pts[0].value, 0.001f)
        assertEquals(2f, pts[1].value, 0.001f)
    }

    @Test fun byHour_and_riskiestHour() {
        val list = listOf(
            craving(at(2026, 3, 14, 10, 5)),
            craving(at(2026, 3, 13, 10, 55)),
            craving(at(2026, 3, 12, 22, 0)),
        )
        val hours = InsightsCalculator.byHour(list, zone)
        assertEquals(24, hours.size)
        assertEquals(2, hours[10])
        assertEquals(1, hours[22])
        assertEquals(10, InsightsCalculator.riskiestHour(hours))
    }

    @Test fun riskiestHour_tieGoesToEarliest_nullWhenEmpty() {
        val hours = MutableList(24) { 0 }.apply { this[7] = 3; this[20] = 3 }
        assertEquals(7, InsightsCalculator.riskiestHour(hours))
        assertNull(InsightsCalculator.riskiestHour(List(24) { 0 }))
    }

    @Test fun byHour_respectsTimeZone() {
        val kolkata = ZoneId.of("Asia/Kolkata") // UTC+5:30
        val hours = InsightsCalculator.byHour(listOf(craving(at(2026, 3, 14, 4, 30))), kolkata)
        assertEquals(1, hours[10])
    }

    @Test fun topTriggers_rankedByCountThenId_blankBecomesOther() {
        val list = listOf(
            craving(at(2026, 3, 14, 1), trigger = "coffee"),
            craving(at(2026, 3, 14, 2), trigger = "coffee"),
            craving(at(2026, 3, 14, 3), trigger = "stress"),
            craving(at(2026, 3, 14, 4), trigger = "alcohol"),
            craving(at(2026, 3, 14, 5), trigger = ""),
        )
        val top = InsightsCalculator.topTriggers(list)
        assertEquals(listOf("coffee", "alcohol", "other", "stress"), top.map { it.triggerId })
        assertEquals(2, top.first().count)
    }

    @Test fun resistRate() {
        assertNull(InsightsCalculator.resistRate(emptyList()))
        val list = listOf(
            craving(at(2026, 3, 14, 1)),
            craving(at(2026, 3, 14, 2)),
            craving(at(2026, 3, 14, 3)),
            craving(at(2026, 3, 14, 4), outcome = Craving.OUTCOME_SLIPPED),
        )
        assertEquals(0.75f, InsightsCalculator.resistRate(list)!!, 0.0001f)
    }

    @Test fun moodByDay_filtersRangeAndAverages() {
        val entries = listOf(
            journal(at(2026, 3, 14, 9), 2),
            journal(at(2026, 3, 14, 20), 4),
            journal(at(2026, 3, 1, 9), 5), // outside 7 days
            journal(at(2026, 3, 13, 9), 0), // invalid mood ignored
        )
        val pts = InsightsCalculator.moodByDay(entries, InsightRange.WEEK, now, zone)
        assertEquals(1, pts.size)
        assertEquals(3f, pts[0].value, 0.001f)
        assertEquals(2, InsightsCalculator.moodByDay(entries, InsightRange.ALL, now, zone).size)
    }

    @Test fun intensityChange_positiveWhenWeaker() {
        val list = listOf(
            craving(at(2026, 2, 1, 9), intensity = 5),
            craving(at(2026, 2, 3, 9), intensity = 5),
            craving(at(2026, 3, 14, 9), intensity = 3),
            craving(at(2026, 3, 15, 9), intensity = 4),
        )
        // first week avg 5, recent avg 3.5 => 30% less intense
        assertEquals(30, InsightsCalculator.intensityChangeVsFirstWeek(list, now, zone))
    }

    @Test fun intensityChange_nullWithoutEnoughHistory() {
        // Only one week of data: windows overlap
        val recentOnly = listOf(
            craving(at(2026, 3, 12, 9), intensity = 5),
            craving(at(2026, 3, 13, 9), intensity = 2),
            craving(at(2026, 3, 14, 9), intensity = 2),
        )
        assertNull(InsightsCalculator.intensityChangeVsFirstWeek(recentOnly, now, zone))
        // Too few cravings in the recent window
        val sparse = listOf(
            craving(at(2026, 2, 1, 9), intensity = 5),
            craving(at(2026, 2, 2, 9), intensity = 5),
            craving(at(2026, 3, 14, 9), intensity = 1),
        )
        assertNull(InsightsCalculator.intensityChangeVsFirstWeek(sparse, now, zone))
        assertNull(InsightsCalculator.intensityChangeVsFirstWeek(emptyList(), now, zone))
    }

    @Test fun weekOverWeek_counts() {
        val list = listOf(
            craving(at(2026, 3, 9, 0, 0)), // this week (9..15)
            craving(at(2026, 3, 15, 10)),
            craving(at(2026, 3, 8, 23)), // previous week (2..8)
            craving(at(2026, 3, 2, 1)),
            craving(at(2026, 3, 3, 1)),
            craving(at(2026, 3, 1, 23)), // older
        )
        assertEquals(2 to 3, InsightsCalculator.weekOverWeek(list, now, zone))
    }

    @Test fun insightSentences_emptyForNoData() {
        assertTrue(InsightsCalculator.insightSentences(emptyList(), emptyList(), now, zone).isEmpty())
    }

    @Test fun insightSentences_mentionHourTriggerAndIntensity() {
        val list = listOf(
            craving(at(2026, 2, 1, 10), intensity = 5, trigger = "coffee"),
            craving(at(2026, 2, 2, 10), intensity = 5, trigger = "coffee"),
            craving(at(2026, 3, 13, 10), intensity = 3, trigger = "coffee"),
            craving(at(2026, 3, 14, 10, 30), intensity = 4, trigger = "stress"),
            craving(at(2026, 3, 15, 9), intensity = 3, trigger = "coffee", outcome = Craving.OUTCOME_SLIPPED),
        )
        val inRange = InsightsCalculator.filter(list, InsightRange.ALL, now, zone)
        val s = InsightsCalculator.insightSentences(inRange, list, now, zone, Locale.UK)
        assertTrue(s.any { it.contains("Most of your cravings happen around 10:00") })
        assertTrue(s.any { it.startsWith("Coffee / tea is your top trigger") })
        assertTrue(s.any { it.contains("less intense than in your first week") })
        assertTrue(s.any { it.contains("4 of 5 cravings") })
        assertTrue(s.none { it.contains("—") })
    }

    @Test fun insightSentences_allResistedAndSkipsOtherAsTopTrigger() {
        val list = listOf(
            craving(at(2026, 3, 13, 8), trigger = "other"),
            craving(at(2026, 3, 14, 8), trigger = "other"),
            craving(at(2026, 3, 15, 8), trigger = "other"),
        )
        val s = InsightsCalculator.insightSentences(list, list, now, zone)
        assertTrue(s.first().startsWith("You got through all 3 cravings"))
        assertFalse(s.any { it.contains("top trigger") })
    }

    @Test fun insightSentences_noPatternsBelowThreshold() {
        val list = listOf(craving(at(2026, 3, 14, 8)), craving(at(2026, 3, 15, 8)))
        val s = InsightsCalculator.insightSentences(list, list, now, zone)
        assertFalse(s.any { it.contains("Most of your cravings") })
    }

    @Test fun insightSentences_weekOverWeekDrop() {
        val list = listOf(
            craving(at(2026, 3, 3, 8)), craving(at(2026, 3, 4, 8)), craving(at(2026, 3, 5, 8)),
            craving(at(2026, 3, 14, 8)),
        )
        val inRange = InsightsCalculator.filter(list, InsightRange.WEEK, now, zone)
        val s = InsightsCalculator.insightSentences(inRange, list, now, zone)
        assertTrue(s.any { it.contains("1 craving in the last 7 days, down from 3") })
    }

    @Test fun summarize_combinesEverything() {
        val list = listOf(
            craving(at(2026, 3, 14, 10), trigger = "coffee"),
            craving(at(2026, 3, 15, 10), trigger = "coffee", outcome = Craving.OUTCOME_SLIPPED),
            craving(at(2026, 1, 1, 10)),
        )
        val s = InsightsCalculator.summarize(list, listOf(journal(at(2026, 3, 15, 8), 4)), InsightRange.WEEK, now, zone)
        assertEquals(2, s.total)
        assertEquals(1, s.resisted)
        assertEquals(1, s.slipped)
        assertEquals(0.5f, s.resistRate!!, 0.001f)
        assertEquals(10, s.riskiestHour)
        assertEquals("coffee", s.topTriggers.first().triggerId)
        assertEquals(7, s.perDay.size)
        assertEquals(1, s.moodByDay.size)
        assertEquals(at(2026, 3, 15, 10), s.cravings.first().timestamp) // newest first
        assertFalse(s.isEmpty)
    }

    @Test fun summarize_emptyState() {
        val s = InsightsCalculator.summarize(emptyList(), emptyList(), InsightRange.MONTH, now, zone)
        assertTrue(s.isEmpty)
        assertNull(s.resistRate)
        assertNull(s.riskiestHour)
        assertTrue(s.insights.isEmpty())
    }

    @Test fun formatHour_padsToTwoDigits() {
        assertEquals("09:00", InsightsCalculator.formatHour(9))
        assertEquals("23:00", InsightsCalculator.formatHour(23))
    }
}
