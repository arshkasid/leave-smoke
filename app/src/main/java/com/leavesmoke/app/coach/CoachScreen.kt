package com.leavesmoke.app.coach

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.coach.agent.CoachAction
import com.leavesmoke.app.coach.engine.EngineKind
import com.leavesmoke.app.coach.ui.ChatItem
import com.leavesmoke.app.coach.ui.CoachViewModel
import com.leavesmoke.app.coach.ui.EngineUi
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import java.text.DateFormat
import java.util.Date

private val SUGGESTIONS = listOf(
    "I'm craving right now",
    "How am I doing?",
    "Why do I get cravings after coffee?",
    "I slipped",
)

@Composable
fun CoachScreen(onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> CoachViewModel(c) }
    val prefs by vm.prefs.collectAsStateWithLifecycle()
    val messages by vm.messages.collectAsStateWithLifecycle()
    val generating by vm.generating.collectAsStateWithLifecycle()
    val engine by vm.engine.collectAsStateWithLifecycle()
    val reflecting by vm.reflecting.collectAsStateWithLifecycle()

    var showInfo by rememberSaveable { mutableStateOf(false) }
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    val enabled = prefs?.aiCoachEnabled ?: true

    AppScaffold(
        title = "Coach",
        actions = {
            if (enabled) EngineChip(engine) { vm.recheckEngine(); showInfo = true }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Clear chat") },
                        enabled = messages.isNotEmpty(),
                        onClick = { menuOpen = false; confirmClear = true },
                    )
                    DropdownMenuItem(
                        text = { Text("About privacy") },
                        onClick = { menuOpen = false; showInfo = true },
                    )
                    DropdownMenuItem(
                        text = { Text("Coach settings") },
                        onClick = { menuOpen = false; onNavigate(Routes.SETTINGS) },
                    )
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .keyboardLift()
        ) {
            if (prefs == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else if (!enabled) {
                DisabledState(onEnable = vm::enableCoach)
            } else {
                ChatContent(
                    messages = messages,
                    generating = generating,
                    engine = engine,
                    reflection = prefs?.lastWeeklyReflection,
                    reflectionMillis = prefs?.lastWeeklyReflectionMillis ?: 0L,
                    reflecting = reflecting,
                    onReflect = vm::generateReflection,
                    onDismissNote = vm::dismissNote,
                    onSend = vm::send,
                    onNavigate = onNavigate,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (showInfo) {
        PrivacyDialog(
            engine = engine,
            onDismiss = { showInfo = false },
            onSettings = { showInfo = false; onNavigate(Routes.SETTINGS) },
        )
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear this chat?") },
            text = { Text("All messages with your coach will be deleted from this phone. Your stats and journal are not affected.") },
            confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearChat() }) { Text("Clear") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

/**
 * Lifts content above the on-screen keyboard. Works out how far this layout's bottom edge is from
 * the window bottom (the bottom navigation bar sits there) and only adds the remaining keyboard height.
 */
@Composable
private fun Modifier.keyboardLift(): Modifier {
    val density = LocalDensity.current
    val view = LocalView.current
    val ime = WindowInsets.ime.getBottom(density)
    var gap by remember { mutableIntStateOf(0) }
    val lift = (ime - gap).coerceAtLeast(0)
    return this
        .onGloballyPositioned { coords ->
            gap = (view.rootView.height - coords.boundsInWindow().bottom.toInt()).coerceAtLeast(0)
        }
        .padding(bottom = with(density) { lift.toDp() })
}

@Composable
private fun EngineChip(engine: EngineUi, onClick: () -> Unit) {
    val icon = when (engine.kind) {
        EngineKind.RULES -> Icons.Filled.OfflineBolt
        else -> Icons.Filled.Lock
    }
    AssistChip(
        onClick = onClick,
        label = {
            Text(
                if (engine.checking) "Checking…" else engine.kind.statusLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(AssistChipDefaults.IconSize)) },
        modifier = Modifier
            .widthIn(max = 200.dp)
            .semantics { contentDescription = "Coach engine: ${engine.kind.statusLabel}. Tap for privacy details." },
    )
}

@Composable
private fun PrivacyDialog(engine: EngineUi, onDismiss: () -> Unit, onSettings: () -> Unit) {
    val how = when (engine.kind) {
        EngineKind.GEMINI_NANO -> "Replies are written by Gemini Nano, a small AI model that runs inside Android on this phone."
        EngineKind.LOCAL_MODEL -> "Replies are written by an AI model file stored in this app's private storage on this phone."
        EngineKind.RULES -> "Replies come from a built-in offline coach that uses your own progress and patterns. It needs no download and works anywhere."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Lock, contentDescription = null) },
        title = { Text("Your coach is private") },
        text = {
            Column(Modifier.fillMaxWidth()) {
                Text("Active: ${engine.kind.statusLabel}", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(how)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Your messages, journal and stats never leave your phone. Nothing is sent to a server, and the " +
                        "chat is saved in the app's encrypted database. You can clear it any time from the menu."
                )
                engine.note?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = MaterialTheme.colorScheme.tertiary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "The coach is not a doctor. For medical questions, please talk to a doctor, pharmacist or quitline.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Got it") } },
        dismissButton = { TextButton(onClick = onSettings) { Text("Change engine") } },
    )
}

@Composable
private fun DisabledState(onEnable: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(16.dp))
        Text("The coach is turned off", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Turn it on to chat about cravings, slips and your progress. Everything stays on your phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(20.dp))
        Button(onClick = onEnable) { Text("Turn on coach") }
    }
}

