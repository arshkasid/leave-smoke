package com.leavesmoke.app.coach.engine

/** Which engine actually produces the coach's replies. */
enum class EngineKind(val label: String, val statusLabel: String) {
    GEMINI_NANO("Gemini Nano", "On-device: Gemini Nano"),
    LOCAL_MODEL("Local model", "On-device: Local model"),
    RULES("Offline coach", "Offline coach"),
}

/** The user's choice, stored in `UserPrefs.aiEnginePreference`. */
enum class EnginePreference(val label: String) {
    AUTO("Auto"),
    GEMINI_NANO("Gemini Nano"),
    LOCAL_MODEL("Local model"),
    RULES("Offline rules");

    companion object {
        fun from(value: String?): EnginePreference = entries.firstOrNull { it.name == value } ?: AUTO
    }
}

/** Availability of one engine, with a short friendly explanation for the settings screen. */
data class EngineStatus(
    val available: Boolean,
    val detail: String,
    /** True when the engine is supported but needs a one-time download first. */
    val downloadable: Boolean = false,
    /** True while a system-managed download is in progress. */
    val downloading: Boolean = false,
)

/** Thrown when an engine could not produce text. The agent falls back to the rules coach. */
class CoachEngineException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A text generator that runs entirely on the phone. Implementations must never send data off the
 * device and must fail with an exception (never crash) on unsupported hardware.
 */
interface CoachEngine {
    val kind: EngineKind
    val name: String get() = kind.label

    suspend fun status(): EngineStatus

    suspend fun isAvailable(): Boolean = status().available

    /**
     * Generates a reply. [system] holds the instructions, [prompt] the conversation so far ending
     * with the cue for the coach's next turn.
     */
    suspend fun generate(system: String, prompt: String): String

    /** Releases any heavy resources. Safe to call repeatedly. */
    fun close() {}
}
