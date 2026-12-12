package com.leavesmoke.app.feature.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.domain.JournalTags
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import kotlinx.coroutines.launch
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun JournalScreen(onNavigate: (String) -> Unit) {
    val vm = appViewModel { c -> JournalViewModel(c) }
    val state by vm.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val focus = LocalFocusManager.current
    var menuOpen by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val f = state.filters

    fun export(kind: String, block: suspend () -> File) {
        if (exporting) return
        exporting = true
        scope.launch {
            try {
                val file = block()
                val mime = if (kind == "pdf") "application/pdf" else "text/plain"
                if (!ShareFiles.share(context, file, mime, "Share your journal")) {
                    snackbar.showSnackbar("No app available to share the file.")
                }
            } catch (e: Exception) {
                snackbar.showSnackbar("Sorry, the export could not be created. Please try again.")
            } finally {
                exporting = false
            }
        }
    }

    AppScaffold(
        title = "Journal",
        actions = {
            if (state.totalCount > 0) {
                if (f.view == JournalView.TIMELINE) {
                    IconButton(onClick = { vm.setView(JournalView.CALENDAR) }) { Icon(Icons.Filled.CalendarMonth, contentDescription = "Show calendar") }
                } else {
                    IconButton(onClick = { vm.setView(JournalView.TIMELINE) }) { Icon(Icons.AutoMirrored.Filled.ViewList, contentDescription = "Show timeline") }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More options") }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Export as text") },
                        leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                        enabled = state.totalCount > 0 && !exporting,
                        onClick = { menuOpen = false; export("txt") { vm.exportText(context) } },
                    )
                    DropdownMenuItem(
                        text = { Text("Export as PDF") },
                        leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                        enabled = state.totalCount > 0 && !exporting,
                        onClick = { menuOpen = false; export("pdf") { vm.exportPdf(context) } },
                    )
                    DropdownMenuItem(
                        text = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                        onClick = { menuOpen = false; onNavigate(Routes.SETTINGS) },
                    )
                }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onNavigate(Routes.journalEdit()) },
                icon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                text = { Text("New entry") },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                if (exporting) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }

                if (!state.loaded) return@LazyColumn

                if (state.totalCount > 0) {
                    item(key = "search") {
                        OutlinedTextField(
                            value = f.query,
                            onValueChange = vm::setQuery,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            placeholder = { Text("Search your journal") },
                            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                            trailingIcon = {
                                if (f.query.isNotEmpty()) IconButton(onClick = { vm.setQuery("") }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                        )
                    }
                    item(key = "tags") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(JournalTags.all) { tag ->
                                FilterChip(
                                    selected = f.tag == tag,
                                    onClick = { vm.toggleTag(tag) },
                                    label = { Text(JournalExportFormat.tagLabel(tag)) },
                                )
                            }
                        }
                    }
                }

                if (!state.hasFilters) {
                    state.memory?.let { mem ->
                        item(key = "memory") {
                            MemoryCard(mem, onOpen = { onNavigate(Routes.journalEdit(entryId = mem.entry.id)) }, onDismiss = { vm.dismissMemory(mem.entry.id) })
                        }
                    }
                    item(key = "prompt") {
                        PromptCard(
                            prompt = state.todayPrompt,
                            daysSinceQuit = state.daysSinceQuit,
                            checkedInToday = state.checkedInToday,
                            onWrite = { onNavigate(Routes.journalEdit(prompt = state.todayPrompt.id)) },
                            onCheckIn = { onNavigate(Routes.journalEdit(prompt = JournalPrompts.DAILY)) },
                        )
                    }
                }

                if (state.totalCount > 0 && f.view == JournalView.CALENDAR) {
                    item(key = "calendar") {
                        MoodCalendar(
                            month = f.month,
                            moodByDay = state.moodByDay,
                            selected = f.day,
                            onSelect = { vm.selectDay(it) },
                            onPrev = { vm.shiftMonth(-1) },
                            onNext = { vm.shiftMonth(1) },
                        )
                    }
                }

                f.day?.let { day ->
                    item(key = "dayfilter") {
                        InputChip(
                            selected = true,
                            onClick = { vm.selectDay(null) },
                            label = { Text("Showing " + day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))) },
                            trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Clear day filter", modifier = Modifier.size(18.dp)) },
                        )
                    }
                }

                if (state.searchFailed) {
                    item(key = "searchwarn") {
                        Text(
                            "Showing simple matches for your search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                when {
                    state.totalCount == 0 -> item(key = "empty") { EmptyJournal(onWrite = { onNavigate(Routes.journalEdit()) }) }
                    state.visible.isEmpty() -> item(key = "nomatch") {
                        NoMatches(
                            dayOnly = f.day != null && f.query.isBlank() && f.tag == null,
                            onClear = vm::clearFilters,
                        )
                    }
                    else -> items(state.visible, key = { it.id }) { entry ->
                        JournalEntryCard(entry) { onNavigate(Routes.journalEdit(entryId = entry.id)) }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 80.dp))
        }
    }
}

@Composable
private fun MemoryCard(memory: JournalLogic.Memory, onOpen: () -> Unit, onDismiss: () -> Unit) {
    Card(
        onClick = onOpen,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoStories, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Memories", style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, contentDescription = "Hide memory") }
            }
            Text(
                memory.headline + "…",
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(end = 12.dp),
            )
            Spacer(Modifier.height(4.dp))
            val e = memory.entry
            Text(
                if (e.text.isNotBlank()) "“" + JournalLogic.preview(e.text, 180) + "”"
                else "You checked in feeling ${Moods.label(e.mood).lowercase()} ${Moods.emoji(e.mood)}",
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(end = 12.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Look how far you have come.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
            )
        }
    }
}

@Composable
private fun PromptCard(
    prompt: JournalPrompt,
    daysSinceQuit: Long,
    checkedInToday: Boolean,
    onWrite: () -> Unit,
    onCheckIn: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Lightbulb, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                val label = when {
                    daysSinceQuit < 0 -> "Today's prompt"
                    daysSinceQuit == 0L -> "Today's prompt · Quit day"
                    else -> "Today's prompt · Day $daysSinceQuit"
                }
                Text(label, style = MaterialTheme.typography.labelLarge)
            }
            Text(prompt.title, style = MaterialTheme.typography.titleMedium)
            Text(prompt.text, style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = onWrite) { Text("Write") }
                if (!checkedInToday) {
                    OutlinedButton(onClick = onCheckIn) { Text("Quick check-in") }
                } else {
                    AssistChip(onClick = onCheckIn, label = { Text("Checked in today") })
                }
            }
        }
    }
}

@Composable
private fun EmptyJournal(onWrite: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 32.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            Icons.AutoMirrored.Filled.MenuBook, contentDescription = null,
            modifier = Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary,
        )
        Text("Your journal is a safe space", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            "A few minutes of writing can help you spot your triggers, ride out cravings and see how far you have come. " +
                "There is no right way to do it, and only you can see what you write here.",
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onWrite) { Text("Write your first entry") }
    }
}

@Composable
private fun NoMatches(dayOnly: Boolean, onClear: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            if (dayOnly) "Nothing written on this day." else "No entries match.",
            style = MaterialTheme.typography.titleMedium,
        )
        Text(
            if (dayOnly) "Pick another day, or tap a coloured day to see what you wrote."
            else "Try a different word or tag.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        TextButton(onClick = onClear) { Text("Clear filters") }
    }
}
