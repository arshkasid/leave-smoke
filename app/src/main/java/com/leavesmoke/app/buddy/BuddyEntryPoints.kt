package com.leavesmoke.app.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.leavesmoke.app.AppContainer
import com.leavesmoke.app.ui.components.appViewModel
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

/**
 * Read-only buddy snapshot for the dashboard and SOS screen. Never signs in: people who haven't
 * opened Buddies yet just see an invitation to try it.
 */
sealed interface BuddySummary {
    data object Loading : BuddySummary
    data object NotSignedIn : BuddySummary
    data class Active(val me: BuddyProfile?, val buddies: List<BuddyRow>) : BuddySummary
}

@OptIn(ExperimentalCoroutinesApi::class)
class BuddySummaryViewModel(private val container: AppContainer) : ViewModel() {
    private val available = Buddies.isAvailable(container.appContext)

    val now: StateFlow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), System.currentTimeMillis())

    val summary: StateFlow<BuddySummary> = summaryFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BuddySummary.Loading)

    private fun summaryFlow(): Flow<BuddySummary> {
        if (!available) return flowOf(BuddySummary.NotSignedIn)
        val repo = Buddies.repository()
        return repo.observeAuth().map { it?.uid }.distinctUntilChanged().flatMapLatest { uid ->
            if (uid == null) return@flatMapLatest flowOf(BuddySummary.NotSignedIn)
            val buddies = repo.observeBuddyships(uid).flatMapLatest { ships ->
                val rows = ships.mapNotNull { b ->
                    val other = b.otherUid(uid) ?: return@mapNotNull null
                    repo.observeProfile(other).map { BuddyRow(b.pairId, other, it, b.createdAt) }
                }
                if (rows.isEmpty()) flowOf(emptyList()) else combine(rows) { it.toList() }
            }
            combine(repo.observeProfile(uid), buddies) { me, list -> BuddySummary.Active(me, list) }
        }
    }

    private val _sos = MutableStateFlow<String?>(null)
    /** Result line after pinging buddies from the SOS screen. */
    val sosResult: StateFlow<String?> = _sos.asStateFlow()

    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    fun pingBuddies() {
        if (_sending.value) return
        viewModelScope.launch {
            _sending.value = true
            _sos.value = try {
                val n = Buddies.sendSos(container)
                when (n) {
                    0 -> "Add a buddy first so someone can send you strength"
                    1 -> "Sent to your buddy. Keep breathing, strength is on its way."
                    else -> "Sent to your $n buddies. Keep breathing, strength is on its way."
                }
            } catch (e: Exception) {
                BuddyErrors.friendly(e)
            } finally {
                _sending.value = false
            }
        }
    }

    init {
        Buddies.installForegroundSync(container)
    }
}

/** "Your buddies" card on the dashboard: up to three buddies with their day counts. */
@Composable
fun BuddiesDashboardCard(onOpen: () -> Unit) {
    if (!Buddies.isAvailable(LocalContext.current)) return
    val vm = appViewModel { c -> BuddySummaryViewModel(c) }
    val summary by vm.summary.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()

    Card(
        Modifier.fillMaxWidth().clip(CardDefaults.shape).clickable(role = Role.Button, onClick = onOpen),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Text("Your buddies", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }
            when (val s = summary) {
                BuddySummary.Loading -> Text("Loading", style = MaterialTheme.typography.bodyMedium)
                BuddySummary.NotSignedIn -> CallToAction()
                is BuddySummary.Active -> if (s.buddies.isEmpty()) {
                    CallToAction()
                } else {
                    s.buddies
                        .sortedByDescending { BuddyLogic.streakDays(it.profile?.streakStartAt, now) ?: -1 }
                        .take(3)
                        .forEach { row -> DashboardBuddyRow(row, now) }
                    if (s.buddies.size > 3) {
                        Text(
                            "and ${s.buddies.size - 3} more",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallToAction() {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Quit together with a friend", style = MaterialTheme.typography.titleSmall)
        Text(
            "Invite someone you trust to cheer each other on. Only what you choose is shared.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DashboardBuddyRow(row: BuddyRow, now: Long) {
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically) {
        EmojiAvatar(row.emoji, 36)
        Spacer(Modifier.width(12.dp))
        Text(row.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.width(8.dp))
        val days = BuddyLogic.streakDays(row.profile?.streakStartAt, now)
        Text(
            when {
                row.profile?.streakStartAt?.let { it > now } == true -> "Soon"
                days == null -> "Private"
                days == 1L -> "1 day"
                else -> "$days days"
            },
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

/**
 * "Ping my buddies" option for the SOS screen. Shows only for people with buddies and craving SOS
 * sharing on; otherwise offers a gentle way in.
 */
@Composable
fun BuddySosToolCard(onOpenBuddies: () -> Unit) {
    if (!Buddies.isAvailable(LocalContext.current)) return
    val vm = appViewModel { c -> BuddySummaryViewModel(c) }
    val summary by vm.summary.collectAsStateWithLifecycle()
    val result by vm.sosResult.collectAsStateWithLifecycle()
    val sending by vm.sending.collectAsStateWithLifecycle()
    val s = summary as? BuddySummary.Active ?: return
    if (s.me == null || !s.me.sharing.sos) return
    val hasBuddies = s.buddies.isNotEmpty()

    Card(
        Modifier
            .fillMaxWidth()
            .clip(CardDefaults.shape)
            .clickable(enabled = !sending && result == null, role = Role.Button) {
                if (hasBuddies) vm.pingBuddies() else onOpenBuddies()
            },
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(MaterialTheme.colorScheme.tertiary.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.VolunteerActivism, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Ping my buddies", style = MaterialTheme.typography.titleMedium)
                Text(
                    result ?: when {
                        sending -> "Sending"
                        hasBuddies -> "Send \"${BuddyLogic.SOS_TEXT}\" to ${if (s.buddies.size == 1) s.buddies[0].name else "all ${s.buddies.size} buddies"}"
                        else -> "Add a buddy who can send you strength"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (result == null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        }
    }
}
