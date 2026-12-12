package com.leavesmoke.app.home

import com.leavesmoke.app.domain.HealthMilestones
import com.leavesmoke.app.notify.ScheduleMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ScheduleMathTest {
    private val utc: ZoneId = ZoneOffset.UTC
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int, zone: ZoneId = utc): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun nextTrigger_laterToday() {
        val now = at(2026, 3, 10, 18, 30)
        assertEquals(at(2026, 3, 10, 21, 0), ScheduleMath.nextTriggerAt(now, 21, 0, utc))
    }

    @Test
    fun nextTrigger_alreadyPassed_goesToTomorrow() {
        val now = at(2026, 3, 10, 21, 30)
        assertEquals(at(2026, 3, 11, 21, 0), ScheduleMath.nextTriggerAt(now, 21, 0, utc))
    }

    @Test
    fun nextTrigger_exactlyNow_goesToTomorrow() {
        val now = at(2026, 3, 10, 21, 0)
        assertEquals(at(2026, 3, 11, 21, 0), ScheduleMath.nextTriggerAt(now, 21, 0, utc))
    }

    @Test
    fun nextTrigger_crossesMonthAndYear() {
        val now = at(2026, 12, 31, 23, 50)
        assertEquals(at(2027, 1, 1, 8, 15), ScheduleMath.nextTriggerAt(now, 8, 15, utc))
    }

    @Test
    fun nextTrigger_respectsDstInLocalZone() {
        val ny = ZoneId.of("America/New_York")
        // DST starts 2026-03-08 at 02:00 local. 21:00 the evening before to 21:00 on the day is 23 hours.
        val now = at(2026, 3, 7, 21, 0, ny)
        val next = ScheduleMath.nextTriggerAt(now, 21, 0, ny)
        assertEquals(at(2026, 3, 8, 21, 0, ny), next)
        assertEquals(23L * 60 * 60 * 1000, next - now)
    }

    @Test
    fun delay_isAlwaysPositive() {
        val now = at(2026, 5, 1, 9, 0)
        val d = ScheduleMath.delayUntil(now, 9, 0, utc)
        assertEquals(24L * 60 * 60 * 1000, d)
        assertTrue(ScheduleMath.delayUntil(now, 9, 1, utc) == 60_000L)
    }

    @Test
    fun riskHour_needsAtLeastThreeInTopHour() {
        val now = at(2026, 5, 20, 12, 0)
        val two = listOf(at(2026, 5, 18, 20, 5), at(2026, 5, 19, 20, 40))
        assertNull(ScheduleMath.riskHour(two, now, utc))
        val mixed = two + at(2026, 5, 19, 9, 0)
        assertNull(ScheduleMath.riskHour(mixed, now, utc))
        val three = two + at(2026, 5, 17, 20, 59)
        assertEquals(20, ScheduleMath.riskHour(three, now, utc))
    }

    @Test
    fun riskHour_picksMostFrequentAndIgnoresOldOnes() {
        val now = at(2026, 5, 20, 12, 0)
        val cravings = listOf(
            at(2026, 5, 19, 8, 10), at(2026, 5, 18, 8, 20), at(2026, 5, 17, 8, 30), at(2026, 5, 16, 8, 30),
            at(2026, 5, 19, 22, 0), at(2026, 5, 18, 22, 0), at(2026, 5, 17, 22, 0),
            // Older than 14 days: ignored even though there are many.
            at(2026, 4, 1, 15, 0), at(2026, 4, 2, 15, 0), at(2026, 4, 3, 15, 0), at(2026, 4, 4, 15, 0), at(2026, 4, 5, 15, 0),
        )
        assertEquals(8, ScheduleMath.riskHour(cravings, now, utc))
    }

    @Test
    fun riskHour_tieGoesToMostRecent() {
        val now = at(2026, 5, 20, 12, 0)
        val cravings = listOf(
            at(2026, 5, 10, 7, 0), at(2026, 5, 11, 7, 0), at(2026, 5, 12, 7, 0),
            at(2026, 5, 17, 18, 0), at(2026, 5, 18, 18, 0), at(2026, 5, 19, 18, 0),
        )
        assertEquals(18, ScheduleMath.riskHour(cravings, now, utc))
    }

    @Test
    fun nudgeTime_isFifteenMinutesBefore() {
        assertEquals(19 to 45, ScheduleMath.nudgeTimeFor(20))
        assertEquals(23 to 45, ScheduleMath.nudgeTimeFor(0))
        assertEquals(8 to 30, ScheduleMath.nudgeTimeFor(9, leadMinutes = 30))
    }

    @Test
    fun milestones_firstRunAnnouncesOnlyMostRecent() {
        val elapsed = 4L * 24 * 60 // 4 days
        val plan = ScheduleMath.planMilestones(elapsed, emptySet())
        assertEquals(setOf("m20", "h8", "h12", "h48", "h72"), plan.notified)
        assertEquals("h72", plan.announce?.id)
    }

    @Test
    fun milestones_noRepeatAndNewOneAnnounced() {
        val already = setOf("m20", "h8", "h12", "h48", "h72")
        assertNull(ScheduleMath.planMilestones(5L * 24 * 60, already).announce)
        val plan = ScheduleMath.planMilestones(15L * 24 * 60, already)
        assertEquals("w2", plan.announce?.id)
        assertTrue("w2" in plan.notified)
    }

    @Test
    fun milestones_beforeQuitOrMovedQuitDateResets() {
        assertEquals(emptySet<String>(), ScheduleMath.planMilestones(-1, setOf("m20")).notified)
        val plan = ScheduleMath.planMilestones(30, setOf("m20", "h8", "h12"))
        assertEquals(setOf("m20"), plan.notified)
        assertNull(plan.announce)
        assertEquals(HealthMilestones.all.size, ScheduleMath.planMilestones(Long.MAX_VALUE / 2, emptySet()).notified.size)
    }
}
