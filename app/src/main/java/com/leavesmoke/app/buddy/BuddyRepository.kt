package com.leavesmoke.app.buddy

import kotlinx.coroutines.flow.Flow

/**
 * Everything Buddies needs from the backend. The Firebase implementation lives in
 * [FirebaseBuddyRepository]; the UI and sync code only see this interface and plain models.
 *
 * Privacy: only the profile summary, events and reflections the user chooses to post ever leave the
 * device. The journal never syncs.
 */
interface BuddyRepository {
    /** Signed-in user, if any. Never triggers a sign-in. */
    fun currentAuth(): AuthInfo?

    fun observeAuth(): Flow<AuthInfo?>

    /** Signs in anonymously if needed and returns the uid. Needs a network connection the first time. */
    suspend fun ensureSignedIn(): String

    /** Links a Google account to the current user so buddies survive reinstalling. Throws [GoogleAccountInUse]. */
    suspend fun linkGoogle(idToken: String)

    /**
     * Signs in with a Google account that already has Buddies (restoring after a reinstall).
     * A throwaway anonymous account on this device is cleaned up first.
     */
    suspend fun signInWithGoogle(idToken: String)

    suspend fun reauthenticateWithGoogle(idToken: String)

    // Profiles
    fun observeProfile(uid: String): Flow<BuddyProfile?>
    suspend fun getProfile(uid: String): BuddyProfile?
    /** Creates or updates the editable part of my profile (name, emoji, sharing). */
    suspend fun saveProfile(draft: ProfileDraft)
    /** Publishes my quit/streak dates (null when not shared). */
    suspend fun updateProfileDates(quitDate: Long?, streakStartAt: Long?)
    suspend fun setLastMilestoneId(id: String)

    // Buddyships
    fun observeBuddyships(uid: String): Flow<List<Buddyship>>
    suspend fun buddyships(uid: String): List<Buddyship>
    suspend fun removeBuddy(pairId: String)
    suspend fun block(pairId: String, otherUid: String)
    suspend fun blockedUids(): List<String>
    suspend fun report(reportedUid: String, reason: String)

    // Invites
    /** Creates a fresh invite for me, replacing my previous one. */
    suspend fun createInvite(ownerName: String, ownerBuddyCount: Int): Invite
    /** Validates and redeems [code] in one transaction. */
    suspend fun joinWithCode(code: String): JoinResult

    // Feed
    fun observeEvents(pairId: String, limit: Long = 50): Flow<List<BuddyEvent>>
    /** Writes the event. Returns false if it was queued offline (it will send when back online). */
    suspend fun postEvent(pairId: String, draft: EventDraft): Boolean

    // Weekly reflections
    fun observeReflection(pairId: String, weekId: String): Flow<Reflection?>
    suspend fun answerReflection(pairId: String, weekId: String, prompt: String, answer: String)

    // Account
    /**
     * Leaves every buddyship (deleting its feed), deletes invites, profile and the account itself.
     * Throws [RecentLoginRequired] when a Google-linked account must confirm with Google first.
     */
    suspend fun deleteAccount()
}

data class JoinResult(val check: BuddyLogic.JoinCheck, val ownerName: String?, val pairId: String?)
