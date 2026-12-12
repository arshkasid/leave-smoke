package com.leavesmoke.app.buddy

import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Date
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Thrown by [FirebaseBuddyRepository.deleteAccount] when Firebase wants a fresh Google sign-in first. */
class RecentLoginRequired : Exception("Please confirm with Google to finish deleting your account")

/** Thrown when linking a Google account that already belongs to another Buddies account. */
class GoogleAccountInUse : Exception("This Google account is already used by another Buddies account")

/**
 * Firestore layout (see firebase/firestore.rules):
 *  profiles/{uid}, users/{uid} (private: blocked list, active invite), invites/{code},
 *  buddyships/{pairId} with events/{id} and reflections/{weekId}, reports/{id}.
 * Firestore offline persistence is on by default, so reads come from cache when offline and
 * writes are queued.
 */
class FirebaseBuddyRepository(
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : BuddyRepository {

    private fun profiles() = db.collection("profiles")
    private fun users() = db.collection("users")
    private fun invites() = db.collection("invites")
    private fun buddyships() = db.collection("buddyships")
    private fun events(pairId: String) = buddyships().document(pairId).collection("events")
    private fun reflections(pairId: String) = buddyships().document(pairId).collection("reflections")

    private fun requireUid(): String = auth.currentUser?.uid ?: throw IllegalStateException("Not signed in")

    // ------------------------------------------------------------------ Auth

    private fun FirebaseUser.toInfo() = AuthInfo(
        uid = uid,
        isAnonymous = isAnonymous,
        googleLinked = providerData.any { it.providerId == GoogleAuthProvider.PROVIDER_ID },
        email = email,
    )

    override fun currentAuth(): AuthInfo? = auth.currentUser?.toInfo()

    override fun observeAuth(): Flow<AuthInfo?> = callbackFlow {
        // The id token listener also fires after linking, unlike the auth state listener.
        val listener = FirebaseAuth.IdTokenListener { a -> trySend(a.currentUser?.toInfo()) }
        auth.addIdTokenListener(listener)
        trySend(auth.currentUser?.toInfo())
        awaitClose { auth.removeIdTokenListener(listener) }
    }.distinctUntilChanged()

    override suspend fun ensureSignedIn(): String =
        auth.currentUser?.uid ?: auth.signInAnonymously().await().user?.uid
            ?: throw IllegalStateException("Sign-in returned no user")

    override suspend fun linkGoogle(idToken: String) {
        val user = auth.currentUser ?: throw IllegalStateException("Not signed in")
        try {
            user.linkWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
            user.reload().await()
        } catch (e: FirebaseAuthUserCollisionException) {
            throw GoogleAccountInUse()
        }
    }

    override suspend fun signInWithGoogle(idToken: String) {
        val current = auth.currentUser
        if (current != null && current.isAnonymous) {
            runCatching { deleteAccount() }
        }
        if (auth.currentUser != null) auth.signOut()
        auth.signInWithCredential(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    override suspend fun reauthenticateWithGoogle(idToken: String) {
        val user = auth.currentUser ?: return
        user.reauthenticate(GoogleAuthProvider.getCredential(idToken, null)).await()
    }

    // ------------------------------------------------------------------ Profiles

    private fun DocumentSnapshot.toProfile(): BuddyProfile? {
        if (!exists()) return null
        return BuddyProfile(
            uid = id,
            displayName = getString("displayName").orEmpty(),
            emoji = getString("emoji") ?: "🌱",
            quitDate = getTimestamp("quitDate")?.toDate()?.time,
            streakStartAt = getTimestamp("streakStartAt")?.toDate()?.time,
            lastMilestoneId = getString("lastMilestoneId"),
            sharing = SharingSettings.fromMap(get("sharing") as? Map<*, *>),
            updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
        )
    }

    override fun observeProfile(uid: String): Flow<BuddyProfile?> =
        observeDoc(profiles().document(uid)) { it.toProfile() }

    override suspend fun getProfile(uid: String): BuddyProfile? = profiles().document(uid).get().await().toProfile()

    override suspend fun saveProfile(draft: ProfileDraft) {
        val uid = requireUid()
        val data = mapOf(
            "displayName" to BuddyLogic.cleanName(draft.displayName),
            "emoji" to draft.emoji,
            "sharing" to draft.sharing.toMap(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        profiles().document(uid).set(data, SetOptions.merge()).awaitWrite()
    }

    override suspend fun updateProfileDates(quitDate: Long?, streakStartAt: Long?) {
        val uid = requireUid()
        val data = mapOf(
            "quitDate" to quitDate?.toTimestamp(),
            "streakStartAt" to streakStartAt?.toTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        profiles().document(uid).set(data, SetOptions.merge()).awaitWrite()
    }

    override suspend fun setLastMilestoneId(id: String) {
        val uid = requireUid()
        profiles().document(uid)
            .set(mapOf("lastMilestoneId" to id, "updatedAt" to FieldValue.serverTimestamp()), SetOptions.merge())
            .awaitWrite()
    }

    // ------------------------------------------------------------------ Buddyships

    private fun DocumentSnapshot.toBuddyship(): Buddyship? {
        if (!exists()) return null
        @Suppress("UNCHECKED_CAST")
        val members = (get("members") as? List<*>)?.filterIsInstance<String>() ?: return null
        return Buddyship(
            pairId = id,
            members = members,
            createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
        )
    }

    private fun buddyshipQuery(uid: String) = buddyships().whereArrayContains("members", uid)

    override fun observeBuddyships(uid: String): Flow<List<Buddyship>> =
        observeQuery(buddyshipQuery(uid)) { snap -> snap.documents.mapNotNull { it.toBuddyship() } }

    override suspend fun buddyships(uid: String): List<Buddyship> =
        buddyshipQuery(uid).get().await().documents.mapNotNull { it.toBuddyship() }

    override suspend fun removeBuddy(pairId: String) {
        // The feed and reflections only make sense for the pair, so they go with the buddyship.
        // Children first: once the buddyship is gone the rules no longer let us delete them.
        deleteAll(events(pairId))
        deleteAll(reflections(pairId))
        buddyships().document(pairId).delete().awaitWrite()
    }

    /**
     * Deletes every document matching [query]. Batches stay small because the rules check
     * membership with a document read per write, and a batch may use at most 20 such reads.
     */
    private suspend fun deleteAll(query: Query) {
        while (true) {
            val docs = query.limit(200).get().await().documents
            if (docs.isEmpty()) return
            val commits = docs.chunked(10).map { chunk ->
                db.batch().apply { chunk.forEach { delete(it.reference) } }.commit()
            }
            commits.forEach { it.awaitWrite() }
            if (docs.size < 200) return
        }
    }

    override suspend fun block(pairId: String, otherUid: String) {
        val uid = requireUid()
        users().document(uid).set(mapOf("blocked" to FieldValue.arrayUnion(otherUid)), SetOptions.merge()).awaitWrite()
        removeBuddy(pairId)
    }

    override suspend fun blockedUids(): List<String> {
        val uid = requireUid()
        val snap = users().document(uid).get().await()
        return (snap.get("blocked") as? List<*>)?.filterIsInstance<String>().orEmpty()
    }

    override suspend fun report(reportedUid: String, reason: String) {
        val uid = requireUid()
        db.collection("reports").add(
            mapOf(
                "reporterUid" to uid,
                "reportedUid" to reportedUid,
                "reason" to reason.take(BuddyLogic.MAX_REPORT),
                "createdAt" to FieldValue.serverTimestamp(),
            ),
        ).await()
    }

    // ------------------------------------------------------------------ Invites

    private fun DocumentSnapshot.toInvite(): Invite? {
        if (!exists()) return null
        return Invite(
            code = id,
            ownerUid = getString("ownerUid") ?: return null,
            ownerName = getString("ownerName").orEmpty(),
            ownerBuddyCount = (getLong("ownerBuddyCount") ?: 0L).toInt(),
            expiresAt = getTimestamp("expiresAt")?.toDate()?.time ?: 0L,
            createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
        )
    }

    override suspend fun createInvite(ownerName: String, ownerBuddyCount: Int): Invite {
        val uid = requireUid()
        val userRef = users().document(uid)
        // One active invite per person keeps the buddy limit meaningful.
        val previous = runCatching { userRef.get().await().getString("activeInvite") }.getOrNull()
        if (previous != null) runCatching { invites().document(previous).delete().awaitWrite() }

        val now = System.currentTimeMillis()
        val expiresAt = now + BuddyLogic.INVITE_TTL_MILLIS
        val name = BuddyLogic.cleanName(ownerName)
        repeat(6) {
            val code = BuddyLogic.generateInviteCode()
            val ref = invites().document(code)
            val created = db.runTransaction { tx ->
                if (tx.get(ref).exists()) return@runTransaction false
                tx.set(
                    ref,
                    mapOf(
                        "ownerUid" to uid,
                        "ownerName" to name,
                        "ownerBuddyCount" to ownerBuddyCount.toLong(),
                        "expiresAt" to expiresAt.toTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(userRef, mapOf("activeInvite" to code), SetOptions.merge())
                true
            }.await()
            if (created) return Invite(code, uid, name, ownerBuddyCount, expiresAt, now)
        }
        throw IllegalStateException("Could not create a unique code")
    }

    override suspend fun joinWithCode(code: String): JoinResult {
        val uid = requireUid()
        val normalized = BuddyLogic.normalizeCode(code)
        if (!BuddyLogic.isValidCode(normalized)) return JoinResult(BuddyLogic.JoinCheck.NOT_FOUND, null, null)
        // Queries can't run inside a transaction, so my own count is read just before it.
        val myCount = buddyships(uid).size
        val inviteRef = invites().document(normalized)
        val userRef = users().document(uid)
        return try {
            db.runTransaction { tx ->
                val invite = tx.get(inviteRef).toInvite()
                val blocked = (tx.get(userRef).get("blocked") as? List<*>)?.filterIsInstance<String>().orEmpty()
                val pairId = invite?.ownerUid?.takeIf { it != uid }?.let { BuddyLogic.pairId(uid, it) }
                val shipRef = pairId?.let { buddyships().document(it) }
                val exists = shipRef?.let { tx.get(it).exists() } ?: false
                val check = BuddyLogic.validateJoin(invite, uid, System.currentTimeMillis(), exists, blocked, myCount)
                if (check == BuddyLogic.JoinCheck.OK && invite != null && shipRef != null) {
                    tx.set(
                        shipRef,
                        mapOf(
                            "members" to BuddyLogic.sortedMembers(uid, invite.ownerUid),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "inviteCode" to normalized,
                        ),
                    )
                    tx.delete(inviteRef)
                }
                JoinResult(check, invite?.ownerName, pairId.takeIf { check == BuddyLogic.JoinCheck.OK })
            }.await()
        } catch (e: FirebaseFirestoreException) {
            // The rules also refuse joins blocked by the other person, which we can't see from here.
            if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                JoinResult(BuddyLogic.JoinCheck.BLOCKED, null, null)
            } else throw e
        }
    }

    // ------------------------------------------------------------------ Events

    private fun DocumentSnapshot.toEvent(pairId: String): BuddyEvent? {
        val type = EventType.fromWire(getString("type")) ?: return null
        return BuddyEvent(
            id = id,
            pairId = pairId,
            type = type,
            fromUid = getString("fromUid") ?: return null,
            createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time,
            text = getString("text"),
            emoji = getString("emoji"),
        )
    }

    override fun observeEvents(pairId: String, limit: Long): Flow<List<BuddyEvent>> =
        observeQuery(events(pairId).orderBy("createdAt", Query.Direction.DESCENDING).limit(limit)) { snap ->
            snap.documents.mapNotNull { it.toEvent(pairId) }
        }

    override suspend fun postEvent(pairId: String, draft: EventDraft): Boolean {
        val uid = requireUid()
        val data = buildMap<String, Any> {
            put("type", draft.type.wire)
            put("fromUid", uid)
            put("createdAt", FieldValue.serverTimestamp())
            draft.text?.let { put("text", it.take(BuddyLogic.MAX_MESSAGE)) }
            draft.emoji?.let { put("emoji", it) }
        }
        return events(pairId).document().set(data).awaitWrite()
    }

    // ------------------------------------------------------------------ Reflections

    override fun observeReflection(pairId: String, weekId: String): Flow<Reflection?> =
        observeDoc(reflections(pairId).document(weekId)) { snap ->
            if (!snap.exists()) null else Reflection(
                pairId = pairId,
                weekId = weekId,
                prompt = snap.getString("prompt").orEmpty(),
                answers = (snap.get("answers") as? Map<*, *>)
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
                    ?.toMap()
                    .orEmpty(),
            )
        }

    override suspend fun answerReflection(pairId: String, weekId: String, prompt: String, answer: String) {
        val uid = requireUid()
        require(BuddyLogic.isValidWeekId(weekId)) { "Bad week id $weekId" }
        val data = mapOf(
            "prompt" to prompt,
            "answers" to mapOf(uid to answer.take(BuddyLogic.MAX_REFLECTION)),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        // Merge keeps the buddy's answer in the same map untouched.
        reflections(pairId).document(weekId).set(data, SetOptions.merge()).awaitWrite()
    }

    // ------------------------------------------------------------------ Account

    override suspend fun deleteAccount() {
        val user = auth.currentUser ?: return
        val uid = user.uid
        for (ship in runCatching { buddyships(uid) }.getOrDefault(emptyList())) {
            runCatching { removeBuddy(ship.pairId) }
        }
        val userRef = users().document(uid)
        val active = runCatching { userRef.get().await().getString("activeInvite") }.getOrNull()
        if (active != null) runCatching { invites().document(active).delete().awaitWrite() }
        runCatching { userRef.delete().awaitWrite() }
        profiles().document(uid).delete().awaitWrite()
        try {
            user.delete().await()
        } catch (e: FirebaseAuthRecentLoginRequiredException) {
            throw RecentLoginRequired()
        }
        auth.signOut()
    }

    // ------------------------------------------------------------------ Helpers

    private fun <T> observeDoc(ref: DocumentReference, map: (DocumentSnapshot) -> T?): Flow<T?> = callbackFlow {
        val reg = ref.addSnapshotListener { snap, error ->
            when {
                // Losing access (for example a buddy removed us) ends the stream quietly with "nothing".
                error != null -> trySend(null)
                snap != null -> trySend(map(snap))
            }
        }
        awaitClose { reg.remove() }
    }

    private fun <T> observeQuery(query: Query, map: (com.google.firebase.firestore.QuerySnapshot) -> List<T>): Flow<List<T>> =
        callbackFlow {
            val reg = query.addSnapshotListener { snap, error ->
                when {
                    error != null -> trySend(emptyList())
                    snap != null -> trySend(map(snap))
                }
            }
            awaitClose { reg.remove() }
        }
}

private fun Long.toTimestamp() = Timestamp(Date(this))

/** Awaits a Play Services task without needing the coroutines-play-services artifact. */
internal suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        val e = t.exception
        when {
            e != null -> cont.resumeWithException(e)
            t.isCanceled -> cont.cancel()
            else -> @Suppress("UNCHECKED_CAST") cont.resume(t.result as T)
        }
    }
}

/**
 * Awaits a Firestore write. Offline, the write stays queued in the local cache and is sent later,
 * so after a short wait we return false ("queued") instead of hanging.
 */
internal suspend fun Task<*>.awaitWrite(timeoutMillis: Long = 8_000): Boolean =
    withTimeoutOrNull(timeoutMillis) { await(); true } ?: false
