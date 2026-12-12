package com.leavesmoke.app.feature.journal

import com.leavesmoke.app.data.db.JournalEntry
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Mood scale used by journal entries (1..5). */
object Moods {
    val emojis = listOf("😞", "🙁", "😐", "🙂", "😄")
    val labels = listOf("Very low", "Low", "Okay", "Good", "Great")

    fun emoji(mood: Int): String = emojis[mood.coerceIn(1, 5) - 1]
    fun label(mood: Int): String = labels[mood.coerceIn(1, 5) - 1]
}

/** Pure helpers for the journal list: search, filtering, memories and the calendar. */
object JournalLogic {

    private const val MAX_TERMS = 8

    /**
     * Turns free user input into a safe FTS4 MATCH expression made of prefix terms, e.g.
     * `bad day!` -> `bad* day*`. Everything except letters and digits is treated as a separator, so
     * quotes, operators, parentheses and stray `*` or `-` can never produce a syntax error.
     * Returns null when nothing searchable remains.
     */
    fun ftsQuery(input: String): String? {
        val terms = input
            .split(Regex("[^\\p{L}\\p{M}\\p{N}]+"))
            .map { it.lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TERMS)
        if (terms.isEmpty()) return null
        return terms.joinToString(" ") { "$it*" }
    }

    /** Plain-text fallback used if the FTS query fails for any reason. All words must appear. */
    fun matchesPlain(entry: JournalEntry, input: String): Boolean {
        val words = input.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return true
        val haystack = (entry.text + " " + entry.tags.joinToString(" ")).lowercase()
        return words.all { haystack.contains(it.lowercase()) }
    }

    fun dateOf(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /** Applies the tag and day filters (both optional) to a list of entries. */
    fun filter(entries: List<JournalEntry>, tag: String?, day: LocalDate?, zone: ZoneId): List<JournalEntry> =
        entries.filter { e ->
            (tag == null || tag in e.tags) && (day == null || dateOf(e.createdAt, zone) == day)
        }

    /** Average mood per calendar day. */
    fun averageMoodByDay(entries: List<JournalEntry>, zone: ZoneId): Map<LocalDate, Double> =
        entries.groupBy { dateOf(it.createdAt, zone) }.mapValues { (_, list) -> list.map { it.mood }.average() }

    /**
     * Cells for a month grid starting on [firstDayOfWeek]. Leading cells before the 1st are null, and the
     * list is padded with nulls to a multiple of 7.
     */
    fun monthGrid(month: YearMonth, firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): List<LocalDate?> {
        val first = month.atDay(1)
        val lead = (first.dayOfWeek.value - firstDayOfWeek.value + 7) % 7
        val cells = ArrayList<LocalDate?>()
        repeat(lead) { cells.add(null) }
        for (d in 1..month.lengthOfMonth()) cells.add(month.atDay(d))
        while (cells.size % 7 != 0) cells.add(null)
        return cells
    }

    /** Weekday order for the calendar header. */
    fun weekDays(firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY): List<DayOfWeek> =
        (0 until 7).map { firstDayOfWeek.plus(it.toLong()) }

    data class Memory(val entry: JournalEntry, val daysAgo: Long) {
        val headline: String
            get() = when (daysAgo) {
                in 360L..370L -> "A year ago today you wrote"
                in 85L..95L -> "About 3 months ago you wrote"
                in 28L..32L -> "$daysAgo days ago you wrote"
                in 6L..8L -> "A week ago you wrote"
                else -> "$daysAgo days ago you wrote"
            }
    }

    /** Anniversaries checked for memories, with the tolerance in days either side. */
    private val memoryTargets = listOf(365L to 2L, 90L to 2L, 30L to 1L, 7L to 0L)

    /**
     * Finds an entry written about 7, 30, 90 or 365 days ago (longest anniversary first). Entries with
     * some text are preferred. Returns null if there is none.
     */
    fun findMemory(entries: List<JournalEntry>, today: LocalDate, zone: ZoneId): Memory? {
        for ((target, tolerance) in memoryTargets) {
            val candidates = entries.mapNotNull { e ->
                val days = ChronoUnit.DAYS.between(dateOf(e.createdAt, zone), today)
                if (kotlin.math.abs(days - target) <= tolerance) e to days else null
            }
            val best = candidates
                .sortedWith(compareBy<Pair<JournalEntry, Long>>({ kotlin.math.abs(it.second - target) }, { if (it.first.text.isBlank()) 1 else 0 }))
                .firstOrNull()
            if (best != null) return Memory(best.first, best.second)
        }
        return null
    }

    /** Short single-line preview of an entry's text. */
    fun preview(text: String, maxChars: Int = 160): String {
        val flat = text.trim().replace(Regex("\\s+"), " ")
        return if (flat.length <= maxChars) flat else flat.take(maxChars - 1).trimEnd() + "…"
    }

    /** Whole days since the quit date (negative if it is still ahead, 0 if not set). */
    fun daysSinceQuit(quitDateMillis: Long, today: LocalDate, zone: ZoneId): Long {
        if (quitDateMillis <= 0L) return 0
        return ChronoUnit.DAYS.between(dateOf(quitDateMillis, zone), today)
    }
}
