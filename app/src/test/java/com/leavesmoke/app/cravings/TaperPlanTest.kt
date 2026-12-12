package com.leavesmoke.app.cravings

import com.leavesmoke.app.feature.taper.TaperPlan
import com.leavesmoke.app.feature.taper.TaperStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class TaperPlanTest {
    private val start = LocalDate.of(2026, 3, 2)

    @Test fun weeklyAllowances_linearStepDown() {
        assertEquals(listOf(20, 15, 10, 5), TaperPlan.weeklyAllowances(20, 4))
        assertEquals(listOf(10, 8, 5, 3), TaperPlan.weeklyAllowances(10, 4))
        assertEquals(listOf(12), TaperPlan.weeklyAllowances(12, 1))
    }

    @Test fun weeklyAllowances_neverIncreases_firstIsStart_lastPositive() {
        for (s in 1..40) for (w in 1..12) {
            val a = TaperPlan.weeklyAllowances(s, w)
            assertEquals(w, a.size)
            assertEquals(s, a.first())
            assertTrue("last week should allow at least 1 for s=$s w=$w", a.last() >= 1)
            a.zipWithNext().forEach { (x, y) -> assertTrue("s=$s w=$w $a", y <= x) }
        }
    }

    @Test fun weeklyAllowances_clampsWeeks() {
        assertEquals(12, TaperPlan.weeklyAllowances(10, 50).size)
        assertEquals(1, TaperPlan.weeklyAllowances(10, 0).size)
    }

    @Test fun schedule_datesAreConsecutiveWeeks() {
        val s = TaperPlan.schedule(20, 3, start)
        assertEquals(3, s.size)
        assertEquals(start, s[0].startDate)
        assertEquals(start.plusDays(6), s[0].endDate)
        assertEquals(start.plusDays(7), s[1].startDate)
        assertEquals(3, s[2].number)
    }

    @Test fun quitDate_isDayAfterLastWeek() {
        assertEquals(LocalDate.of(2026, 3, 30), TaperPlan.quitDate(start, 4))
        assertEquals(TaperPlan.schedule(10, 4, start).last().endDate.plusDays(1), TaperPlan.quitDate(start, 4))
    }

    @Test fun allowanceOn() {
        assertNull(TaperPlan.allowanceOn(start.minusDays(1), 20, 4, start))
        assertEquals(20, TaperPlan.allowanceOn(start, 20, 4, start))
        assertEquals(20, TaperPlan.allowanceOn(start.plusDays(6), 20, 4, start))
        assertEquals(15, TaperPlan.allowanceOn(start.plusDays(7), 20, 4, start))
        assertEquals(5, TaperPlan.allowanceOn(start.plusDays(27), 20, 4, start))
        assertEquals(0, TaperPlan.allowanceOn(start.plusDays(28), 20, 4, start))
        assertEquals(0, TaperPlan.allowanceOn(start.plusDays(400), 20, 4, start))
    }

    @Test fun status_transitions() {
        val before = TaperPlan.status(start.minusDays(3), 20, 4, start)
        assertTrue(before is TaperStatus.NotStarted)
        assertEquals(3L, (before as TaperStatus.NotStarted).daysUntilStart)

        val active = TaperPlan.status(start.plusDays(8), 20, 4, start) as TaperStatus.Active
        assertEquals(2, active.week.number)
        assertEquals(15, active.week.allowancePerDay)
        assertEquals(9, active.dayOfPlan)
        assertEquals(28, active.totalDays)

        val done = TaperPlan.status(start.plusDays(28), 20, 4, start)
        assertEquals(TaperStatus.Finished(LocalDate.of(2026, 3, 30)), done)
    }

    @Test fun remaining_neverNegative() {
        assertEquals(3, TaperPlan.remaining(5, 2))
        assertEquals(0, TaperPlan.remaining(5, 9))
    }
}
