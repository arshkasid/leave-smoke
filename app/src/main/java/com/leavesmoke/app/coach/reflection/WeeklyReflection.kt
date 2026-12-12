package com.leavesmoke.app.coach.reflection

import com.leavesmoke.app.coach.agent.CoachDataSource
import com.leavesmoke.app.coach.agent.humanDuration
import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.domain.Triggers
import java.util.Locale

/** Numbers behind the weekly reflection. Pure and unit tested. */
data class WeeklyData(
    val cravings: Int,
    val resisted: Int,
    val cravingsPrevWeek: Int,
    val avgIntensity: Double?,
    val avgIntensityPrevWeek: Double?,
    val slipEvents: Int,
    val cigarettesInSlips: Int,
    val journalEntries: Int,
    val avgMood: Double?,
    val topTags: List<String>,
    val topTrigger: String?,
    val streak: String?,
    val moneySaved: String?,
) {
    val isEmpty: Boolean get() = cravings == 0 && slipEvents == 0 && journalEntries == 0
}

object WeeklyReflection {
    private const val DAY = 24L * 60 * 60 * 1000

    suspend fun gather(data: CoachDataSource, now: Long = System.currentTimeMillis()): WeeklyData {
        val prefs = data.prefs()
        val slips = data.slips()
        val cravings = data.cravingsSince(now - 14 * DAY)
        val journal = data.journalBetween(now - 7 * DAY, now)
        val stats = QuitStats.compute(prefs, slips, now)
        val started = prefs.quitDateMillis in 1..now
        return compute(
            cravings = cravings, slips = slips, journal = journal, now = now,
            streak = if (started) humanDuration(stats.currentStreakMillis) else null,
            money = if (started) stats.formatMoney() else null,
        )
    }

    fun compute(
        cravings: List<Craving>,
        slips: List<Slip>,
        journal: List<JournalEntry>,
        now: Long,
        streak: String?,
        money: String?,
    ): WeeklyData {
        val weekStart = now - 7 * DAY
        val prevStart = now - 14 * DAY
        val thisWeek = cravings.filter { it.timestamp in weekStart..now }
        val prevWeek = cravings.filter { it.timestamp in prevStart until weekStart }
        val weekSlips = slips.filter { it.timestamp in weekStart..now }
        val weekJournal = journal.filter { it.createdAt in weekStart..now }
        val tags = weekJournal.flatMap { it.tags }.groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(3).map { it.key }
        val topTrigger = thisWeek.filter { it.trigger != "other" }.groupingBy { it.trigger }.eachCount()
            .maxByOrNull { it.value }?.key?.let { Triggers.byId(it).label }
        return WeeklyData(
            cravings = thisWeek.size,
            resisted = thisWeek.count { it.outcome == Craving.OUTCOME_RESISTED },
            cravingsPrevWeek = prevWeek.size,
            avgIntensity = thisWeek.takeIf { it.isNotEmpty() }?.map { it.intensity }?.average(),
            avgIntensityPrevWeek = prevWeek.takeIf { it.isNotEmpty() }?.map { it.intensity }?.average(),
            slipEvents = weekSlips.size,
            cigarettesInSlips = weekSlips.sumOf { it.count },
            journalEntries = weekJournal.size,
            avgMood = weekJournal.takeIf { it.isNotEmpty() }?.map { it.mood }?.average(),
            topTags = tags,
            topTrigger = topTrigger,
            streak = streak,
            moneySaved = money,
        )
    }

    private fun one(d: Double) = String.format(Locale.US, "%.1f", d)

    /** Facts for the LLM prompt, one per line. */
    fun facts(d: WeeklyData): String = buildList {
        add("Cravings logged this week: ${d.cravings} (${d.resisted} resisted). Previous week: ${d.cravingsPrevWeek}.")
        d.avgIntensity?.let { add("Average craving intensity this week: ${one(it)} out of 5" + (d.avgIntensityPrevWeek?.let { p -> ", previous week ${one(p)}" } ?: "") + ".") }
        add("Slips this week: ${d.slipEvents}" + if (d.slipEvents > 0) " (${d.cigarettesInSlips} cigarettes)." else ".")
        add("Journal entries this week: ${d.journalEntries}" + (d.avgMood?.let { ", average mood ${one(it)} out of 5" } ?: "") + ".")
        if (d.topTags.isNotEmpty()) add("Most common journal tags: ${d.topTags.joinToString(", ")}.")
        d.topTrigger?.let { add("Most common craving trigger: $it.") }
        d.streak?.let { add("Current smoke-free streak: $it.") }
        d.moneySaved?.let { add("Money saved since quitting: $it.") }
    }.joinToString("\n")

    /** A solid summary without any model. */
    fun template(d: WeeklyData): String {
        if (d.isEmpty) {
            val streak = d.streak?.let { " You're $it smoke-free, and quiet weeks count too." } ?: ""
            return "It was a quiet week in the app: no cravings, slips or journal entries logged.$streak " +
                "Logging cravings in SOS and writing a few journal lines next week will help me spot your patterns."
        }
        val parts = mutableListOf<String>()
        parts += if (d.cravings > 0) {
            "This week you logged ${d.cravings} ${if (d.cravings == 1) "craving" else "cravings"} and got through ${d.resisted} of them."
        } else "You didn't log any cravings this week."
        val a = d.avgIntensity
        val p = d.avgIntensityPrevWeek
        if (a != null && p != null) {
            parts += when {
                a < p - 0.3 -> "Their average strength dropped from ${one(p)} to ${one(a)} out of 5, a sign they're getting easier."
                a > p + 0.3 -> "They felt a bit stronger than last week (${one(a)} versus ${one(p)} out of 5), which often happens in busy or stressful weeks."
                else -> "Their strength stayed about the same as last week, around ${one(a)} out of 5."
            }
        } else if (d.cravingsPrevWeek > 0 && d.cravings < d.cravingsPrevWeek) {
            parts += "That's fewer than the ${d.cravingsPrevWeek} you logged the week before."
        }
        parts += if (d.slipEvents == 0) "No slips this week, that's a real achievement."
        else "You had ${d.slipEvents} ${if (d.slipEvents == 1) "slip" else "slips"}. Each one is information you can use to plan for next week, not a reason to give up."
        if (d.journalEntries > 0) {
            val mood = d.avgMood?.let { " with an average mood of ${one(it)} out of 5" } ?: ""
            val tags = if (d.topTags.isNotEmpty()) ", and ${d.topTags.joinToString(" and ")} came up most" else ""
            parts += "You wrote ${d.journalEntries} journal ${if (d.journalEntries == 1) "entry" else "entries"}$mood$tags."
        }
        d.topTrigger?.let { parts += "Your top trigger was ${it.lowercase()}, so a plan for that moment could be your focus next week." }
        d.streak?.let { s -> parts += "Keep going: you're $s smoke-free" + (d.moneySaved?.let { " with $it saved." } ?: ".") }
        return parts.joinToString(" ")
    }
}
