package com.leavesmoke.app.domain

data class Trigger(val id: String, val label: String, val emoji: String)

object Triggers {
    val all = listOf(
        Trigger("stress", "Stress", "😣"),
        Trigger("coffee", "Coffee / tea", "☕"),
        Trigger("alcohol", "Alcohol", "🍺"),
        Trigger("after_meal", "After a meal", "🍽️"),
        Trigger("social", "Around smokers", "👥"),
        Trigger("boredom", "Boredom", "🥱"),
        Trigger("work_break", "Work break", "💼"),
        Trigger("driving", "Driving / commute", "🚗"),
        Trigger("waking_up", "Waking up", "🌅"),
        Trigger("emotional", "Sad / angry", "💔"),
        Trigger("other", "Other", "❓"),
    )
    fun byId(id: String): Trigger = all.firstOrNull { it.id == id } ?: all.last()
}

object JournalTags {
    val all = listOf("stress", "work", "social", "alcohol", "coffee", "family", "sleep", "exercise", "win", "craving", "slip")
}
