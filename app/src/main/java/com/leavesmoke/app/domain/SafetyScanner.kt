package com.leavesmoke.app.domain

/**
 * Rule-based (no LLM) detection of text that may indicate a crisis. Used on journal entries and coach
 * messages to surface support resources. Errs on the side of showing help.
 */
object SafetyScanner {
    enum class Level { NONE, DISTRESS, CRISIS }

    private val crisis = listOf(
        "kill myself", "end my life", "suicide", "suicidal", "want to die", "self harm", "self-harm",
        "hurt myself", "cut myself", "no reason to live", "better off dead", "overdose",
    )
    private val medical = listOf(
        "chest pain", "can't breathe", "cannot breathe", "heart attack", "fainted", "seizure",
    )
    private val distress = listOf(
        "hopeless", "worthless", "can't cope", "cannot cope", "panic attack", "so depressed", "give up on everything",
    )

    fun scan(text: String): Level {
        val t = text.lowercase()
        return when {
            crisis.any { it in t } || medical.any { it in t } -> Level.CRISIS
            distress.any { it in t } -> Level.DISTRESS
            else -> Level.NONE
        }
    }

    fun isMedicalEmergency(text: String): Boolean = medical.any { it in text.lowercase() }
}
