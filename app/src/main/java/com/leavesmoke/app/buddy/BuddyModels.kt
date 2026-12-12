package com.leavesmoke.app.buddy

/**
 * Plain models for the Buddies feature. No Firebase types here so everything stays JVM-testable.
 * Times are epoch millis; `null` means "not shared" (or, for events, "server time pending").
 */

/** What a user chooses to share with buddies. Stored in the profile's `sharing` map. */
data class SharingSettings(
    val streak: Boolean = true,
    val milestones: Boolean = true,
    val slips: Boolean = false,
    val sos: Boolean = true,
) {
    fun toMap(): Map<String, Boolean> = mapOf(
        KEY_STREAK to streak,
        KEY_MILESTONES to milestones,
        KEY_SLIPS to slips,
        KEY_SOS to sos,
    )

    companion object {
        const val KEY_STREAK = "streak"
        const val KEY_MILESTONES = "milestones"
        const val KEY_SLIPS = "slips"
        const val KEY_SOS = "sos"

        fun fromMap(map: Map<*, *>?): SharingSettings {
            val d = SharingSettings()
            if (map == null) return d
            return SharingSettings(
                streak = map[KEY_STREAK] as? Boolean ?: d.streak,
                milestones = map[KEY_MILESTONES] as? Boolean ?: d.milestones,
                slips = map[KEY_SLIPS] as? Boolean ?: d.slips,
                sos = map[KEY_SOS] as? Boolean ?: d.sos,
            )
        }
    }
}

/** profiles/{uid} */
data class BuddyProfile(
    val uid: String,
    val displayName: String,
    val emoji: String,
    val quitDate: Long?,
    val streakStartAt: Long?,
    val lastMilestoneId: String?,
    val sharing: SharingSettings,
    val updatedAt: Long?,
)

/** buddyships/{pairId} */
data class Buddyship(
    val pairId: String,
    val members: List<String>,
    val createdAt: Long?,
) {
    fun otherUid(me: String): String? = members.firstOrNull { it != me }
}

/** invites/{code} */
data class Invite(
    val code: String,
    val ownerUid: String,
    val ownerName: String,
    val ownerBuddyCount: Int,
    val expiresAt: Long,
    val createdAt: Long?,
)

enum class EventType(val wire: String) {
    MILESTONE("milestone"),
    SOS("sos"),
    CHEER("cheer"),
    SLIP("slip"),
    CHECKIN("checkin"),
    MESSAGE("message");

    companion object {
        fun fromWire(s: String?): EventType? = entries.firstOrNull { it.wire == s }
    }
}

/** buddyships/{pairId}/events/{id} */
data class BuddyEvent(
    val id: String,
    val pairId: String,
    val type: EventType,
    val fromUid: String,
    /** Null while the server timestamp is still pending (written offline or just now). */
    val createdAt: Long?,
    val text: String? = null,
    val emoji: String? = null,
)

/** What the client sends. `createdAt` is always the server timestamp. */
data class EventDraft(
    val type: EventType,
    val text: String? = null,
    val emoji: String? = null,
)

/** buddyships/{pairId}/reflections/{weekId} */
data class Reflection(
    val pairId: String,
    val weekId: String,
    val prompt: String,
    val answers: Map<String, String>,
)

/** Fields the user controls when setting up or editing their profile. */
data class ProfileDraft(
    val displayName: String,
    val emoji: String,
    val sharing: SharingSettings,
)

/** Who is signed in, without exposing Firebase types to the UI. */
data class AuthInfo(
    val uid: String,
    val isAnonymous: Boolean,
    val googleLinked: Boolean,
    val email: String?,
)
