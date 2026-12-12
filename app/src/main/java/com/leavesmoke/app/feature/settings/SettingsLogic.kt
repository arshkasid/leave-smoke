package com.leavesmoke.app.feature.settings

import com.leavesmoke.app.data.db.Craving
import com.leavesmoke.app.data.db.JournalEntry
import com.leavesmoke.app.data.db.NrtDose
import com.leavesmoke.app.data.db.Slip
import com.leavesmoke.app.data.db.UnlockedAchievement
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Currency

/** Pure helpers for the settings screen (input parsing, quit date maths). */
object SettingsLogic {

    /** Parses a whole number within [range], or null if invalid. */
    fun parseInt(input: String, range: IntRange): Int? = input.trim().toIntOrNull()?.takeIf { it in range }

    /** Parses a price such as "12.50" or "12,50". Returns null for negative, empty or absurd values. */
    fun parsePrice(input: String): Double? {
        val cleaned = input.trim().replace(" ", "").let { s ->
            if (s.count { it == ',' } == 1 && !s.contains('.')) s.replace(',', '.') else s.replace(",", "")
        }
        return cleaned.toDoubleOrNull()?.takeIf { it >= 0.0 && it < 1_000_000.0 && !it.isNaN() }
    }

    /** Valid ISO 4217 currency code (upper-cased), or null. */
    fun parseCurrency(input: String): String? {
        val code = input.trim().uppercase()
        if (!Regex("[A-Z]{3}").matches(code)) return null
        return runCatching { Currency.getInstance(code).currencyCode }.getOrNull()
    }

    /** Replaces the date part of [quitMillis], keeping its local time (or 08:00 when unset). */
    fun withDate(quitMillis: Long, date: LocalDate, zone: ZoneId): Long {
        val time = if (quitMillis > 0) Instant.ofEpochMilli(quitMillis).atZone(zone).toLocalTime() else LocalTime.of(8, 0)
        return LocalDateTime.of(date, time.withSecond(0).withNano(0)).atZone(zone).toInstant().toEpochMilli()
    }

    /** Replaces the time part of [quitMillis] (today when unset). */
    fun withTime(quitMillis: Long, hour: Int, minute: Int, zone: ZoneId, today: LocalDate = LocalDate.now(zone)): Long {
        val date = if (quitMillis > 0) Instant.ofEpochMilli(quitMillis).atZone(zone).toLocalDate() else today
        return LocalDateTime.of(date, LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()
    }

    val commonCurrencies = listOf("INR", "USD", "GBP", "EUR", "CAD", "AUD", "NZD", "SGD", "AED", "ZAR", "JPY", "BRL", "MXN")
}

/** Builds the "export all data" JSON document. Pure, so it can be unit tested. */
object DataExport {
    const val FORMAT_VERSION = 1

    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun build(
        prefs: UserPrefs,
        cravings: List<Craving>,
        slips: List<Slip>,
        journal: List<JournalEntry>,
        nrt: List<NrtDose>,
        achievements: List<UnlockedAchievement>,
        exportedAt: Long,
        appVersion: String,
    ): JsonObject = buildJsonObject {
        put("app", "Leave Smoke")
        put("appVersion", appVersion)
        put("formatVersion", FORMAT_VERSION)
        put("exportedAt", Instant.ofEpochMilli(exportedAt).toString())
        put("profile", json.encodeToJsonElement(UserPrefs.serializer(), prefs))
        putJsonArray("cravings") {
            cravings.forEach { c ->
                add(buildJsonObject {
                    put("id", c.id); put("timestamp", c.timestamp); put("time", iso(c.timestamp))
                    put("intensity", c.intensity); put("trigger", c.trigger); put("outcome", c.outcome)
                    put("exercise", c.exercise); put("durationSec", c.durationSec); put("note", c.note)
                })
            }
        }
        putJsonArray("slips") {
            slips.forEach { s ->
                add(buildJsonObject {
                    put("id", s.id); put("timestamp", s.timestamp); put("time", iso(s.timestamp))
                    put("count", s.count); put("trigger", s.trigger); put("reflection", s.reflection)
                })
            }
        }
        putJsonArray("journal") {
            journal.forEach { e ->
                add(buildJsonObject {
                    put("id", e.id); put("createdAt", e.createdAt); put("time", iso(e.createdAt)); put("updatedAt", e.updatedAt)
                    put("mood", e.mood); put("cravingLevel", e.cravingLevel); put("text", e.text); put("promptId", e.promptId)
                    put("tags", JsonArray(e.tags.map { kotlinx.serialization.json.JsonPrimitive(it) }))
                    put("hasPhoto", e.photoUri != null); put("hasVoiceNote", e.voiceUri != null)
                    put("linkedCravingId", e.linkedCravingId); put("linkedSlipId", e.linkedSlipId)
                })
            }
        }
        putJsonArray("nrtDoses") {
            nrt.forEach { d ->
                add(buildJsonObject {
                    put("id", d.id); put("timestamp", d.timestamp); put("time", iso(d.timestamp))
                    put("type", d.type); put("strengthMg", d.strengthMg); put("note", d.note)
                })
            }
        }
        put("achievements", buildJsonArray {
            achievements.forEach { a -> add(buildJsonObject { put("id", a.id); put("unlockedAt", a.unlockedAt) }) }
        })
    }

    fun toJsonString(obj: JsonObject): String = json.encodeToString(JsonObject.serializer(), obj)

    private fun iso(millis: Long): String = Instant.ofEpochMilli(millis).toString()
}