@Composable
private fun ChatContent(
    messages: List<ChatItem>,
    generating: Boolean,
    engine: EngineUi,
    reflection: String?,
    reflectionMillis: Long,
    reflecting: Boolean,
    onReflect: () -> Unit,
    onDismissNote: () -> Unit,
    onSend: (String) -> Unit,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }

    LaunchedEffect(messages.size, generating) {
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0 && (messages.isNotEmpty() || generating)) listState.animateScrollToItem(last)
    }

    Column(modifier.fillMaxWidth()) {
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "reflection") {
                ReflectionCard(reflection, reflectionMillis, reflecting, onReflect)
            }
            engine.note?.let { note ->
                item(key = "note") { NoteBanner(note, onDismissNote) }
            }
            if (messages.isEmpty() && !generating) {
                item(key = "empty") { EmptyState(onPick = onSend) }
            }
            items(messages, key = { it.id }) { m ->
                if (m.fromUser) UserBubble(m.text) else AssistantBubble(m, onNavigate)
            }
            if (generating) item(key = "typing") { TypingIndicator() }
        }
        InputBar(
            value = input,
            onValueChange = { input = it },
            enabled = !generating,
            onSend = {
                if (input.isNotBlank() && !generating) {
                    onSend(input)
                    input = ""
                }
            },
        )
    }
}

@Composable
private fun ReflectionCard(text: String?, millis: Long, busy: Boolean, onGenerate: () -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Weekly reflection",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            if (!text.isNullOrBlank()) {
                if (millis > 0) {
                    Text(
                        "From ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = if (expanded) Int.MAX_VALUE else 4,
                    overflow = TextOverflow.Ellipsis,
                )
                TextButton(onClick = { expanded = !expanded }, contentPadding = PaddingValues(0.dp)) {
                    Text(if (expanded) "Show less" else "Show more")
                }
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    "A short look back at your last 7 days: cravings, slips, moods and what to focus on next.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Spacer(Modifier.height(8.dp))
            }
            if (busy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("Looking back at your week…", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                FilledTonalButton(onClick = onGenerate) {
                    Text(if (text.isNullOrBlank()) "Generate my weekly reflection" else "Refresh my weekly reflection")
                }
            }
        }
    }
}

@Composable
private fun NoteBanner(note: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.weight(1f).padding(vertical = 8.dp),
            )
            IconButton(onClick = onDismiss) {
                Icon(Icons.Filled.Close, contentDescription = "Dismiss", tint = MaterialTheme.colorScheme.onTertiaryContainer)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyState(onPick: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp))
        Spacer(Modifier.height(8.dp))
        Text("Hi, I'm your quit coach", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        Text(
            "Talk to me when a craving hits, after a slip, or any time you want a boost. Everything stays on this phone.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth(),
        ) {
            SUGGESTIONS.forEach { s -> SuggestionChip(onClick = { onPick(s) }, label = { Text(s) }) }
        }
    }
}

@Composable
private fun UserBubble(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
        Surface(
            color = MaterialTheme.colorScheme.primary,
            shape = RoundedCornerShape(18.dp, 18.dp, 4.dp, 18.dp),
            modifier = Modifier.widthIn(max = 320.dp).padding(start = 40.dp),
        ) {
            Text(text, color = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantBubble(item: ChatItem, onNavigate: (String) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(end = 40.dp)) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
            modifier = Modifier.widthIn(max = 340.dp),
        ) {
            Text(
                item.text,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            )
        }
        if (item.actions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                item.actions.forEach { a ->
                    FilledTonalButton(onClick = { onNavigate(a.route) }) {
                        Icon(actionIcon(a), contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(a.label)
                    }
                }
            }
        }
    }
}

private fun actionIcon(a: CoachAction): ImageVector = when {
    a.route == Routes.SOS -> Icons.Filled.SelfImprovement
    a.route == Routes.RESOURCES -> Icons.Filled.SupportAgent
    a.route.startsWith("journal") -> Icons.Filled.EditNote
    a.route.startsWith("slip") -> Icons.Filled.Flag
    a.route == Routes.MILESTONES -> Icons.Filled.Favorite
    a.route == Routes.NRT -> Icons.Filled.Medication
    else -> Icons.AutoMirrored.Filled.ArrowForward
}

@Composable
private fun TypingIndicator() {
    val transition = rememberInfiniteTransition(label = "typing")
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp, 18.dp, 18.dp, 4.dp),
        modifier = Modifier.semantics { contentDescription = "Coach is typing" },
    ) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                val a by transition.animateFloat(
                    initialValue = 0.25f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(500, delayMillis = i * 150), RepeatMode.Reverse),
                    label = "dot$i",
                )
                Surface(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    shape = CircleShape,
                    modifier = Modifier.size(8.dp).alpha(a),
                ) {}
            }
        }
    }
}

@Composable
private fun InputBar(value: String, onValueChange: (String) -> Unit, enabled: Boolean, onSend: () -> Unit) {
    Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= CoachViewModel.MAX_INPUT_CHARS) onValueChange(it) },
                placeholder = { Text("Message your coach") },
                maxLines = 4,
                shape = RoundedCornerShape(24.dp),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            IconButton(onClick = onSend, enabled = enabled && value.isNotBlank()) {
                Icon(
                    Icons.AutoMirrored.Filled.Send,
                    contentDescription = "Send",
                    tint = if (enabled && value.isNotBlank()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
