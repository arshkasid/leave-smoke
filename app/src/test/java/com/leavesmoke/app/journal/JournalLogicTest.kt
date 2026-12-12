package com.leavesmoke.app.journal

import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.feature.journal.JournalLogic
import com.leavesmoke.app.feature.journal.Moods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId

class JournalLogicTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 12)

    private fun at(date: LocalDate, hour: Int = 20) = date.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
    private fun entry(id: Long, date: LocalDate, mood: Int = 3, text: String = "note $id", tags: List<String> = emptyList()) =
        JournalEntry(id = id, createdAt = at(date), mood = mood, text = text, tags = tags)

    @Test fun ftsQueryBuildsPrefixTerms() {
        assertEquals("bad* day*", JournalLogic.ftsQuery("Bad day!"))
        assertEquals("work*", JournalLogic.ftsQuery("  work  "))
    }

    @Test fun ftsQueryStripsOperatorsAndSyntax() {
        assertEquals("a* or* b*", JournalLogic.ftsQuery("\"a\" OR -b*"))
        assertEquals("or* not*", JournalLogic.ftsQuery("OR NOT ( ) * ^ : '"))
        assertNull(JournalLogic.ftsQuery("*** \"\" ()"))
        assertNull(JournalLogic.ftsQuery(""))
    }

    @Test fun ftsQueryDedupesAndLimitsTerms() {
        assertEquals("x*", JournalLogic.ftsQuery("x X x"))
        val q = JournalLogic.ftsQuery((1..20).joinToString(" ") { "w$it" })!!
        assertEquals(8, q.split(" ").size)
    }

    @Test fun ftsQueryKeepsUnicodeLetters() {
        assertEquals("café* धूम्रपान*", JournalLogic.ftsQuery("café, धूम्रपान"))
    }

    @Test fun plainFallbackMatchesAllWords() {
        val e = entry(1, today, text = "Rough morning at Work", tags = listOf("stress"))
        assertTrue(JournalLogic.matchesPlain(e, "work rough"))
        assertTrue(JournalLogic.matchesPlain(e, "stress"))
        assertFalse(JournalLogic.matchesPlain(e, "work coffee"))
    }

    @Test fun filterByTagAndDay() {
        val list = listOf(entry(1, today, tags = listOf("work")), entry(2, today.minusDays(1), tags = listOf("work")), entry(3, today))
        assertEquals(listOf(1L, 2L), JournalLogic.filter(list, "work", null, zone).map { it.id })
        assertEquals(listOf(1L, 3L), JournalLogic.filter(list, null, today, zone).map { it.id })
        assertEquals(listOf(1L), JournalLogic.filter(list, "work", today, zone).map { it.id })
    }

    @Test fun averageMoodPerDay() {
        val list = listOf(entry(1, today, mood = 2), entry(2, today, mood = 5), entry(3, today.minusDays(2), mood = 4))
        val m = JournalLogic.averageMoodByDay(list, zone)
        assertEquals(3.5, m[today]!!, 0.0001)
        assertEquals(4.0, m[today.minusDays(2)]!!, 0.0001)
        assertNull(m[today.minusDays(1)])
    }

    @Test fun monthGridAlignsToFirstDayOfWeek() {
        // 1 Dec 2026 is a Tuesday.
        val mondayGrid = JournalLogic.monthGrid(YearMonth.of(2026, 12), DayOfWeek.MONDAY)
        assertNull(mondayGrid[0])
        assertEquals(LocalDate.of(2026, 12, 1), mondayGrid[1])
        assertEquals(0, mondayGrid.size % 7)
        assertEquals(31, mondayGrid.count { it != null })
        val sundayGrid = JournalLogic.monthGrid(YearMonth.of(2026, 12), DayOfWeek.SUNDAY)
        assertEquals(LocalDate.of(2026, 12, 1), sundayGrid[2])
        assertEquals(DayOfWeek.SUNDAY, JournalLogic.weekDays(DayOfWeek.SUNDAY).first())
    }

    @Test fun memoryPrefersLongestAnniversary() {
        val list = listOf(entry(1, today.minusDays(7)), entry(2, today.minusDays(30)), entry(3, today.minusDays(365)))
        val m = JournalLogic.findMemory(list, today, zone)!!
        assertEquals(3L, m.entry.id)
        assertEquals("A year ago today you wrote", m.headline)
    }

    @Test fun memoryWithToleranceAndHeadline() {
        val m = JournalLogic.findMemory(listOf(entry(1, today.minusDays(31))), today, zone)!!
        assertEquals(31L, m.daysAgo)
        assertEquals("31 days ago you wrote", m.headline)
        val week = JournalLogic.findMemory(listOf(entry(2, today.minusDays(7))), today, zone)!!
        assertEquals("A week ago you wrote", week.headline)
    }

    @Test fun noMemoryWhenNothingMatches() {
        assertNull(JournalLogic.findMemory(listOf(entry(1, today.minusDays(5)), entry(2, today.minusDays(50))), today, zone))
        assertNull(JournalLogic.findMemory(emptyList(), today, zone))
    }

    @Test fun previewFlattensAndTruncates() {
        assertEquals("a b c", JournalLogic.preview("  a\n\nb   c "))
        val p = JournalLogic.preview("x".repeat(300), 10)
        assertEquals(10, p.length)
        assertTrue(p.endsWith("…"))
    }

    @Test fun daysSinceQuit() {
        assertEquals(0, JournalLogic.daysSinceQuit(0, today, zone))
        assertEquals(10, JournalLogic.daysSinceQuit(at(today.minusDays(10), 23), today, zone))
        assertEquals(-2, JournalLogic.daysSinceQuit(at(today.plusDays(2)), today, zone))
    }

    @Test fun moodsClamp() {
        assertEquals("😞", Moods.emoji(0))
        assertEquals("Great", Moods.label(9))
        assertEquals("Okay", Moods.label(3))
    }
}
