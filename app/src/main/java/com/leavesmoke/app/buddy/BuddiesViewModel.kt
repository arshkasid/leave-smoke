package com.leavesmoke.app.buddy

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.domain.SafetyScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface SetupState {
    data object Working : SetupState
    data class Failed(val message: String) : SetupState
    data object Ready : SetupState
}

sealed interface ProfileLoad {
    data object Loading : ProfileLoad
    data class Loaded(val profile: BuddyProfile?) : ProfileLoad
}

data class BuddyRow(val pairId: String, val uid: String, val profile: BuddyProfile?, val since: Long?) {
    val name: String get() = profile?.displayName?.takeIf { it.isNotBlank() } ?: "Your buddy"
    val emoji: String get() = profile?.emoji ?: "🌱"
}

data class ReflectionEntry(
    val buddy: BuddyRow,
    val buddyAnswer: String?,
    val iAnswered: Boolean,
    /** Prompt already stored for this pair this week, if someone answered first. */
    val storedPrompt: String?,
)

data class ReflectionUi(
    val weekId: String,
    val prompt: String,
    val myAnswer: String?,
    val entries: List<ReflectionEntry>,
)

data class InviteUi(val code: String, val expiresAt: Long)

/** Outgoing text held back while the support dialog is showing. */
sealed interface PendingSend {
    val text: String

    data class Message(val pairId: String, override val text: String) : PendingSend
    data class ReflectionAnswer(override val text: String) : PendingSend
}

@OptIn(ExperimentalCoroutinesApi::class)
class BuddiesViewModel(private val container: AppContainer) : ViewModel() {
    private val repo = Buddies.repository()
    private val sync = Buddies.sync(container)

