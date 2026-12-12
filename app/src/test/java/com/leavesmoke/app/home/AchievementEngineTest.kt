package com.leavesmoke.app.home

import com.leavesmoke.app.data.prefs.QuitMethod
import com.leavesmoke.app.feature.achievements.AchievementEngine
import com.leavesmoke.app.feature.achievements.AchievementInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementEngineTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L

    private fun inputs(
        elapsedDays: Double = 0.0,
        money: Double = 0.0,
        packPrice: Double = 300.0,
        resisted: Int = 0,
        journal: Int = 0,
        reflections: Int = 0,
        method: String = QuitMethod.COLD_TURKEY.name,
        taperStart: Long = 0,
        taperWeeks: Int = 4,
        nrtDays: Int = 0,
        quitInFuture: Boolean = false,
    ): AchievementInputs {
        val elapsed = (elapsedDays * day).toLong()
        return AchievementInputs(
            now = now,
            quitDateMillis = if (quitInFuture) now + day else now - elapsed,
            elapsedMillis = if (quitInFuture) 0 else elapsed,
            moneySaved = money,
            packPrice = packPrice,
            cravingsResisted = resisted,
            journalEntries = journal,
            slipReflections = reflections,
            method = method,
            taperStartMillis = taperStart,
            taperWeeks = taperWeeks,
            nrtDaysLogged = nrtDays,
        )
    }

    @Test
    fun idsAreUniqueAndAboutTwenty() {
        val ids = AchievementEngine.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.size in 18..24)
    }

    @Test
    fun nothingUnlockedAtStart() {
        assertTrue(AchievementEngine.unlockedIds(inputs()).isEmpty())
    }

    @Test
    fun timeBased() {
        assertFalse("time_1d" in AchievementEngine.unlockedIds(inputs(elapsedDays = 0.99)))
        val week = AchievementEngine.unlockedIds(inputs(elapsedDays = 7.0))
        assertTrue(week.containsAll(listOf("time_1d", "time_3d", "time_1w")))
        assertFalse("time_2w" in week)
        val year = AchievementEngine.unlockedIds(inputs(elapsedDays = 400.0))
        assertTrue("time_1y" in year && "time_6m" in year)
    }

    @Test
    fun moneyIsRelativeToPackPrice() {
        assertTrue("money_1p" in AchievementEngine.unlockedIds(inputs(elapsedDays = 2.0, money = 300.0)))
        assertFalse("money_10p" in AchievementEngine.unlockedIds(inputs(elapsedDays = 2.0, money = 2999.0)))
        assertTrue("money_10p" in AchievementEngine.unlockedIds(inputs(elapsedDays = 20.0, money = 3000.0)))
        assertTrue("money_10p" in AchievementEngine.unlockedIds(inputs(elapsedDays = 20.0, money = 50.0, packPrice = 5.0)))
        assertFalse("money_1p" in AchievementEngine.unlockedIds(inputs(money = 100.0, packPrice = 0.0)))
    }

    @Test
    fun cravingsJournalAndReflection() {
        val ids = AchievementEngine.unlockedIds(inputs(resisted = 10, journal = 7, reflections = 1))
        assertTrue(ids.containsAll(listOf("crave_1", "crave_10", "journal_1", "journal_7", "slip_reflect")))
        assertFalse("crave_50" in ids)
        assertFalse("journal_30" in ids)
        assertTrue("crave_100" in AchievementEngine.unlockedIds(inputs(resisted = 100)))
    }

    @Test
    fun futureQuitDateDoesNotUnlockTimeOrMoney() {
        val ids = AchievementEngine.unlockedIds(inputs(quitInFuture = true, money = 10_000.0, resisted = 1))
        assertEquals(setOf("crave_1"), ids)
    }

    @Test
    fun taperAndNrtPlans() {
        val started = now - 29 * day
        assertTrue("taper_done" in AchievementEngine.unlockedIds(inputs(method = QuitMethod.TAPER.name, taperStart = started)))
        assertFalse("taper_done" in AchievementEngine.unlockedIds(inputs(method = QuitMethod.TAPER.name, taperStart = now - 10 * day)))
        assertFalse("taper_done" in AchievementEngine.unlockedIds(inputs(method = QuitMethod.COLD_TURKEY.name, taperStart = started)))
        assertTrue("nrt_28" in AchievementEngine.unlockedIds(inputs(nrtDays = 28)))
        assertFalse("nrt_28" in AchievementEngine.unlockedIds(inputs(nrtDays = 27)))
    }

    @Test
    fun progressAndUnlockTime() {
        val i = inputs(elapsedDays = 3.5, resisted = 5)
        val oneWeek = AchievementEngine.byId("time_1w")!!
        assertEquals(0.5f, AchievementEngine.progress(oneWeek, i), 0.001f)
        assertEquals(1f, AchievementEngine.progress(AchievementEngine.byId("time_1d")!!, i), 0f)
        assertEquals(0.5f, AchievementEngine.progress(AchievementEngine.byId("crave_10")!!, i), 0.001f)
        // Time-based unlock date is the exact moment the threshold was crossed.
        val oneDay = AchievementEngine.byId("time_1d")!!
        assertEquals(i.quitDateMillis + day, AchievementEngine.unlockTime(oneDay, i))
        assertEquals(now, AchievementEngine.unlockTime(AchievementEngine.byId("crave_1")!!, i))
    }
}
