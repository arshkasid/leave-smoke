package com.leavesmoke.app.buddy

import android.content.Context
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.FirebaseFirestoreException
import com.leavesmoke.app.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Entry point for the Buddies feature: owns the repository, the profile sync and the foreground hook.
 * Nothing here signs in by itself; sign-in only happens when the user opens the Buddies screen.
 */
object Buddies {
    @Volatile private var repo: BuddyRepository? = null
    @Volatile private var syncer: BuddySync? = null
    private val foregroundInstalled = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** False if Firebase isn't configured in this build (no google-services.json). */
    fun isAvailable(context: Context): Boolean = runCatching { FirebaseApp.getApps(context).isNotEmpty() }.getOrDefault(false)

    fun repository(): BuddyRepository =
        repo ?: synchronized(this) { repo ?: FirebaseBuddyRepository().also { repo = it } }

    fun sync(container: AppContainer): BuddySync =
        syncer ?: synchronized(this) {
            syncer ?: BuddySync(container, repository(), BuddyLocalStore(container.appContext)).also { syncer = it }
        }

    /**
     * Syncs the profile summary each time the app comes to the foreground, but only for people who
     * already use Buddies. Safe to call many times; must be called on the main thread.
     */
    fun installForegroundSync(container: AppContainer) {
        if (!isAvailable(container.appContext)) return
        if (!foregroundInstalled.compareAndSet(false, true)) return
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (repository().currentAuth() == null) return
                scope.launch { runCatching { sync(container).sync() } }
            }
        })
    }

    /** Sends a craving SOS to every buddy. Returns how many buddies it went to. */
    suspend fun sendSos(container: AppContainer): Int = sync(container).postToAll(
        EventDraft(EventType.SOS, text = BuddyLogic.SOS_TEXT, emoji = "🆘"),
    )
}

/** Small per-device memory that should never leave the phone (which slip we already shared). */
class BuddyLocalStore(context: Context) {
    private val prefs = context.getSharedPreferences("buddies", Context.MODE_PRIVATE)

    fun lastPostedSlipAt(uid: String): Long? =
        if (prefs.contains("slip_$uid")) prefs.getLong("slip_$uid", 0L) else null

    fun setLastPostedSlipAt(uid: String, value: Long) {
        prefs.edit().putLong("slip_$uid", value).apply()
    }

    fun clear(uid: String) {
        prefs.edit().remove("slip_$uid").apply()
    }
}

/**
 * Pushes the opt-in profile summary from local data and announces new milestones and slips.
 * Writes only when something changed; buddies compute day counts from the timestamps themselves.
 */
class BuddySync(
    private val container: AppContainer,
    private val repo: BuddyRepository,
    private val local: BuddyLocalStore,
) {
    private val mutex = Mutex()

    suspend fun sync(now: Long = System.currentTimeMillis()) = mutex.withLock {
        val auth = repo.currentAuth() ?: return@withLock
        val me = repo.getProfile(auth.uid) ?: return@withLock
        val prefs = container.prefsStore.current()
        val slipTimes = container.db.slipDao().all().map { it.timestamp }

        val dates = BuddyLogic.profileDates(prefs.quitDateMillis, slipTimes, me.sharing.streak)
        if (dates.quitDate != me.quitDate || dates.streakStartAt != me.streakStartAt) {
            repo.updateProfileDates(dates.quitDate, dates.streakStartAt)
        }

        if (me.sharing.milestones) {
            val m = BuddyLogic.milestoneToPost(prefs.quitDateMillis, now, me.lastMilestoneId)
            if (m != null) {
                postToAllAs(auth.uid, EventDraft(EventType.MILESTONE, text = BuddyLogic.milestoneText(m), emoji = "🌱"))
                repo.setLastMilestoneId(m.id)
            }
        }

        val lastSlip = local.lastPostedSlipAt(auth.uid)
        if (lastSlip == null) {
            // First sync on this device: start from now, never announce older slips.
            local.setLastPostedSlipAt(auth.uid, slipTimes.maxOrNull() ?: 0L)
        } else {
            val newSlip = BuddyLogic.newSlipToPost(slipTimes, prefs.quitDateMillis, lastSlip, now)
            if (newSlip != null) {
                if (me.sharing.slips) {
                    postToAllAs(auth.uid, EventDraft(EventType.SLIP, text = BuddyLogic.SLIP_TEXT, emoji = "🌤️"))
                }
                local.setLastPostedSlipAt(auth.uid, newSlip)
            }
        }
    }

    suspend fun postToAll(draft: EventDraft): Int {
        val uid = repo.currentAuth()?.uid ?: return 0
        return postToAllAs(uid, draft)
    }

    private suspend fun postToAllAs(uid: String, draft: EventDraft): Int {
        val ships = repo.buddyships(uid)
        ships.forEach { repo.postEvent(it.pairId, draft) }
        return ships.size
    }

    fun forget(uid: String) = local.clear(uid)
}

/** An error whose message is already written for the person using the app. */
class BuddyUserMessage(message: String) : Exception(message)

/** Friendly, non-technical error text for the UI. */
object BuddyErrors {
    fun friendly(t: Throwable): String = when {
        t is FirebaseNetworkException -> OFFLINE
        t is FirebaseFirestoreException && (
            t.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
                t.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
            ) -> OFFLINE
        t is FirebaseFirestoreException && t.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ->
            "That didn't go through. It may no longer be available."
        t is FirebaseAuthException && t.errorCode in setOf("ERROR_OPERATION_NOT_ALLOWED", "ERROR_ADMIN_RESTRICTED_OPERATION") ->
            "Buddies isn't switched on for this app yet. Please try again later."
        t is BuddyUserMessage -> t.message.orEmpty()
        t is GoogleAccountInUse -> t.message.orEmpty()
        t is RecentLoginRequired -> t.message.orEmpty()
        t.cause is FirebaseNetworkException -> OFFLINE
        else -> "Something went wrong. Please try again in a moment."
    }

    const val OFFLINE = "You seem to be offline. Check your connection and try again."
}
