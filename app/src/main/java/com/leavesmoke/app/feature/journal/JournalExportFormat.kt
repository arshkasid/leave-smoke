package com.leavesmoke.app.feature.journal

import com.leavesmoke.app.data.db.JournalEntry
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pure formatting for journal exports (plain text and the line model used for the PDF). */
object JournalExportFormat {

    enum class Style { TITLE, SUBTITLE, HEADING, META, BODY, SPACER, RULE }

    data class Line(val text: String, val style: Style)

    private val dateTimeFmt = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy, HH:mm", Locale.getDefault())
    private val dateFmt = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.getDefault())

    fun formatDateTime(millis: Long, zone: ZoneId): String = dateTimeFmt.format(Instant.ofEpochMilli(millis).atZone(zone))

    fun moodText(mood: Int): String = "Mood: ${Moods.label(mood)} (${mood.coerceIn(1, 5)}/5)"

    fun cravingText(level: Int?): String? = level?.let { "Craving level: ${it.coerceIn(0, 5)}/5" }

    fun tagsText(tags: List<String>): String? =
        if (tags.isEmpty()) null else "Tags: " + tags.joinToString(", ") { tagLabel(it) }

    fun tagLabel(tag: String): String = tag.replace('_', ' ').replaceFirstChar { it.titlecase(Locale.getDefault()) }

    /** Meta lines for one entry (mood, craving, tags, prompt, attachments, links). */
    fun metaLines(e: JournalEntry): List<String> = buildList {
        add(moodText(e.mood) + (cravingText(e.cravingLevel)?.let { "  ·  $it" } ?: ""))
        tagsText(e.tags)?.let { add(it) }
        JournalPrompts.byId(e.promptId)?.let { add("Prompt: ${it.title}") }
        when {
            e.linkedCravingId != null -> add("Written after a craving")
            e.linkedSlipId != null -> add("Written after a slip")
        }
        val attachments = listOfNotNull(
            if (e.photoUri != null) "photo" else null,
            if (e.voiceUri != null) "voice note" else null,
        )
        if (attachments.isNotEmpty()) add("Attached: " + attachments.joinToString(" and ") + " (kept on this phone)")
    }

    /** Logical (unwrapped) lines for the whole export, oldest entry first. */
    fun lines(entries: List<JournalEntry>, zone: ZoneId, now: Long): List<Line> = buildList {
        add(Line("Leave Smoke journal", Style.TITLE))
        val sorted = entries.sortedBy { it.createdAt }
        add(Line("Exported ${dateFmt.format(Instant.ofEpochMilli(now).atZone(zone))}  ·  ${countText(sorted.size)}", Style.SUBTITLE))
        add(Line("", Style.SPACER))
        if (sorted.isEmpty()) {
            add(Line("No journal entries yet.", Style.BODY))
            return@buildList
        }
        sorted.forEachIndexed { i, e ->
            if (i > 0) add(Line("", Style.RULE))
            add(Line(formatDateTime(e.createdAt, zone), Style.HEADING))
            metaLines(e).forEach { add(Line(it, Style.META)) }
            val body = e.text.trim()
            if (body.isNotEmpty()) {
                add(Line("", Style.SPACER))
                body.lines().forEach { add(Line(it.trimEnd(), Style.BODY)) }
            }
            add(Line("", Style.SPACER))
        }
    }

    fun countText(n: Int): String = if (n == 1) "1 entry" else "$n entries"

    /** Plain text export. */
    fun toText(entries: List<JournalEntry>, zone: ZoneId, now: Long): String = buildString {
        for (line in lines(entries, zone, now)) {
            when (line.style) {
                Style.TITLE -> { appendLine(line.text.uppercase(Locale.getDefault())) }
                Style.RULE -> { appendLine("----------------------------------------"); appendLine() }
                Style.SPACER -> appendLine()
                else -> appendLine(line.text)
            }
        }
    }.trimEnd() + "\n"

    /**
     * Word-wraps [text] so that every line measures at most [maxWidth] according to [measure].
     * Words longer than a line are broken by characters. An empty input gives one empty line.
     */
    fun wrap(text: String, maxWidth: Float, measure: (String) -> Float): List<String> {
        if (text.isEmpty()) return listOf("")
        val out = ArrayList<String>()
        var current = StringBuilder()
        fun flush() { out.add(current.toString()); current = StringBuilder() }
        for (word in text.split(' ')) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (measure(candidate) <= maxWidth) {
                current = StringBuilder(candidate)
                continue
            }
            if (current.isNotEmpty()) flush()
            if (measure(word) <= maxWidth) {
                current.append(word)
            } else {
                // Break a very long word into pieces that fit.
                var piece = StringBuilder()
                for (ch in word) {
                    if (piece.isNotEmpty() && measure(piece.toString() + ch) > maxWidth) {
                        out.add(piece.toString()); piece = StringBuilder()
                    }
                    piece.append(ch)
                }
                current = piece
            }
        }
        flush()
        return out
    }

    /**
     * Splits items with the given heights into pages of at most [pageHeight]. Returns the index ranges
     * for each page. An item taller than a page gets a page of its own.
     */
    fun paginate(heights: List<Float>, pageHeight: Float): List<IntRange> {
        if (heights.isEmpty()) return listOf(IntRange.EMPTY)
        val pages = ArrayList<IntRange>()
        var start = 0
        var used = 0f
        heights.forEachIndexed { i, h ->
            if (i > start && used + h > pageHeight) {
                pages.add(start until i)
                start = i
                used = 0f
            }
            used += h
        }
        pages.add(start until heights.size)
        return pages
    }

    fun fileStamp(now: Long, zone: ZoneId): String =
        DateTimeFormatter.ofPattern("yyyy-MM-dd").format(Instant.ofEpochMilli(now).atZone(zone))
}
