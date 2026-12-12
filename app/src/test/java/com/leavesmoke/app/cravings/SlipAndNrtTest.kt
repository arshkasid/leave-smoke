package com.leavesmoke.app.cravings

import com.leavesmoke.app.data.db.NrtDose
import com.leavesmoke.app.domain.Triggers
import com.leavesmoke.app.feature.nrt.NrtStats
import com.leavesmoke.app.feature.nrt.NrtType
import com.leavesmoke.app.feature.slip.SlipTips
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class SlipAndNrtTest {
    private val zone: ZoneId = ZoneId.of("UTC")
    private fun at(d: Int, h: Int, m: Int = 0) = LocalDateTime.of(2026, 3, d, h, m).atZone(zone).toInstant().toEpochMilli()

    @Test fun everyTriggerHasItsOwnTip() {
        val tips = Triggers.all.map { SlipTips.tipFor(it.id) }
        assertEquals(tips.size, tips.toSet().size)
        assertEquals(SlipTips.tipFor("other"), SlipTips.tipFor("not-a-trigger"))
        tips.forEach { assertTrue(it.isNotBlank()); assertTrue(!it.contains("—")) }
    }

    @Test fun earlierTodayMillis_clampsFutureToNow() {
        val now = at(15, 12)
        assertEquals(at(15, 9, 30), SlipTips.earlierTodayMillis(LocalTime.of(9, 30), now, zone))
        assertEquals(now, SlipTips.earlierTodayMillis(LocalTime.of(18, 0), now, zone))
    }

    @Test fun appendSuggestion() {
        assertEquals("Wait 10 minutes", SlipTips.appendSuggestion("", "Wait 10 minutes"))
        assertEquals("Go outside. Wait 10 minutes", SlipTips.appendSuggestion("Go outside", "Wait 10 minutes"))
        assertEquals("Go outside! Wait 10 minutes", SlipTips.appendSuggestion("Go outside!  ", "Wait 10 minutes"))
        assertEquals("wait 10 minutes", SlipTips.appendSuggestion("wait 10 minutes", "Wait 10 minutes"))
    }

    @Test fun nrtTypes_haveTypicalStrengths() {
        assertEquals(listOf(7f, 14f, 21f), NrtType.PATCH.strengthsMg)
        assertEquals(listOf(2f, 4f), NrtType.GUM.strengthsMg)
        assertEquals(listOf(1.5f, 2f, 4f), NrtType.LOZENGE.strengthsMg)
        assertEquals(listOf(10f, 15f), NrtType.INHALER.strengthsMg)
        assertEquals(listOf(1f), NrtType.SPRAY.strengthsMg)
        assertEquals(NrtType.PATCH, NrtType.from("bogus"))
        assertEquals(NrtType.SPRAY, NrtType.from("SPRAY"))
    }

    @Test fun formatMg() {
        assertEquals("21 mg", NrtStats.formatMg(21f))
        assertTrue(NrtStats.formatMg(1.5f).startsWith("1"))
        assertTrue(NrtStats.formatMg(1.5f).endsWith("5 mg"))
    }

    @Test fun dailyCounts_last14DaysIncludingZeros() {
        val now = at(15, 12)
        val doses = listOf(
            NrtDose(1, at(15, 8), "GUM", 2f),
            NrtDose(2, at(15, 10), "GUM", 2f),
            NrtDose(3, at(10, 10), "PATCH", 21f),
            NrtDose(4, at(1, 10), "PATCH", 21f), // outside the window (2..15 March)
        )
        val days = NrtStats.dailyCounts(doses, 14, now, zone)
        assertEquals(14, days.size)
        assertEquals(LocalDate.of(2026, 3, 2), days.first().date)
        assertEquals(LocalDate.of(2026, 3, 15), days.last().date)
        assertEquals(2, days.last().count)
        assertEquals(1, days.first { it.date.dayOfMonth == 10 }.count)
        assertEquals(3, days.sumOf { it.count })
    }

    @Test fun today_and_totalMg() {
        val now = at(15, 12)
        val doses = listOf(
            NrtDose(1, at(15, 8), "GUM", 2f),
            NrtDose(2, at(15, 11), "LOZENGE", 1.5f),
            NrtDose(3, at(14, 23), "PATCH", 21f),
        )
        val today = NrtStats.today(doses, now, zone)
        assertEquals(listOf(2L, 1L), today.map { it.id })
        assertEquals(3.5f, NrtStats.totalMg(today), 0.001f)
        assertNotEquals(0, NrtStats.CAUTION.length)
        assertTrue(NrtStats.CAUTION.contains("pharmacist"))
    }
}
