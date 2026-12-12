package com.leavesmoke.app.coach.agent

import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.domain.HealthMilestone
import com.leavesmoke.app.domain.HealthMilestones
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.domain.Triggers
import kotlinx.coroutines.CancellationException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.roundToInt

/** Read/write access to the user's data, kept small so tools can be unit tested with fakes. */
interface CoachDataSource {
    suspend fun prefs(): UserPrefs
    suspend fun slips(): List<Slip>
    suspend fun cravingsSince(from: Long): List<Craving>
    suspend fun journalBetween(from: Long, to: Long): List<JournalEntry>
    /** [ftsQuery] is already sanitized FTS4 MATCH syntax. */
    suspend fun searchJournal(ftsQuery: String): List<JournalEntry>
    suspend fun insertCraving(craving: Craving): Long
}

/** Schedules a one-time coach check-in notification. Returns false if notifications are blocked. */
interface CheckinScheduler {
    suspend fun schedule(minutes: Int, message: String): Boolean
}

/** Result of running a tool: text for the model plus an optional button for the UI. */
data class ToolResult(val text: String, val action: CoachAction? = null)

data class StatsInfo(
    val hasQuitDate: Boolean,
    /** False when the quit date is still in the future. */
    val started: Boolean,
    val millisUntilStart: Long,
    val stats: QuitStats,
    val slipsSinceQuit: Int,
) {
    val streakText: String get() = humanDuration(stats.currentStreakMillis)
    val totalText: String get() = humanDuration(stats.elapsedMillis)
    val money: String get() = stats.formatMoney()
    val cigarettesAvoided: Long get() = stats.cigarettesAvoided
}

data class MilestoneInfo(
    val next: HealthMilestone?,
    val minutesUntilNext: Long,
    val lastReached: HealthMilestone?,
    val reachedCount: Int,
)

data class TriggerCount(val id: String, val label: String, val count: Int)

data class CravingPatterns(
    val days: Int,
    val total: Int,
    val resisted: Int,
    val slipped: Int,
    val averageIntensity: Double?,
    val topTriggers: List<TriggerCount>,
    /** 0..23, or null without data. */
    val riskiestHour: Int?,
) {
    val resistRatePercent: Int get() = if (total == 0) 0 else (resisted * 100.0 / total).roundToInt()
}

data class JournalSnippet(val date: String, val snippet: String)

data class CheckinResult(val minutes: Int, val notificationsEnabled: Boolean)

/**
 * The coach's tools. Used by the LLM agent through [dispatch] (JSON calls) and by the rules
 * engine directly through the typed functions, so both behave the same.
 */
