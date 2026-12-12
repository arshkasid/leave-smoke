package com.leavesmoke.app.feature.slip

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Copy and small helpers for the slip flow. Pure, unit tested. */
object SlipTips {
    private val tips = mapOf(
        "stress" to "When stress builds, try a 2 minute breathing exercise from SOS before deciding anything. Naming the feeling out loud also takes some of its power away.",
        "coffee" to "Coffee and cigarettes are a strong pairing. For the next few weeks, try a different mug, a new spot, or switching to tea to break the link.",
        "alcohol" to "Alcohol lowers your guard. Plan your drink limit in advance, stay near non-smokers, and keep your hands busy with a soft drink in between.",
        "after_meal" to "After meals, get up straight away: brush your teeth, wash up, or go for a short walk to replace the after-dinner cigarette.",
        "social" to "Around smokers, it helps to say early that you're not smoking. Step away during smoke breaks and keep gum or a drink in hand.",
        "boredom" to "Boredom cravings fade fast when your hands and mind are busy. Keep a short list of 5 minute activities ready, like the SOS game.",
        "work_break" to "Swap the smoke break for a different break: a walk around the block, a stretch, or a call to a friend.",
        "driving" to "In the car, keep water, gum or crunchy snacks within reach and try a podcast or playlist you only use while driving.",
        "waking_up" to "Change your morning routine: get out of bed straight away, drink a glass of water and have breakfast somewhere new.",
        "emotional" to "Strong feelings are hard. Writing them down, talking to someone you trust, or a quitline can help more than a cigarette ever did.",
        "other" to "Think about what was happening just before the slip. Spotting the moment it started is the first step to planning around it.",
    )

    fun tipFor(triggerId: String): String = tips[triggerId] ?: tips.getValue("other")

    val reflectionSuggestions = listOf(
        "Leave the situation sooner",
        "Open SOS and breathe first",
        "Text a friend before deciding",
        "Wait 10 minutes",
        "Keep gum or water with me",
        "Avoid smokers for a while",
        "Plan ahead for this moment",
    )

    const val MIN_COUNT = 1
    const val MAX_COUNT = 40

    /**
     * Timestamp for a slip logged as "earlier today" at [time]. Times later than now are clamped to now,
     * since a slip cannot be in the future.
     */
    fun earlierTodayMillis(time: LocalTime, now: Long, zone: ZoneId): Long {
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val t = LocalDate.from(today).atTime(time).atZone(zone).toInstant().toEpochMilli()
        return minOf(t, now)
    }

    /** Appends a suggestion to the reflection text, separating it from what is already there. */
    fun appendSuggestion(current: String, suggestion: String): String {
        val trimmed = current.trimEnd()
        if (trimmed.contains(suggestion, ignoreCase = true)) return current
        return when {
            trimmed.isEmpty() -> suggestion
            trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?") -> "$trimmed $suggestion"
            else -> "$trimmed. $suggestion"
        }
    }
}
