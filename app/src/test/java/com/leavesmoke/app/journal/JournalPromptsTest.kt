package com.leavesmoke.app.journal

import com.leavesmoke.app.feature.journal.JournalPrompts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalPromptsTest {
    @Test fun fixedPromptsResolveById() {
        listOf("daily", "craving", "slip", "milestone", "why").forEach { assertNotNull(JournalPrompts.byId(it)) }
    }

    @Test fun unknownOrBlankIdIsNull() {
        assertEquals(null, JournalPrompts.byId("nope"))
        assertEquals(null, JournalPrompts.byId(""))
        assertEquals(null, JournalPrompts.byId(null))
    }

    @Test fun milestoneDaysGetTheirOwnPrompt() {
        assertEquals("day_0", JournalPrompts.promptForDay(0).id)
        assertEquals("day_1", JournalPrompts.promptForDay(1).id)
        assertEquals("day_3", JournalPrompts.promptForDay(3).id)
        assertEquals("week_1", JournalPrompts.promptForDay(7).id)
        assertEquals("month_1", JournalPrompts.promptForDay(30).id)
        assertEquals("year_1", JournalPrompts.promptForDay(365).id)
        assertEquals("year_1", JournalPrompts.promptForDay(730).id)
    }

    @Test fun beforeQuitDateGivesPreparationPrompt() {
        assertEquals("prepare", JournalPrompts.promptForDay(-3).id)
    }

    @Test fun otherDaysRotateThroughEvergreenAndAreDeterministic() {
        val ids = (8L..20L).filter { d -> JournalPrompts.dayPrompts.none { it.first.toLong() == d } }
            .map { JournalPrompts.promptForDay(it).id }
        assertTrue(ids.all { id -> JournalPrompts.evergreen.any { it.id == id } })
        assertTrue(ids.toSet().size > 1)
        assertEquals(JournalPrompts.promptForDay(500), JournalPrompts.promptForDay(500))
    }

    @Test fun aboutTwentyDayPromptsWithUniqueIds() {
        assertTrue(JournalPrompts.dayPrompts.size in 15..25)
        val ids = JournalPrompts.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        JournalPrompts.all.forEach { assertTrue("no em dash in ${it.id}", !it.text.contains('—')) }
    }
}
