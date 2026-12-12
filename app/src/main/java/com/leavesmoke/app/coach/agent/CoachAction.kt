package com.leavesmoke.app.coach.agent

import com.leavesmoke.app.ui.nav.Routes
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A button shown under an assistant message that navigates somewhere in the app. */
@Serializable
data class CoachAction(val label: String, val route: String) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        /** Stored in `CoachMessage.toolName` for persisted action rows. */
        const val TOOL_NAME = "action"
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String): CoachAction? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        val SOS = CoachAction("Start a calming exercise", Routes.SOS)
        val JOURNAL = CoachAction("Write about this craving", Routes.journalEdit(prompt = "craving"))
        val RESOURCES = CoachAction("See support resources", Routes.RESOURCES)
        val LOG_SLIP = CoachAction("Log this slip", Routes.slip())
        val MILESTONES = CoachAction("See your health timeline", Routes.MILESTONES)
        val NRT = CoachAction("Open NRT tracker", Routes.NRT)
    }
}
