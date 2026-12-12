package com.leavesmoke.app.domain

import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.prefs.UserPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuitStatsTest {
    private val day = QuitStats.DAY
    private val quit = 1_000_000_000_000L
    private val prefs = UserPrefs(quitDateMillis = quit, cigsPerDay = 10, packPrice = 200.0, packSize = 20, currencyCode = "INR")

    @Test fun beforeQuitDate_isZero() {
        val s = QuitStats.compute(prefs, emptyList(), now = quit - 1000)
        assertEquals(0L, s.cigarettesAvoided)
        assertEquals(0.0, s.moneySaved, 0.0)
    }

    @Test fun tenDays_noSlips() {
        val s = QuitStats.compute(prefs, emptyList(), now = quit + 10 * day)
        assertEquals(10L, s.days)
        assertEquals(100L, s.cigarettesAvoided)
        assertEquals(1000.0, s.moneySaved, 0.001) // 100 cigs * 10 per cig
        assertEquals(1100L, s.lifeRegainedMinutes)
        assertEquals(10 * day, s.currentStreakMillis)
        assertEquals(10 * day, s.longestStreakMillis)
    }

    @Test fun slips_reduceAvoided_andResetCurrentStreakOnly() {
        val slips = listOf(Slip(timestamp = quit + 6 * day, count = 2, trigger = "stress"))
        val s = QuitStats.compute(prefs, slips, now = quit + 10 * day)
        assertEquals(98L, s.cigarettesAvoided)
        assertEquals(2, s.cigarettesSmokedSinceQuit)
        assertEquals(4 * day, s.currentStreakMillis)
        assertEquals(6 * day, s.longestStreakMillis)
        assertEquals(10L, s.days) // total time is not erased by a slip
    }

    @Test fun slipsBeforeQuitDate_ignored() {
        val slips = listOf(Slip(timestamp = quit - day, count = 5, trigger = "other"))
        val s = QuitStats.compute(prefs, slips, now = quit + day)
        assertEquals(10L, s.cigarettesAvoided)
    }

    @Test fun milestones_nextAndReached() {
        val next = HealthMilestones.next(elapsedMinutes = 30)
        assertEquals("h8", next?.id)
        assertEquals(listOf("m20"), HealthMilestones.reached(30).map { it.id })
        assertTrue(HealthMilestones.all.zipWithNext().all { (a, b) -> a.offsetMinutes < b.offsetMinutes })
    }

    @Test fun formatDuration_works() {
        assertEquals("1d 2h 3m", formatDuration(day + 2 * 3_600_000 + 3 * 60_000))
        assertEquals("5m", formatDuration(5 * 60_000))
    }

    @Test fun safetyScanner_levels() {
        assertEquals(SafetyScanner.Level.CRISIS, SafetyScanner.scan("I want to die"))
        assertEquals(SafetyScanner.Level.DISTRESS, SafetyScanner.scan("I feel hopeless today"))
        assertEquals(SafetyScanner.Level.NONE, SafetyScanner.scan("Had a coffee craving but beat it"))
        assertTrue(SafetyScanner.isMedicalEmergency("I have chest pain"))
    }
}