class CoachToolbox(
    private val data: CoachDataSource,
    private val scheduler: CheckinScheduler,
    private val now: () -> Long = System::currentTimeMillis,
    private val zone: TimeZone = TimeZone.getDefault(),
) {
    suspend fun prefs(): UserPrefs = data.prefs()

    suspend fun stats(): StatsInfo {
        val prefs = data.prefs()
        val slips = data.slips()
        val t = now()
        val stats = QuitStats.compute(prefs, slips, t)
        val has = prefs.quitDateMillis > 0
        val started = has && t >= prefs.quitDateMillis
        return StatsInfo(
            hasQuitDate = has,
            started = started,
            millisUntilStart = if (has && !started) prefs.quitDateMillis - t else 0,
            stats = stats,
            slipsSinceQuit = stats.cigarettesSmokedSinceQuit,
        )
    }

    suspend fun nextMilestone(): MilestoneInfo {
        val prefs = data.prefs()
        val elapsedMin = if (prefs.quitDateMillis > 0) ((now() - prefs.quitDateMillis) / 60_000).coerceAtLeast(0) else 0
        val next = HealthMilestones.next(elapsedMin)
        val reached = HealthMilestones.reached(elapsedMin)
        return MilestoneInfo(
            next = next,
            minutesUntilNext = next?.let { it.offsetMinutes - elapsedMin } ?: 0,
            lastReached = reached.lastOrNull(),
            reachedCount = reached.size,
        )
    }

    suspend fun reason(): String? = data.prefs().reason.trim().takeIf { it.isNotEmpty() }

    suspend fun cravingPatterns(days: Int = 14): CravingPatterns {
        val from = now() - days * DAY
        val cravings = data.cravingsSince(from).filter { it.timestamp >= from }
        return analyzeCravings(cravings, days, zone)
    }

    suspend fun searchJournal(query: String): List<JournalSnippet> {
        val terms = ftsTerms(query)
        val fts = sanitizeFtsQuery(query) ?: return emptyList()
        val entries = try {
            data.searchJournal(fts)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            emptyList()
        }
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault()).apply { timeZone = zone }
        return entries.filter { it.text.isNotBlank() }.take(MAX_SNIPPETS).map {
            JournalSnippet(fmt.format(Date(it.createdAt)), snippet(it.text, terms))
        }
    }

    /** Logs a craving the user got through. Only RESISTED cravings are ever logged by the coach. */
    suspend fun logResistedCraving(intensity: Int?, trigger: String?): Long = data.insertCraving(
        Craving(
            timestamp = now(),
            intensity = (intensity ?: 3).coerceIn(1, 5),
            trigger = normalizeTrigger(trigger),
            outcome = Craving.OUTCOME_RESISTED,
            exercise = "coach",
            note = "Logged from a coach chat",
        )
    )

    suspend fun scheduleCheckin(minutes: Int?): CheckinResult {
        val m = (minutes ?: DEFAULT_CHECKIN_MINUTES).coerceIn(MIN_CHECKIN_MINUTES, MAX_CHECKIN_MINUTES)
        val ok = scheduler.schedule(m, CHECKIN_MESSAGE)
        return CheckinResult(m, ok)
    }

    /** Executes a JSON tool call from the model. Never throws (except cancellation). */
    suspend fun dispatch(call: ToolCall): ToolResult = try {
        when (call.name) {
            "get_stats" -> ToolResult(describeStats(stats()))
            "get_next_milestone" -> ToolResult(describeMilestone(nextMilestone()))
            "get_reason" -> ToolResult(reason()?.let { "The user's reason for quitting: \"$it\"" }
                ?: "The user has not written a reason yet. They can add one in Settings.")
            "get_craving_patterns" -> ToolResult(describePatterns(cravingPatterns(call.int("days")?.coerceIn(1, 60) ?: 14)))
            "search_journal" -> {
                val q = call.string("query") ?: call.string("q") ?: call.string("text") ?: ""
                val found = searchJournal(q)
                ToolResult(
                    if (found.isEmpty()) "No journal entries matched \"$q\"."
                    else found.joinToString("\n") { "${it.date}: \"${it.snippet}\"" }
                )
            }
            "log_craving" -> {
                val trigger = normalizeTrigger(call.string("trigger"))
                logResistedCraving(call.int("intensity"), trigger)
                ToolResult("Logged a resisted craving (trigger: ${Triggers.byId(trigger).label}). Congratulate the user.")
            }
            "start_exercise" -> ToolResult("A button to start a calming exercise is now shown under your reply.", CoachAction.SOS)
            "open_journal" -> ToolResult("A button to write in the journal is now shown under your reply.", CoachAction.JOURNAL)
            "schedule_checkin" -> {
                val r = scheduleCheckin(call.int("minutes"))
                ToolResult(
                    if (r.notificationsEnabled) "Check-in scheduled in ${humanMinutes(r.minutes)}."
                    else "Check-in scheduled in ${humanMinutes(r.minutes)}, but notifications are turned off for this app, so tell the user to allow them."
                )
            }
            else -> ToolResult("There is no tool called \"${call.name}\". Answer the user without it.")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        ToolResult("That tool is not working right now. Answer the user without it.")
    }

    companion object {
        const val DAY = 24L * 60 * 60 * 1000
        const val MAX_SNIPPETS = 3
        const val DEFAULT_CHECKIN_MINUTES = 30
        const val MIN_CHECKIN_MINUTES = 5
        const val MAX_CHECKIN_MINUTES = 24 * 60
        const val CHECKIN_MESSAGE = "Checking in like you asked. How are you doing? Tap to chat."

        val TOOL_NAMES = listOf(
            "get_stats", "get_next_milestone", "get_reason", "get_craving_patterns", "search_journal",
            "log_craving", "start_exercise", "open_journal", "schedule_checkin",
        )

        private val STOP_WORDS = setOf(
            "the", "a", "an", "and", "or", "not", "near", "i", "me", "my", "about", "what", "did", "do", "does",
            "write", "wrote", "written", "journal", "entries", "entry", "find", "search", "when", "how", "was",
            "were", "is", "are", "to", "of", "in", "on", "for", "with", "that", "this", "it", "any", "show",
            "notes", "note", "past", "ever", "have", "has", "had", "you", "your", "can", "could", "look", "up",
            "anything", "something", "things", "from", "at", "be", "been", "say", "said",
        )

        /** Search terms from a user query: letters/digits only, no FTS operators. */
        fun ftsTerms(query: String): List<String> =
            Regex("[\\p{L}\\p{N}]+").findAll(query.lowercase()).map { it.value }
                .filter { it.length >= 2 && it !in STOP_WORDS }
                .distinct().take(5).toList()

        /** Safe FTS4 MATCH expression (prefix terms joined with OR), or null if nothing to search. */
        fun sanitizeFtsQuery(query: String): String? {
            val terms = ftsTerms(query)
            return if (terms.isEmpty()) null else terms.joinToString(" OR ") { "$it*" }
        }

        /** A short excerpt around the first matching term. */
        fun snippet(text: String, terms: List<String>, maxLen: Int = 140): String {
            val flat = text.replace(Regex("\\s+"), " ").trim()
            if (flat.length <= maxLen) return flat
            val lower = flat.lowercase()
            val idx = terms.map { lower.indexOf(it) }.filter { it >= 0 }.minOrNull() ?: 0
            var start = (idx - 50).coerceAtLeast(0)
            if (start > 0) {
                val space = flat.indexOf(' ', start)
                if (space in start until idx) start = space + 1
            }
            var end = (start + maxLen).coerceAtMost(flat.length)
            if (end < flat.length) {
                val space = flat.lastIndexOf(' ', end)
                if (space > start + maxLen / 2) end = space
            }
            return buildString {
                if (start > 0) append("…")
                append(flat.substring(start, end).trim())
                if (end < flat.length) append("…")
            }
        }

        private val TRIGGER_KEYWORDS = listOf(
            "stress" to listOf("stress*", "anxious", "anxiety", "pressure", "tense", "deadline", "overwhelm*"),
            "coffee" to listOf("coffee", "tea", "caffeine", "espresso", "latte", "chai"),
            "alcohol" to listOf("alcohol", "drink", "beer", "wine", "bar", "pub", "drunk", "vodka", "whisky", "whiskey"),
            "after_meal" to listOf("meal", "lunch", "dinner", "breakfast", "eating", "ate", "food"),
            "social" to listOf("friend", "smoker", "party", "social", "people", "colleague"),
            "boredom" to listOf("bored", "boredom", "nothing to do"),
            "work_break" to listOf("break", "work"),
            "driving" to listOf("driv*", "car", "commute", "traffic"),
            "waking_up" to listOf("waking", "woke", "wake", "morning"),
            "emotional" to listOf("sad", "angry", "upset", "lonely", "emotional", "cry", "crying", "hurt", "fight", "argument"),
        )

        /** Maps free text ("coffee", "Coffee / tea", "after dinner") to a [Triggers] id. */
        fun normalizeTrigger(raw: String?): String {
            val t = raw?.lowercase()?.trim().orEmpty()
            if (t.isEmpty()) return "other"
            Triggers.all.firstOrNull { it.id == t || it.label.lowercase() == t }?.let { return it.id }
            for ((id, words) in TRIGGER_KEYWORDS) {
                if (words.any { w -> keywordRegex(w).containsMatchIn(t) }) return id
            }
            return "other"
        }

        /** "word*" matches as a prefix, anything else as a whole word (optionally plural). */
        private fun keywordRegex(w: String): Regex =
            if (w.endsWith("*")) Regex("\\b" + Regex.escape(w.dropLast(1)))
            else Regex("\\b" + Regex.escape(w) + "(s|es)?\\b")

        /** Finds a trigger mentioned anywhere in [text], or null. */
        fun triggerMentioned(text: String): String? = normalizeTrigger(text).takeIf { it != "other" }

        fun analyzeCravings(cravings: List<Craving>, days: Int, zone: TimeZone): CravingPatterns {
            val resisted = cravings.count { it.outcome == Craving.OUTCOME_RESISTED }
            val slipped = cravings.count { it.outcome == Craving.OUTCOME_SLIPPED }
            val top = cravings.groupingBy { it.trigger }.eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(3)
                .map { TriggerCount(it.key, Triggers.byId(it.key).label, it.value) }
            val cal = Calendar.getInstance(zone)
            val hour = cravings.groupingBy { c -> cal.timeInMillis = c.timestamp; cal.get(Calendar.HOUR_OF_DAY) }
                .eachCount().entries
                .sortedWith(compareByDescending<Map.Entry<Int, Int>> { it.value }.thenBy { it.key })
                .firstOrNull()?.key
            return CravingPatterns(
                days = days,
                total = cravings.size,
                resisted = resisted,
                slipped = slipped,
                averageIntensity = if (cravings.isEmpty()) null else cravings.map { it.intensity }.average(),
                topTriggers = top,
                riskiestHour = hour,
            )
        }

        fun describeStats(s: StatsInfo): String = when {
            !s.hasQuitDate -> "No quit date is set yet."
            !s.started -> "The quit date is in ${humanDuration(s.millisUntilStart)}. Not started yet."
            else -> "Smoke-free streak: ${s.streakText}. Days since quit date: ${s.stats.days}. " +
                "Cigarettes avoided: ${s.cigarettesAvoided}. Money saved: ${s.money}. " +
                "Cigarettes smoked since quitting: ${s.slipsSinceQuit}."
        }

        fun describeMilestone(m: MilestoneInfo): String {
            val next = m.next ?: return "All health milestones on the timeline are reached."
            val last = m.lastReached?.let { " Last reached: ${it.title} (${it.description})" } ?: ""
            return "Next milestone: ${next.title} in ${humanMinutes(m.minutesUntilNext)}: ${next.description}$last"
        }

        fun describePatterns(p: CravingPatterns): String {
            if (p.total == 0) return "No cravings logged in the last ${p.days} days."
            val triggers = p.topTriggers.joinToString(", ") { "${it.label} (${it.count})" }
            val hour = p.riskiestHour?.let { " Riskiest time: around ${hourLabel(it)}." } ?: ""
            return "Last ${p.days} days: ${p.total} cravings, ${p.resisted} resisted (${p.resistRatePercent}%), " +
                "${p.slipped} slipped. Top triggers: $triggers.$hour"
        }

        fun hourLabel(hour: Int): String {
            val h = ((hour % 24) + 24) % 24
            val h12 = if (h % 12 == 0) 12 else h % 12
            return "$h12 ${if (h < 12) "am" else "pm"}"
        }

        fun humanMinutes(minutes: Long): String = humanDuration(minutes * 60_000)
        fun humanMinutes(minutes: Int): String = humanMinutes(minutes.toLong())
    }
}

/** "45 minutes", "5 hours", "1 day", "12 days". */
fun humanDuration(millis: Long): String {
    val minutes = (millis / 60_000).coerceAtLeast(0)
    return when {
        minutes < 60 -> plural(minutes.coerceAtLeast(1), "minute")
        minutes < 24 * 60 -> plural(minutes / 60, "hour")
        else -> plural(minutes / (24 * 60), "day")
    }
}

private fun plural(n: Long, word: String) = "$n $word${if (n == 1L) "" else "s"}"
