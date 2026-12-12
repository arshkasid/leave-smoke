package com.leavesmoke.app.journal

import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.NrtDose
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.db.UnlockedAchievement
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.feature.resources.SupportDirectory
import com.leavesmoke.app.feature.settings.DataExport
import com.leavesmoke.app.feature.settings.SettingsLogic
import com.leavesmoke.app.security.RelockPolicy
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class SettingsAndSupportTest {
    private val zone = ZoneId.of("Europe/London")

    @Test fun parseNumbers() {
        assertEquals(20, SettingsLogic.parseInt(" 20 ", 1..100))
        assertNull(SettingsLogic.parseInt("0", 1..100))
        assertNull(SettingsLogic.parseInt("abc", 1..100))
        assertEquals(12.5, SettingsLogic.parsePrice("12,50")!!, 0.0001)
        assertEquals(1234.5, SettingsLogic.parsePrice("1,234.5")!!, 0.0001)
        assertNull(SettingsLogic.parsePrice("-3"))
        assertNull(SettingsLogic.parsePrice(""))
    }

    @Test fun parseCurrency() {
        assertEquals("EUR", SettingsLogic.parseCurrency(" eur "))
        assertNull(SettingsLogic.parseCurrency("EU"))
        assertNull(SettingsLogic.parseCurrency("ZZZ"))
    }

    @Test fun quitDateAndTimeEditingKeepsOtherPart() {
        val orig = LocalDateTime.of(2026, 3, 10, 7, 45).atZone(zone).toInstant().toEpochMilli()
        val newDate = SettingsLogic.withDate(orig, LocalDate.of(2026, 4, 2), zone)
        assertEquals(LocalDateTime.of(2026, 4, 2, 7, 45), java.time.Instant.ofEpochMilli(newDate).atZone(zone).toLocalDateTime())
        val newTime = SettingsLogic.withTime(orig, 22, 5, zone)
        assertEquals(LocalDateTime.of(2026, 3, 10, 22, 5), java.time.Instant.ofEpochMilli(newTime).atZone(zone).toLocalDateTime())
        val unset = SettingsLogic.withTime(0, 9, 30, zone, today = LocalDate.of(2026, 1, 1))
        assertEquals(LocalDateTime.of(2026, 1, 1, 9, 30), java.time.Instant.ofEpochMilli(unset).atZone(zone).toLocalDateTime())
    }

    @Test fun dataExportJsonContainsAllSections() {
        val obj = DataExport.build(
            prefs = UserPrefs(name = "Sam", onboarded = true),
            cravings = listOf(Craving(id = 1, timestamp = 1000, intensity = 3, trigger = "coffee", outcome = Craving.OUTCOME_RESISTED)),
            slips = listOf(Slip(id = 2, timestamp = 2000, trigger = "stress", reflection = "Long day")),
            journal = listOf(JournalEntry(id = 3, createdAt = 3000, mood = 4, text = "Hi \"there\"", tags = listOf("win"), voiceUri = "/x.m4a")),
            nrt = listOf(NrtDose(id = 4, timestamp = 4000, type = "GUM", strengthMg = 2f)),
            achievements = listOf(UnlockedAchievement("first_day", 5000)),
            exportedAt = 0,
            appVersion = "1.0.0",
        )
        val text = DataExport.toJsonString(obj)
        val parsed = Json.parseToJsonElement(text).jsonObject
        assertEquals("Sam", parsed["profile"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(1, parsed["cravings"]!!.jsonArray.size)
        assertEquals("Long day", parsed["slips"]!!.jsonArray[0].jsonObject["reflection"]!!.jsonPrimitive.content)
        val j = parsed["journal"]!!.jsonArray[0].jsonObject
        assertEquals("Hi \"there\"", j["text"]!!.jsonPrimitive.content)
        assertEquals("true", j["hasVoiceNote"]!!.jsonPrimitive.content)
        assertEquals("GUM", parsed["nrtDoses"]!!.jsonArray[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals(1, parsed["achievements"]!!.jsonArray.size)
        assertEquals("1970-01-01T00:00:00Z", parsed["exportedAt"]!!.jsonPrimitive.content)
    }

    @Test fun supportDirectoryCoversRequiredCountries() {
        assertEquals("1800112356", SupportDirectory.forCountry("IN")!!.quitline!!.dial)
        assertEquals("14416", SupportDirectory.crisisFor("IN")!!.dial)
        assertEquals("112", SupportDirectory.emergencyFor("IN").dial)
        assertEquals("911", SupportDirectory.emergencyFor("us").dial)
        assertEquals("988", SupportDirectory.crisisFor("US")!!.dial)
        assertEquals("999", SupportDirectory.emergencyFor("GB").dial)
        assertEquals("999", SupportDirectory.emergencyFor("UK").dial)
        assertEquals("116123", SupportDirectory.crisisFor("GB")!!.dial)
        assertEquals("000", SupportDirectory.emergencyFor("AU").dial)
        assertEquals("131114", SupportDirectory.crisisFor("AU")!!.dial)
        assertEquals("988", SupportDirectory.crisisFor("CA")!!.dial)
        assertEquals("18663663667", SupportDirectory.forCountry("CA")!!.quitline!!.dial)
    }

    @Test fun otherCountryFallsBackToInternational() {
        assertNull(SupportDirectory.forCountry("OTHER"))
        assertEquals("112", SupportDirectory.emergencyFor("OTHER").dial)
        assertNull(SupportDirectory.crisisFor("OTHER"))
        assertEquals("Other country", SupportDirectory.countryName("OTHER"))
        assertTrue(SupportDirectory.countryChoices.any { it.first == "OTHER" })
        assertTrue(SupportDirectory.findAHelpline.url.startsWith("https://"))
        assertNotNull(SupportDirectory.whoQuit)
    }

    @Test fun relockAfterThirtySeconds() {
        assertFalse(RelockPolicy.shouldRelock(0L, 100_000L))
        assertFalse(RelockPolicy.shouldRelock(100_000L, 120_000L))
        assertFalse(RelockPolicy.shouldRelock(100_000L, 130_000L))
        assertTrue(RelockPolicy.shouldRelock(100_000L, 130_001L))
    }
}
