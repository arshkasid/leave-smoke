package com.leavesmoke.app.feature.insights

import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.domain.Triggers
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Time window shown on the Insights screen. [days] is null for "all time". */
enum class InsightRange(val label: String, val days: Int?) {
    WEEK("7 days", 7),
    MONTH("30 days", 30),
    ALL("All time", null),
}

data class DayBucket(val date: LocalDate, val resisted: Int, val slipped: Int) {
    val total: Int get() = resisted + slipped
}

data class DayValue(val date: LocalDate, val value: Float)

data class TriggerCount(val triggerId: String, val count: Int)

data class InsightsSummary(
    val range: InsightRange,
    val cravings: List<Craving>,
    val total: Int,
    val resisted: Int,
    val slipped: Int,
    /** 0f..1f, null when there are no cravings in range. */
    val resistRate: Float?,
    val perDay: List<DayBucket>,
    val intensityByDay: List<DayValue>,
    val byHour: List<Int>,
    val riskiestHour: Int?,
    val topTriggers: List<TriggerCount>,
    val moodByDay: List<DayValue>,
    val insights: List<String>,
) {
    val isEmpty: Boolean get() = total == 0
}

/**
 * All Insights aggregation. Pure functions, no Android dependencies, so everything is unit tested.
 * Days are calendar days in [ZoneId] (the device zone in the app, fixed zones in tests).
 */
object InsightsCalculator {

    /** Minimum number of cravings before we make statements about patterns. */
    const val MIN_FOR_PATTERNS = 3

    /** Upper bound on the number of bars in the per-day chart for "all time" (older days are dropped). */
    const val MAX_ALL_TIME_DAYS = 180

    fun localDate(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun startOfDayMillis(date: LocalDate, zone: ZoneId): Long = date.atStartOfDay(zone).toInstant().toEpochMilli()

    /** First calendar day included in [range], or null for all time. */
    fun rangeStartDate(range: InsightRange, now: Long, zone: ZoneId): LocalDate? =
        range.days?.let { localDate(now, zone).minusDays((it - 1).toLong()) }

    /** Cravings that fall inside [range] (from the start of its first day up to [now]). */
    fun filter(cravings: List<Craving>, range: InsightRange, now: Long, zone: ZoneId): List<Craving> {
        val start = rangeStartDate(range, now, zone) ?: return cravings.filter { it.timestamp <= now }
        val from = startOfDayMillis(start, zone)
        return cravings.filter { it.timestamp in from..now }
    }

    /** Continuous list of days (including empty ones) from the start of the range to today. */
    fun daysOf(range: InsightRange, cravings: List<Craving>, now: Long, zone: ZoneId): List<LocalDate> {
        val today = localDate(now, zone)
        val start = rangeStartDate(range, now, zone)
            ?: cravings.minOfOrNull { it.timestamp }?.let { localDate(it, zone) }?.let {
                val earliestAllowed = today.minusDays((MAX_ALL_TIME_DAYS - 1).toLong())
                if (it.isBefore(earliestAllowed)) earliestAllowed else it
            }
            ?: return emptyList()
        val n = ChronoUnit.DAYS.between(start, today).toInt()
        if (n < 0) return emptyList()
        return (0..n).map { start.plusDays(it.toLong()) }
    }

    /** Resisted vs slipped counts per day. [cravings] should already be filtered to the range. */
    fun perDay(cravings: List<Craving>, range: InsightRange, now: Long, zone: ZoneId): List<DayBucket> {
        val byDate = cravings.groupBy { localDate(it.timestamp, zone) }
        return daysOf(range, cravings, now, zone).map { d ->
            val list = byDate[d].orEmpty()
            DayBucket(
                date = d,
                resisted = list.count { it.outcome == Craving.OUTCOME_RESISTED },
                slipped = list.count { it.outcome == Craving.OUTCOME_SLIPPED },
            )
        }
    }

    /** Average intensity for each day that has cravings, oldest first. */
    fun intensityByDay(cravings: List<Craving>, zone: ZoneId): List<DayValue> =
        cravings.groupBy { localDate(it.timestamp, zone) }
            .map { (d, list) -> DayValue(d, list.map { it.intensity }.average().toFloat()) }
            .sortedBy { it.date }

    /** 24 counts, index = hour of day. */
    fun byHour(cravings: List<Craving>, zone: ZoneId): List<Int> {
        val counts = IntArray(24)
        cravings.forEach { counts[Instant.ofEpochMilli(it.timestamp).atZone(zone).hour]++ }
        return counts.toList()
    }

    /** The hour with the most cravings (earliest hour wins ties), or null when there are none. */
    fun riskiestHour(byHour: List<Int>): Int? {
        val max = byHour.maxOrNull() ?: return null
        if (max <= 0) return null
        return byHour.indexOf(max)
    }

    /** Day of week with the most cravings, or null when there are none. */
    fun riskiestWeekday(cravings: List<Craving>, zone: ZoneId): DayOfWeek? =
        cravings.groupingBy { Instant.ofEpochMilli(it.timestamp).atZone(zone).dayOfWeek }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<DayOfWeek, Int>> { it.value }.thenBy { it.key.value })
            .firstOrNull()?.key

    /** Triggers ranked by count (descending, then by id for stable ordering). */
    fun topTriggers(cravings: List<Craving>): List<TriggerCount> =
        cravings.groupingBy { it.trigger.ifBlank { "other" } }
            .eachCount()
            .map { TriggerCount(it.key, it.value) }
            .sortedWith(compareByDescending<TriggerCount> { it.count }.thenBy { it.triggerId })

    fun resistRate(cravings: List<Craving>): Float? {
        if (cravings.isEmpty()) return null
        return cravings.count { it.outcome == Craving.OUTCOME_RESISTED }.toFloat() / cravings.size
    }