    private val _setup = MutableStateFlow<SetupState>(SetupState.Working)
    val setup: StateFlow<SetupState> = _setup.asStateFlow()

    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, System.currentTimeMillis())

    val auth: StateFlow<AuthInfo?> = repo.observeAuth()
        .stateIn(viewModelScope, SharingStarted.Eagerly, runCatching { repo.currentAuth() }.getOrNull())

    private val uid: Flow<String?> = auth.map { it?.uid }.distinctUntilChanged()

    val me: StateFlow<ProfileLoad> = uid.flatMapLatest { u ->
        if (u == null) flowOf(ProfileLoad.Loading) else repo.observeProfile(u).map { ProfileLoad.Loaded(it) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, ProfileLoad.Loading)

    private val ships: StateFlow<Pair<String?, List<Buddyship>>> = uid.flatMapLatest { u ->
        if (u == null) flowOf(null to emptyList()) else repo.observeBuddyships(u).map { u to it }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null to emptyList())

    val buddies: StateFlow<List<BuddyRow>> = ships.flatMapLatest { (u, list) ->
        if (u == null || list.isEmpty()) return@flatMapLatest flowOf(emptyList())
        val rows = list.mapNotNull { b ->
            val other = b.otherUid(u) ?: return@mapNotNull null
            repo.observeProfile(other).map { BuddyRow(b.pairId, other, it, b.createdAt) }
        }
        if (rows.isEmpty()) flowOf(emptyList()) else combine(rows) { arr -> arr.sortedBy { it.since ?: Long.MAX_VALUE } }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val feed: StateFlow<List<BuddyLogic.FeedItem>> = ships.flatMapLatest { (_, list) ->
        if (list.isEmpty()) flowOf(emptyMap())
        else combine(list.map { b -> repo.observeEvents(b.pairId).map { b.pairId to it } }) { it.toMap() }
    }.combine(now) { perPair, t -> BuddyLogic.mergeFeed(perPair, t) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val weekId: Flow<String> = now.map { BuddyLogic.weekId(it) }.distinctUntilChanged()

    private val reflections: Flow<Map<String, Reflection?>> = combine(ships, weekId) { s, w -> s to w }
        .flatMapLatest { (s, w) ->
            val list = s.second
            if (list.isEmpty()) flowOf(emptyMap())
            else combine(list.map { b -> repo.observeReflection(b.pairId, w).map { b.pairId to it } }) { it.toMap() }
        }

    val reflection: StateFlow<ReflectionUi?> = combine(uid, weekId, buddies, reflections) { u, w, rows, refl ->
        if (u == null) return@combine null
        val myAnswer = refl.values.firstNotNullOfOrNull { r -> r?.answers?.get(u)?.takeIf { it.isNotBlank() } }
        ReflectionUi(
            weekId = w,
            prompt = refl.values.firstNotNullOfOrNull { it?.prompt?.takeIf(String::isNotBlank) } ?: BuddyLogic.promptForWeek(w),
            myAnswer = myAnswer,
            entries = rows.map { row ->
                val r = refl[row.pairId]
                ReflectionEntry(
                    buddy = row,
                    buddyAnswer = r?.answers?.get(row.uid)?.takeIf { it.isNotBlank() },
                    iAnswered = BuddyLogic.canSeeAnswer(r, u),
                    storedPrompt = r?.prompt?.takeIf { it.isNotBlank() },
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val countryCode: StateFlow<String> = container.prefsStore.prefs.map { it.countryCode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val localName: StateFlow<String> = container.prefsStore.prefs.map { it.name }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _invite = MutableStateFlow<InviteUi?>(null)
    val invite: StateFlow<InviteUi?> = _invite.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _pending = MutableStateFlow<PendingSend?>(null)
    /** Set when outgoing text looks like a crisis: the screen shows support before sending. */
    val pendingSafety: StateFlow<PendingSend?> = _pending.asStateFlow()

    private val _accountDeleted = MutableStateFlow(false)
    val accountDeleted: StateFlow<Boolean> = _accountDeleted.asStateFlow()

    /** Set when deleting a Google-linked account needs a fresh Google confirmation. */
    private val _needsReauth = MutableStateFlow(false)
    val needsReauth: StateFlow<Boolean> = _needsReauth.asStateFlow()

    /** Set when the Google account is already used by another Buddies account. */
    private val _googleInUse = MutableStateFlow<String?>(null)
    val googleInUse: StateFlow<String?> = _googleInUse.asStateFlow()

    init {
        start()
    }

    fun start() {
        viewModelScope.launch {
            _setup.value = SetupState.Working
            try {
                repo.ensureSignedIn()
                _setup.value = SetupState.Ready
                Buddies.installForegroundSync(container)
                launch { runCatching { sync.sync() } }
            } catch (e: Exception) {
                _setup.value = SetupState.Failed(BuddyErrors.friendly(e))
            }
        }
    }

    fun messageShown() {
        _message.value = null
    }

    private fun say(text: String) {
        _message.value = text
    }

    private fun work(block: suspend () -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            try {
                block()
            } catch (e: GoogleAccountLinker.Cancelled) {
                // The person closed the account picker; nothing to say.
            } catch (e: Exception) {
                say(BuddyErrors.friendly(e))
            } finally {
                _busy.value = false
            }
        }
    }

    private fun currentProfile(): BuddyProfile? = (me.value as? ProfileLoad.Loaded)?.profile

    // ------------------------------------------------------------------ Profile

    fun saveProfile(name: String, emoji: String, sharing: SharingSettings, onDone: () -> Unit = {}) {
        val clean = BuddyLogic.cleanName(name)
        if (clean.isEmpty()) {
            say("Add a name your buddies will recognise")
            return
        }
        work {
            repo.saveProfile(ProfileDraft(clean, emoji, sharing))
            runCatching { sync.sync() }
            onDone()
        }
    }

    fun updateSharing(sharing: SharingSettings) {
        val p = currentProfile() ?: return
        work {
            repo.saveProfile(ProfileDraft(p.displayName, p.emoji, sharing))
            runCatching { sync.sync() }
        }
    }

    // ------------------------------------------------------------------ Invites

    fun createInvite() {
        val p = currentProfile() ?: return
        val count = ships.value.second.size
        if (count >= BuddyLogic.MAX_BUDDIES) {
            say("You already have ${BuddyLogic.MAX_BUDDIES} buddies, the most we allow. Remove one to invite someone new.")
            return
        }
        work { _invite.value = repo.createInvite(p.displayName, count).let { InviteUi(it.code, it.expiresAt) } }
    }

    fun clearInvite() {
        _invite.value = null
    }

    fun join(code: String, onJoined: () -> Unit) {
        val normalized = BuddyLogic.normalizeCode(code)
        if (!BuddyLogic.isValidCode(normalized)) {
            say("Codes are 6 letters and numbers, like ABC 234")
            return
        }
        work {
            val result = repo.joinWithCode(normalized)
            say(BuddyLogic.joinMessage(result.check, result.ownerName))
            if (result.check == BuddyLogic.JoinCheck.OK) {
                runCatching { sync.sync() }
                onJoined()
            }
        }
    }

    // ------------------------------------------------------------------ Feed

    fun cheer(pairId: String, emoji: String) = work {
        val sent = repo.postEvent(pairId, EventDraft(EventType.CHEER, emoji = emoji))
        say(if (sent) "Cheer sent $emoji" else "Cheer saved. It will send when you're back online.")
    }

    fun checkIn(emoji: String, text: String) = work {
        val n = sync.postToAll(EventDraft(EventType.CHECKIN, text = text, emoji = emoji))
        say(if (n == 0) "Add a buddy to share check-ins" else "Check-in shared")
    }

    fun sendSos() {
        val p = currentProfile() ?: return
        if (!p.sharing.sos) {
            say("Craving SOS sharing is off. You can turn it on in Profile and privacy.")
            return
        }
        work {
            val n = Buddies.sendSos(container)
            say(if (n == 0) "Add a buddy first so someone can send you strength" else "Your buddies know you could use some strength. Breathe, you've got this.")
        }
    }

    /** Sends a short message, showing support resources first if the text sounds like a crisis. */
    fun sendMessage(pairId: String, text: String) {
        val clean = BuddyLogic.cleanText(text) ?: return
        if (SafetyScanner.scan(clean) == SafetyScanner.Level.CRISIS) {
            _pending.value = PendingSend.Message(pairId, clean)
            return
        }
        doSendMessage(pairId, clean)
    }

    private fun doSendMessage(pairId: String, text: String) = work {
        val sent = repo.postEvent(pairId, EventDraft(EventType.MESSAGE, text = text))
        say(if (sent) "Message sent" else "Message saved. It will send when you're back online.")
    }

    // ------------------------------------------------------------------ Reflection

    fun answerReflection(text: String) {
        val clean = BuddyLogic.cleanText(text, BuddyLogic.MAX_REFLECTION) ?: return
        if (SafetyScanner.scan(clean) == SafetyScanner.Level.CRISIS) {
            _pending.value = PendingSend.ReflectionAnswer(clean)
            return
        }
        doAnswer(clean)
    }

    private fun doAnswer(text: String) = work {
        val ui = reflection.value ?: return@work
        if (ui.entries.isEmpty()) {
            say("Add a buddy to share this week's reflection")
            return@work
        }
        ui.entries.forEach { repo.answerReflection(it.buddy.pairId, ui.weekId, it.storedPrompt ?: ui.prompt, text) }
        say("Reflection shared")
    }

    /** Shares my existing answer with a buddy who joined later in the week. */
    fun shareAnswerWith(pairId: String) = work {
        val ui = reflection.value ?: return@work
        val answer = ui.myAnswer ?: return@work
        val stored = ui.entries.firstOrNull { it.buddy.pairId == pairId }?.storedPrompt
        repo.answerReflection(pairId, ui.weekId, stored ?: ui.prompt, answer)
    }

    fun confirmPendingSend() {
        val p = _pending.value ?: return
        _pending.value = null
        when (p) {
            is PendingSend.Message -> doSendMessage(p.pairId, p.text)
            is PendingSend.ReflectionAnswer -> doAnswer(p.text)
        }
    }

    fun cancelPendingSend() {
        _pending.value = null
    }

    // ------------------------------------------------------------------ Safety tools

    fun removeBuddy(row: BuddyRow) = work {
        repo.removeBuddy(row.pairId)
        say("${row.name} is no longer your buddy")
    }

    fun block(row: BuddyRow) = work {
        repo.block(row.pairId, row.uid)
        say("${row.name} is removed and blocked")
    }

    fun report(row: BuddyRow, reason: String, alsoBlock: Boolean) = work {
        repo.report(row.uid, reason)
        if (alsoBlock) repo.block(row.pairId, row.uid)
        say("Thanks for telling us. We'll take a look.")
    }

    // ------------------------------------------------------------------ Account

    fun linkGoogle(idToken: String) = work {
        try {
            repo.linkGoogle(idToken)
            say("Google account linked. Your buddies will be here if you reinstall.")
        } catch (e: GoogleAccountInUse) {
            _googleInUse.value = idToken
        }
    }

    fun dismissGoogleInUse() {
        _googleInUse.value = null
    }

    /** Switches to the existing Google-backed account, replacing the one on this device. */
    fun switchToGoogleAccount() {
        val token = _googleInUse.value ?: return
        _googleInUse.value = null
        restoreWithGoogle(token)
    }

    fun restoreWithGoogle(idToken: String) = work {
        repo.currentAuth()?.uid?.let { sync.forget(it) }
        repo.signInWithGoogle(idToken)
        _setup.value = SetupState.Ready
        runCatching { sync.sync() }
        say("Welcome back")
    }

    fun deleteAccount() = work {
        val uid = repo.currentAuth()?.uid
        try {
            repo.deleteAccount()
            uid?.let { sync.forget(it) }
            _accountDeleted.value = true
        } catch (e: RecentLoginRequired) {
            _needsReauth.value = true
        }
    }

    fun reauthAndDelete(idToken: String) = work {
        _needsReauth.value = false
        repo.reauthenticateWithGoogle(idToken)
        val uid = repo.currentAuth()?.uid
        repo.deleteAccount()
        uid?.let { sync.forget(it) }
        _accountDeleted.value = true
    }

    fun dismissReauth() {
        _needsReauth.value = false
    }
}
