package com.leavesmoke.app.notify

import com.leavesmoke.app.domain.HealthMilestone
import com.leavesmoke.app.domain.HealthMilestones
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Pure scheduling helpers used by [NotificationScheduler] and the workers. Unit tested. */
object ScheduleMath {
    const val RISK_WINDOW_DAYS = 14
    const val RISK_MIN_CRAVINGS = 3
    const val NUDGE_LEAD_MINUTES = 15

    /**
     * Next moment strictly after [now] at the given local wall-clock time.
     * DST gaps are resolved by [ZonedDateTime] (the time shifts forward by the gap length).
     */
    fun nextTriggerAt(now: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long {
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val nowZ = Instant.ofEpochMilli(now).atZone(zone)
        var candidate = nowZ.toLocalDate().atTime(LocalTime.of(h, m)).atZone(zone)
        if (!candidate.toInstant().isAfter(nowZ.toInstant())) {
            candidate = nowZ.toLocalDate().plusDays(1).atTime(LocalTime.of(h, m)).atZone(zone)
        }
        return candidate.toInstant().toEpochMilli()
    }

    /** Milliseconds to wait from [now] until the next [hour]:[minute]. Always > 0. */
    fun delayUntil(now: Long, hour: Int, minute: Int, zone: ZoneId = ZoneId.systemDefault()): Long =
        nextTriggerAt(now, hour, minute, zone) - now

    /**
     * Hour of day (0..23, local time) with the most cravings in the last [windowDays] days, or null
     * if that hour has fewer than [minCount] cravings. Ties go to the hour with the latest craving.
     */
    fun riskHour(
        cravingTimestamps: List<Long>,
        now: Long,
        zone: ZoneId = ZoneId.systemDefault(),
        windowDays: Int = RISK_WINDOW_DAYS,
        minCount: Int = RISK_MIN_CRAVINGS,
    ): Int? {
        val from = now - windowDays * DAY
        val recent = cravingTimestamps.filter { it in from..now }
        if (recent.size < minCount) return null
        val counts = IntArray(24)
        val latest = LongArray(24)
        for (t in recent) {
            val h = Instant.ofEpochMilli(t).atZone(zone).hour
            counts[h]++
            if (t > latest[h]) latest[h] = t
        }
        val best = (0..23).maxWithOrNull(compareBy<Int>({ counts[it] }, { latest[it] })) ?: return null
        return if (counts[best] >= minCount) best else null
    }

    /** Local (hour, minute) for a nudge [leadMinutes] before [riskHour]:00, wrapping past midnight. */
    fun nudgeTimeFor(riskHour: Int, leadMinutes: Int = NUDGE_LEAD_MINUTES): Pair<Int, Int> {
        val total = ((riskHour * 60 - leadMinutes) % MINUTES_PER_DAY + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return total / 60 to total % 60
    }

    /** Result of comparing reached milestones with those already notified. */
    data class MilestonePlan(
        /** The new full set of notified ids to store. */
        val notified: Set<String>,
        /** Milestone to announce now, if any. At most one, to avoid a burst of notifications. */
        val announce: HealthMilestone?,
    )

    /**
     * Decides which health milestone to announce. All newly reached milestones are marked as notified,
     * but only the most recent one is announced. This covers the first run after onboarding with a past
     * quit date and catch-up after the device was off. Ids for milestones that are no longer reached
     * (for example after the quit date was moved later) are dropped so they can be announced again.
     */
    fun planMilestones(
        elapsedMinutes: Long,
        alreadyNotified: Set<String>,
        milestones: List<HealthMilestone> = HealthMilestones.all,
    ): MilestonePlan {
        if (elapsedMinutes < 0) return MilestonePlan(emptySet(), null)
        val reached = milestones.filter { it.offsetMinutes <= elapsedMinutes }
        val reachedIds = reached.map { it.id }.toSet()
        val kept = alreadyNotified.filter { it in reachedIds }.toSet()
        val fresh = reached.filter { it.id !in kept }
        val announce = fresh.maxByOrNull { it.offsetMinutes }
        return MilestonePlan(kept + fresh.map { it.id }, announce)
    }

    /** True if [timestamp] falls on the same local calendar day as [now]. */
    fun isSameLocalDay(timestamp: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        Instant.ofEpochMilli(timestamp).atZone(zone).toLocalDate() == Instant.ofEpochMilli(now).atZone(zone).toLocalDate()

    private const val DAY = 24L * 60 * 60 * 1000
    private const val MINUTES_PER_DAY = 24 * 60
}