    /** Average journal mood (1..5) per day within the range, oldest first. */
    fun moodByDay(entries: List<JournalEntry>, range: InsightRange, now: Long, zone: ZoneId): List<DayValue> {
        val start = rangeStartDate(range, now, zone)?.let { startOfDayMillis(it, zone) } ?: Long.MIN_VALUE
        return entries.filter { it.createdAt in start..now && it.mood in 1..5 }
            .groupBy { localDate(it.createdAt, zone) }
            .map { (d, list) -> DayValue(d, list.map { it.mood }.average().toFloat()) }
            .sortedBy { it.date }
    }

    /**
     * Percent by which recent cravings (last 7 days) are less intense than the first week of logging.
     * Positive = weaker now. Null when there is not enough history: the first week must have ended
     * before the recent window starts, and both windows need at least 2 cravings.
     */
    fun intensityChangeVsFirstWeek(all: List<Craving>, now: Long, zone: ZoneId): Int? {
        if (all.isEmpty()) return null
        val firstDay = all.minOf { localDate(it.timestamp, zone) }
        val firstWeekEnd = firstDay.plusDays(7) // exclusive
        val recentStart = localDate(now, zone).minusDays(6)
        if (recentStart.isBefore(firstWeekEnd)) return null
        val first = all.filter { localDate(it.timestamp, zone).isBefore(firstWeekEnd) }
        val recent = all.filter { val d = localDate(it.timestamp, zone); !d.isBefore(recentStart) && it.timestamp <= now }
        if (first.size < 2 || recent.size < 2) return null
        val a = first.map { it.intensity }.average()
        val b = recent.map { it.intensity }.average()
        if (a <= 0.0) return null
        return ((a - b) / a * 100).roundToInt()
    }

    /** Craving counts for the last 7 days and the 7 days before that. */
    fun weekOverWeek(all: List<Craving>, now: Long, zone: ZoneId): Pair<Int, Int> {
        val today = localDate(now, zone)
        val thisStart = startOfDayMillis(today.minusDays(6), zone)
        val prevStart = startOfDayMillis(today.minusDays(13), zone)
        val thisWeek = all.count { it.timestamp in thisStart..now }
        val prevWeek = all.count { it.timestamp >= prevStart && it.timestamp < thisStart }
        return thisWeek to prevWeek
    }

    fun formatHour(hour: Int): String = "%02d:00".format(hour)

    /** Plain-language observations. Kept short, warm and factual. */
    fun insightSentences(
        inRange: List<Craving>,
        all: List<Craving>,
        now: Long,
        zone: ZoneId,
        locale: Locale = Locale.getDefault(),
    ): List<String> {
        val out = mutableListOf<String>()
        if (inRange.isEmpty()) return out

        val rate = resistRate(inRange)
        val resisted = inRange.count { it.outcome == Craving.OUTCOME_RESISTED }
        if (rate != null) {
            val pct = (rate * 100).roundToInt()
            out += if (resisted == inRange.size) {
                "You got through all ${inRange.size} ${plural(inRange.size, "craving")} without smoking. That is real progress."
            } else {
                "You got through $resisted of ${inRange.size} ${plural(inRange.size, "craving")} without smoking ($pct%)."
            }
        }

        if (inRange.size >= MIN_FOR_PATTERNS) {
            riskiestHour(byHour(inRange, zone))?.let { h ->
                out += "Most of your cravings happen around ${formatHour(h)}. Planning something for that time can help."
            }
            val top = topTriggers(inRange).firstOrNull { it.triggerId != "other" }
            if (top != null && top.count >= 2) {
                out += "${Triggers.byId(top.triggerId).label} is your top trigger (${top.count} of ${inRange.size} cravings)."
            }
        }

        if (inRange.size >= 7) {
            riskiestWeekday(inRange, zone)?.let { d ->
                out += "${d.getDisplayName(TextStyle.FULL, locale)} tends to be your toughest day."
            }
        }

        intensityChangeVsFirstWeek(all, now, zone)?.let { pct ->
            when {
                pct >= 10 -> out += "Your cravings are $pct% less intense than in your first week."
                pct <= -10 -> out += "Your cravings have felt stronger lately than in your first week. Tough stretches happen, and every craving you ride out still counts."
                else -> out += "Your cravings are about as intense as in your first week. Keep using the tools that work for you."
            }
        }

        val (thisWeek, prevWeek) = weekOverWeek(all, now, zone)
        if (prevWeek > 0 && thisWeek < prevWeek) {
            out += "You had $thisWeek ${plural(thisWeek, "craving")} in the last 7 days, down from $prevWeek the week before."
        }
        return out
    }

    fun summarize(
        cravings: List<Craving>,
        journal: List<JournalEntry>,
        range: InsightRange,
        now: Long,
        zone: ZoneId,
        locale: Locale = Locale.getDefault(),
    ): InsightsSummary {
        val inRange = filter(cravings, range, now, zone).sortedByDescending { it.timestamp }
        val hours = byHour(inRange, zone)
        val resisted = inRange.count { it.outcome == Craving.OUTCOME_RESISTED }
        return InsightsSummary(
            range = range,
            cravings = inRange,
            total = inRange.size,
            resisted = resisted,
            slipped = inRange.size - resisted,
            resistRate = resistRate(inRange),
            perDay = perDay(inRange, range, now, zone),
            intensityByDay = intensityByDay(inRange, zone),
            byHour = hours,
            riskiestHour = riskiestHour(hours),
            topTriggers = topTriggers(inRange),
            moodByDay = moodByDay(journal, range, now, zone),
            insights = insightSentences(inRange, cravings, now, zone, locale),
        )
    }

    private fun plural(n: Int, word: String) = if (n == 1) word else "${word}s"
}
