package com.leavesmoke.app.feature.taper

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

/** One week of a taper plan. [endDate] is the last day of the week (inclusive). */
data class TaperWeek(val number: Int, val startDate: LocalDate, val endDate: LocalDate, val allowancePerDay: Int)

/** Where today falls in the plan. */
sealed interface TaperStatus {
    data class NotStarted(val daysUntilStart: Long) : TaperStatus
    data class Active(val week: TaperWeek, val dayOfPlan: Int, val totalDays: Int) : TaperStatus
    data class Finished(val quitDate: LocalDate) : TaperStatus
}

/**
 * Linear weekly step-down plan: the daily allowance drops by roughly the same amount each week and
 * reaches zero on the quit date (start date + [weeks] weeks). Pure and unit tested.
 */
object TaperPlan {
    const val MIN_WEEKS = 1
    const val MAX_WEEKS = 12
    const val MIN_PER_DAY = 1
    const val MAX_PER_DAY = 60

    /**
     * Allowance for each week. Week i (0-based) allows ceil(start * (weeks - i) / weeks), so the first
     * week equals the starting count, each week is no higher than the previous one, and the day after
     * the last week is zero.
     */
    fun weeklyAllowances(startPerDay: Int, weeks: Int): List<Int> {
        val s = startPerDay.coerceIn(0, MAX_PER_DAY)
        val w = weeks.coerceIn(MIN_WEEKS, MAX_WEEKS)
        return (0 until w).map { i -> ceil(s.toDouble() * (w - i) / w - 1e-9).toInt() }
    }

    fun schedule(startPerDay: Int, weeks: Int, startDate: LocalDate): List<TaperWeek> =
        weeklyAllowances(startPerDay, weeks).mapIndexed { i, a ->
            val start = startDate.plusWeeks(i.toLong())
            TaperWeek(number = i + 1, startDate = start, endDate = start.plusDays(6), allowancePerDay = a)
        }

    /** First smoke-free day: the day after the plan's last week. */
    fun quitDate(startDate: LocalDate, weeks: Int): LocalDate =
        startDate.plusWeeks(weeks.coerceIn(MIN_WEEKS, MAX_WEEKS).toLong())

    /** Daily allowance on [date]: null before the plan starts, 0 on and after the quit date. */
    fun allowanceOn(date: LocalDate, startPerDay: Int, weeks: Int, startDate: LocalDate): Int? {
        if (date.isBefore(startDate)) return null
        val idx = (ChronoUnit.DAYS.between(startDate, date) / 7).toInt()
        val list = weeklyAllowances(startPerDay, weeks)
        return list.getOrElse(idx) { 0 }
    }

    fun status(date: LocalDate, startPerDay: Int, weeks: Int, startDate: LocalDate): TaperStatus {
        if (date.isBefore(startDate)) return TaperStatus.NotStarted(ChronoUnit.DAYS.between(date, startDate))
        val quit = quitDate(startDate, weeks)
        if (!date.isBefore(quit)) return TaperStatus.Finished(quit)
        val dayIndex = ChronoUnit.DAYS.between(startDate, date).toInt()
        val week = schedule(startPerDay, weeks, startDate)[dayIndex / 7]
        return TaperStatus.Active(week, dayOfPlan = dayIndex + 1, totalDays = ChronoUnit.DAYS.between(startDate, quit).toInt())
    }

    /** Cigarettes left for today, never negative. */
    fun remaining(allowance: Int, smokedToday: Int): Int = (allowance - smokedToday).coerceAtLeast(0)
}
