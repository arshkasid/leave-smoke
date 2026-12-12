package com.leavesmoke.app.data.db

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.PrimaryKey

/** A craving the user went through, usually logged from the SOS flow. */
@Entity(tableName = "cravings")
data class Craving(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    /** 1..5 */
    val intensity: Int,
    /** One of [com.leavesmoke.app.domain.Triggers] ids. */
    val trigger: String,
    /** [OUTCOME_RESISTED] or [OUTCOME_SLIPPED]. */
    val outcome: String,
    /** Which SOS exercise was used, e.g. "breathing", "game", "text_friend". */
    val exercise: String? = null,
    val durationSec: Int = 0,
    val note: String? = null,
) {
    companion object {
        const val OUTCOME_RESISTED = "RESISTED"
        const val OUTCOME_SLIPPED = "SLIPPED"
    }
}

/** A slip: one or more cigarettes smoked after the quit date. Does not reset total progress. */
@Entity(tableName = "slips")
data class Slip(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    val count: Int = 1,
    val trigger: String,
    val reflection: String? = null,
)

@Entity(tableName = "journal_entries")
data class JournalEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val updatedAt: Long = createdAt,
    /** 1..5 (1 = very low, 5 = great) */
    val mood: Int,
    /** 0..5, null if not answered */
    val cravingLevel: Int? = null,
    val text: String,
    /** Id of the guided prompt this entry answers, if any. */
    val promptId: String? = null,
    val tags: List<String> = emptyList(),
    /** content:// or file:// URI of an attached photo in app-private storage. */
    val photoUri: String? = null,
    /** file path of an attached voice note in app-private storage. */
    val voiceUri: String? = null,
    val linkedCravingId: Long? = null,
    val linkedSlipId: Long? = null,
)

@Fts4(contentEntity = JournalEntry::class)
@Entity(tableName = "journal_fts")
data class JournalEntryFts(val text: String)

/** Nicotine replacement therapy dose log. */
@Entity(tableName = "nrt_doses")
data class NrtDose(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    /** PATCH, GUM, LOZENGE, INHALER, SPRAY */
    val type: String,
    val strengthMg: Float,
    val note: String? = null,
)

@Entity(tableName = "achievements")
data class UnlockedAchievement(
    @PrimaryKey val id: String,
    val unlockedAt: Long,
)

/** A message in the AI coach conversation. */
@Entity(tableName = "coach_messages")
data class CoachMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long,
    /** "user", "assistant", "tool" */
    val role: String,
    val text: String,
    val toolName: String? = null,
)
