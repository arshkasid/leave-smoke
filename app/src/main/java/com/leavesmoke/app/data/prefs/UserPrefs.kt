package com.leavesmoke.app.data.prefs

import kotlinx.serialization.Serializable

/** All user profile + settings. Stored as one JSON blob in DataStore (small, rarely written). */
@Serializable
data class UserPrefs(
    // --- Onboarding / profile ---
    val onboarded: Boolean = false,
    val name: String = "",
    val quitDateMillis: Long = 0L,
    val cigsPerDay: Int = 10,
    val packPrice: Double = 300.0,
    val packSize: Int = 20,
    /** ISO 4217, e.g. "INR", "USD". */
    val currencyCode: String = "INR",
    val yearsSmoked: Int = 5,
    /** The user's main reason, shown back to them. */
    val reason: String = "",
    /** One of [QuitMethod] names. */
    val method: String = QuitMethod.COLD_TURKEY.name,
    /** ISO country code for quitline resources, e.g. "IN", "US", "GB". */
    val countryCode: String = "IN",

    // --- Taper plan (method == TAPER) ---
    val taperStartPerDay: Int = 10,
    val taperWeeks: Int = 4,
    val taperStartMillis: Long = 0L,

    // --- Security ---
    val appLockEnabled: Boolean = false,

    // --- Notifications ---
    val dailyCheckinEnabled: Boolean = true,
    val checkinHour: Int = 21,
    val checkinMinute: Int = 0,
    val milestoneNotificationsEnabled: Boolean = true,
    val riskTimeNotificationsEnabled: Boolean = true,
    /** Ids of milestones that have already been notified. */
    val notifiedMilestones: Set<String> = emptySet(),

    // --- AI coach ---
    val aiCoachEnabled: Boolean = true,
    /** One of AUTO, GEMINI_NANO, LOCAL_MODEL, RULES */
    val aiEnginePreference: String = "AUTO",
    /** Absolute path of a downloaded on-device model file (.task / .litertlm), if any. */
    val localModelPath: String? = null,
    val lastWeeklyReflectionMillis: Long = 0L,
    val lastWeeklyReflection: String? = null,
)

enum class QuitMethod(val label: String) {
    COLD_TURKEY("Cold turkey"),
    TAPER("Cut down gradually"),
    NRT("With nicotine replacement (patch, gum)"),
}
