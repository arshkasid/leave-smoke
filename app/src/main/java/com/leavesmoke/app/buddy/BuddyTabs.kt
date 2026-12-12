package com.leavesmoke.app.buddy

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val listPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp)

// ====================================================================== Buddies tab

@Composable
internal fun BuddiesTab(vm: BuddiesViewModel, me: BuddyProfile, onAdd: () -> Unit) {
    val buddies by vm.buddies.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()

    var messageTo by remember { mutableStateOf<BuddyRow?>(null) }
    var confirmRemove by remember { mutableStateOf<BuddyRow?>(null) }
    var confirmBlock by remember { mutableStateOf<BuddyRow?>(null) }
    var reportRow by remember { mutableStateOf<BuddyRow?>(null) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { MeCard(me, now) }
        if (buddies.isEmpty()) {
            item { EmptyBuddies(onAdd) }
        } else {
            if (me.sharing.sos) item { SosPingCard(enabled = !busy, onPing = vm::sendSos) }
            items(buddies, key = { it.pairId }) { row ->
                BuddyCard(
                    row = row,
                    now = now,
                    onCheer = { emoji -> vm.cheer(row.pairId, emoji) },
                    onMessage = { messageTo = row },
                    onRemove = { confirmRemove = row },
                    onBlock = { confirmBlock = row },
                    onReport = { reportRow = row },
                )
            }
            item {
                Text(
                    "${buddies.size} of ${BuddyLogic.MAX_BUDDIES} buddies",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    messageTo?.let { row ->
        MessageDialog(
            title = "Message ${row.name}",
            onSend = { text -> vm.sendMessage(row.pairId, text); messageTo = null },
            onDismiss = { messageTo = null },
        )
    }
    confirmRemove?.let { row ->
        ConfirmDialog(
            title = "Remove ${row.name}?",
            text = "You'll stop seeing each other's streaks and your shared feed will be cleared. You can buddy up again later with a new code.",
            confirm = "Remove",
            onConfirm = { vm.removeBuddy(row); confirmRemove = null },
            onDismiss = { confirmRemove = null },
        )
    }
    confirmBlock?.let { row ->
        ConfirmDialog(
            title = "Block ${row.name}?",
            text = "They'll be removed as your buddy and won't be able to join you again, even with a new code. They won't be told.",
            confirm = "Block",
            onConfirm = { vm.block(row); confirmBlock = null },
            onDismiss = { confirmBlock = null },
        )
    }
    reportRow?.let { row ->
        ReportDialog(
            name = row.name,
            onSubmit = { reason, alsoBlock -> vm.report(row, reason, alsoBlock); reportRow = null },
            onDismiss = { reportRow = null },
        )
    }
}

@Composable
internal fun EmojiAvatar(emoji: String, size: Int = 44) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(emoji, fontSize = (size * 0.5f).sp)
    }
}

@Composable
private fun MeCard(me: BuddyProfile, now: Long) {
    Card(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            EmojiAvatar(me.emoji, 48)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("How buddies see you", style = MaterialTheme.typography.labelMedium)
                Text(me.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                val streak = if (me.sharing.streak) BuddyLogic.streakLabel(me, now) else "Your streak is private"
                Text(streak, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun EmptyBuddies(onAdd: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Filled.Groups, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
            Text("Quit together with a friend", style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                "Invite someone you trust with a 6 character code. You'll cheer each other on, see each other's " +
                    "streaks and can ask for strength during a craving. Your journal always stays on your phone.",
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onAdd) { Text("Add your first buddy") }
        }
    }
}

@Composable
internal fun SosPingCard(enabled: Boolean, onPing: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Craving right now?", style = MaterialTheme.typography.titleSmall)
                Text("Let your buddies know you could use some strength.", style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.width(12.dp))
            Button(
                onClick = onPing,
                enabled = enabled,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary,
                ),
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Ping")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BuddyCard(
    row: BuddyRow,
    now: Long,
    onCheer: (String) -> Unit,
    onMessage: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    onReport: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 4.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EmojiAvatar(row.emoji)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                    Text(row.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        BuddyLogic.streakLabel(row.profile, now),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Box {
                    IconButton(onClick = { menu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options for ${row.name}")
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(
                            text = { Text("Send a message") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                            onClick = { menu = false; onMessage() },
                        )
                        DropdownMenuItem(
                            text = { Text("Remove buddy") },
                            leadingIcon = { Icon(Icons.Filled.PersonRemove, contentDescription = null) },
                            onClick = { menu = false; onRemove() },
                        )
                        DropdownMenuItem(
                            text = { Text("Block") },
                            leadingIcon = { Icon(Icons.Filled.Block, contentDescription = null) },
                            onClick = { menu = false; onBlock() },
                        )
                        DropdownMenuItem(
                            text = { Text("Report") },
                            leadingIcon = { Icon(Icons.Filled.Flag, contentDescription = null) },
                            onClick = { menu = false; onReport() },
                        )
                    }
                }
            }
            CheerRow(name = row.name, onCheer = onCheer)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CheerRow(name: String, onCheer: (String) -> Unit) {
    FlowRow(verticalArrangement = Arrangement.Center, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        BuddyLogic.CHEER_EMOJIS.forEach { e ->
            TextButton(onClick = { onCheer(e) }, contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(e, fontSize = 20.sp)
            }
        }
    }
    Text(
        "Tap to cheer $name",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 10.dp),
    )
}

// ====================================================================== Feed tab

private data class Mood(val emoji: String, val label: String, val text: String)

private val moods = listOf(
    Mood("😊", "Feeling good", "Feeling good today"),
    Mood("🙂", "Hanging in", "Hanging in there today"),
    Mood("😣", "Tough day", "Having a tough day, but still going"),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeedTab(vm: BuddiesViewModel, me: BuddyProfile, onAdd: () -> Unit) {
    val feed by vm.feed.collectAsStateWithLifecycle()
    val buddies by vm.buddies.collectAsStateWithLifecycle()
    val now by vm.now.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    var replyTo by remember { mutableStateOf<Pair<String, String>?>(null) }
    val byPair = buddies.associateBy { it.pairId }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (buddies.isEmpty()) {
            item { EmptyBuddies(onAdd) }
            return@LazyColumn
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("How are you today?", style = MaterialTheme.typography.titleSmall)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        moods.forEach { m ->
                            AssistChip(
                                onClick = { vm.checkIn(m.emoji, m.text) },
                                enabled = !busy,
                                label = { Text("${m.emoji} ${m.label}") },
                            )
                        }
                    }
                }
            }
        }
        if (me.sharing.sos) item { SosPingCard(enabled = !busy, onPing = vm::sendSos) }
        if (feed.isEmpty()) {
            item {
                Text(
                    "No news yet. Cheers, milestones and check-ins from you and your buddies show up here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            }
        }
        items(feed, key = { it.key }) { item ->
            val e = item.event
            val buddy = byPair[e.pairId]
            FeedCard(
                event = e,
                mine = e.fromUid == me.uid,
                me = me,
                buddy = buddy,
                now = now,
                onCheer = { emoji -> vm.cheer(e.pairId, emoji) },
                onReply = { replyTo = e.pairId to (buddy?.name ?: "your buddy") },
            )
        }
    }

    replyTo?.let { (pairId, name) ->
        MessageDialog(
            title = "Reply to $name",
            onSend = { text -> vm.sendMessage(pairId, text); replyTo = null },
            onDismiss = { replyTo = null },
        )
    }
}

private fun headline(e: BuddyEvent, mine: Boolean, sender: String, buddyName: String): String = when (e.type) {
    EventType.MILESTONE -> if (mine) "You reached a milestone" else "$sender reached a milestone"
    EventType.SOS -> if (mine) "You asked for strength" else "$sender is having a craving"
    EventType.CHEER -> if (mine) "You cheered $buddyName" else "$sender cheered you on"
    EventType.SLIP -> if (mine) "You shared a slip" else "$sender had a slip"
    EventType.CHECKIN -> if (mine) "You checked in" else "$sender checked in"
    EventType.MESSAGE -> if (mine) "You to $buddyName" else "$sender"
}

@Composable
private fun FeedCard(
    event: BuddyEvent,
    mine: Boolean,
    me: BuddyProfile,
    buddy: BuddyRow?,
    now: Long,
    onCheer: (String) -> Unit,
    onReply: () -> Unit,
) {
    val buddyName = buddy?.name ?: "your buddy"
    val senderEmoji = if (mine) me.emoji else buddy?.emoji ?: "🌱"
    val container = when {
        event.type == EventType.SOS && !mine -> MaterialTheme.colorScheme.tertiaryContainer
        event.type == EventType.MILESTONE -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = container)) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top, modifier = Modifier.semantics(mergeDescendants = true) {}) {
                EmojiAvatar(senderEmoji, 38)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(headline(event, mine, buddyName, buddyName), style = MaterialTheme.typography.titleSmall)
                    val body = when (event.type) {
                        EventType.CHEER -> event.emoji
                        else -> listOfNotNull(event.emoji.takeIf { event.type == EventType.CHECKIN }, event.text).joinToString(" ")
                    }
                    if (!body.isNullOrBlank()) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            body,
                            style = if (event.type == EventType.CHEER) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        BuddyLogic.relativeTime(event.createdAt, now),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!mine && event.type != EventType.CHEER) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BuddyLogic.CHEER_EMOJIS.forEach { e ->
                        TextButton(onClick = { onCheer(e) }, contentPadding = PaddingValues(horizontal = 8.dp)) {
                            Text(e, fontSize = 18.sp)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onReply) {
                        Icon(Icons.AutoMirrored.Filled.Reply, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Reply")
                    }
                }
            }
        }
    }
}

// ====================================================================== Reflection tab

@Composable
internal fun ReflectionTab(vm: BuddiesViewModel, onAdd: () -> Unit) {
    val ui by vm.reflection.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val r = ui ?: return Loading("Loading this week's reflection")
    var editing by rememberSaveable(r.weekId) { mutableStateOf(false) }
    var draft by rememberSaveable(r.weekId) { mutableStateOf("") }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = listPadding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("This week's reflection", style = MaterialTheme.typography.labelLarge)
                    Text(r.prompt, style = MaterialTheme.typography.titleMedium)
                    val showEditor = r.myAnswer == null || editing
                    if (showEditor) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(BuddyLogic.MAX_REFLECTION) },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            label = { Text("Your answer") },
                            supportingText = { Text("${draft.length} / ${BuddyLogic.MAX_REFLECTION}") },
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.answerReflection(draft); editing = false },
                                enabled = !busy && draft.isNotBlank() && r.entries.isNotEmpty(),
                            ) { Text("Share with my buddies") }
                            if (editing) TextButton(onClick = { editing = false }) { Text("Cancel") }
                        }
                    } else {
                        Text(r.myAnswer.orEmpty(), style = MaterialTheme.typography.bodyLarge)
                        TextButton(onClick = { draft = r.myAnswer.orEmpty(); editing = true }) { Text("Edit my answer") }
                    }
                    Text(
                        "Each buddy sees your answer one to one. You'll see theirs once you've answered too.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        if (r.entries.isEmpty()) {
            item { EmptyBuddies(onAdd) }
        }
        items(r.entries, key = { it.buddy.pairId }) { entry ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        EmojiAvatar(entry.buddy.emoji, 36)
                        Spacer(Modifier.width(10.dp))
                        Text(entry.buddy.name, style = MaterialTheme.typography.titleSmall)
                    }
                    when {
                        !entry.iAnswered && r.myAnswer != null -> {
                            Text("Your answer isn't shared with ${entry.buddy.name} yet.", style = MaterialTheme.typography.bodyMedium)
                            OutlinedButton(onClick = { vm.shareAnswerWith(entry.buddy.pairId) }, enabled = !busy) {
                                Text("Share my answer with ${entry.buddy.name}")
                            }
                        }
                        !entry.iAnswered -> Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (entry.buddyAnswer != null) "${entry.buddy.name} has answered. Answer to see what they wrote."
                                else "Answer to see what ${entry.buddy.name} writes.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        entry.buddyAnswer != null -> Text(entry.buddyAnswer, style = MaterialTheme.typography.bodyLarge)
                        else -> Text(
                            "${entry.buddy.name} hasn't answered yet. A cheer might help.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
