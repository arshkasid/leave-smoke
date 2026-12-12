package com.leavesmoke.app.journal

import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.feature.journal.JournalExportFormat
import com.leavesmoke.app.feature.journal.JournalExportFormat.Style
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class JournalExportFormatTest {
    private val zone = ZoneId.of("UTC")
    private fun ms(d: LocalDateTime) = d.atZone(zone).toInstant().toEpochMilli()
    private val now = ms(LocalDateTime.of(2026, 12, 12, 10, 0))

    private val e1 = JournalEntry(
        id = 1, createdAt = ms(LocalDateTime.of(2026, 12, 1, 21, 5)), mood = 4, cravingLevel = 2,
        text = "Good day.\nWalked instead.", tags = listOf("work", "win"), promptId = "daily",
        photoUri = "file:///data/x.jpg", linkedCravingId = 7,
    )
    private val e2 = JournalEntry(id = 2, createdAt = ms(LocalDateTime.of(2026, 11, 30, 8, 0)), mood = 1, text = "")

    @Test fun textExportContainsEntriesOldestFirst() {
        val txt = JournalExportFormat.toText(listOf(e1, e2), zone, now)
        assertTrue(txt.startsWith("LEAVE SMOKE JOURNAL"))
        assertTrue(txt.contains("2 entries"))
        assertTrue(txt.contains("Mood: Good (4/5)  ·  Craving level: 2/5"))
        assertTrue(txt.contains("Tags: Work, Win"))
        assertTrue(txt.contains("Prompt: Evening check-in"))
        assertTrue(txt.contains("Written after a craving"))
        assertTrue(txt.contains("Attached: photo (kept on this phone)"))
        assertTrue(txt.contains("Walked instead."))
        assertTrue(txt.indexOf("Mood: Very low") < txt.indexOf("Mood: Good"))
        assertFalse(txt.contains("file:///"))
        assertTrue(txt.endsWith("\n"))
    }

    @Test fun emptyExport() {
        val lines = JournalExportFormat.lines(emptyList(), zone, now)
        assertEquals(Style.TITLE, lines.first().style)
        assertTrue(lines.any { it.text == "No journal entries yet." })
        assertTrue(JournalExportFormat.toText(emptyList(), zone, now).contains("0 entries"))
    }

    @Test fun linesSeparateEntriesWithRules() {
        val lines = JournalExportFormat.lines(listOf(e1, e2), zone, now)
        assertEquals(1, lines.count { it.style == Style.RULE })
        assertEquals(2, lines.count { it.style == Style.HEADING })
        assertEquals(2, lines.count { it.style == Style.BODY })
    }

    private val charWidth: (String) -> Float = { it.length.toFloat() }

    @Test fun wrapBreaksOnWords() {
        assertEquals(listOf("the quick", "brown fox"), JournalExportFormat.wrap("the quick brown fox", 10f, charWidth))
        assertEquals(listOf(""), JournalExportFormat.wrap("", 10f, charWidth))
        JournalExportFormat.wrap("a b c d e f g h i j k l m n o", 5f, charWidth).forEach { assertTrue(it.length <= 5) }
    }

    @Test fun wrapSplitsLongWords() {
        val out = JournalExportFormat.wrap("abcdefghijkl xy", 5f, charWidth)
        assertEquals(listOf("abcde", "fghij", "kl xy"), out)
    }

    @Test fun paginateFillsPages() {
        val pages = JournalExportFormat.paginate(List(10) { 10f }, 35f)
        assertEquals(listOf(0..2, 3..5, 6..8, 9..9), pages)
        assertEquals(1, JournalExportFormat.paginate(listOf(100f), 35f).size)
        assertEquals(listOf(0..0, 1..1), JournalExportFormat.paginate(listOf(100f, 5f), 35f))
    }

    @Test fun fileStamp() {
        assertEquals("2026-12-12", JournalExportFormat.fileStamp(now, zone))
    }
}
