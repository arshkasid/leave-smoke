package com.leavesmoke.app.feature.resources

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Medication
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.SupportAgent
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.data.prefs.UserPrefs
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appContainer
import kotlinx.coroutines.launch

@Composable
fun ResourcesScreen(onBack: () -> Unit) {
    val container = appContainer()
    val prefs by remember { container.prefsStore.prefs }.collectAsStateWithLifecycle(initialValue = null as UserPrefs?)
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    var viewCountry by rememberSaveable { mutableStateOf<String?>(null) }
    val userCountry = prefs?.countryCode
    val shownCode = viewCountry ?: userCountry
    val shown = SupportDirectory.forCountry(shownCode)

    fun dial(line: PhoneLine) {
        if (!ContactActions.dial(context, line.dial)) {
            scope.launch { snackbar.showSnackbar("No phone app found. The number is ${line.display}.") }
        }
    }
    fun open(site: Website) {
        if (!ContactActions.open(context, site.url)) {
            scope.launch { snackbar.showSnackbar("No browser found. The address is ${site.url}") }
        }
    }

    AppScaffold(title = "Get support", onBack = onBack) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item { CrisisCard(SupportDirectory.emergencyFor(userCountry), SupportDirectory.crisisFor(userCountry), ::dial, ::open) }

                item {
                    CountryPicker(
                        selectedCode = shownCode,
                        onSelect = { viewCountry = it },
                    )
                }

                item {
                    if (shown != null) QuitlineCard(shown, ::dial, ::open)
                    else OtherCountryCard(::open)
                }

                item { DoctorCard() }

                item { SectionTitle("Quick tips") }
                item { TipsCard() }

                item { SectionTitle("Quitlines in other countries") }
                items(SupportDirectory.countries.filter { it.code != shown?.code }, key = { it.code }) { c ->
                    CompactCountryCard(c, ::dial, ::open)
                }
                item { OtherCountryCard(::open) }

                item {
                    Text(
                        "These contacts are stored on your phone and work offline. Websites need an internet connection. " +
                            "Numbers can change, so if one does not connect, check with your local health service.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
}

@Composable
private fun CrisisCard(emergency: PhoneLine, crisis: PhoneLine?, onDial: (PhoneLine) -> Unit, onOpen: (Website) -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
        ),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Need help right now?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            }
            Text(
                "If you or someone near you is in danger, has chest pain or cannot breathe, call emergency services now.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(
                onClick = { onDial(emergency) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.LocalHospital, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Call ${emergency.display}")
            }
            emergency.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            Text(
                "If you are struggling or thinking about harming yourself, you do not have to go through it alone. " +
                    "Talking to someone can help.",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (crisis == null) {
                Text(
                    "Find a free, confidential crisis line where you live:",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (crisis != null) {
                OutlinedButton(onClick = { onDial(crisis) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("${crisis.label}: ${crisis.display}")
                }
                crisis.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            TextButton(onClick = { onOpen(SupportDirectory.findAHelpline) }) {
                Text(SupportDirectory.findAHelpline.label)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun CountryPicker(selectedCode: String?, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column {
        SectionTitle("Quit support")
        Box {
            TextButton(onClick = { open = true }) {
                Icon(Icons.Filled.Public, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Showing: ${SupportDirectory.countryName(selectedCode)}")
                Icon(Icons.Filled.ArrowDropDown, contentDescription = "Choose country")
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                SupportDirectory.countryChoices.forEach { (code, name) ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { onSelect(code); open = false })
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuitlineCard(c: CountrySupport, onDial: (PhoneLine) -> Unit, onOpen: (Website) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SupportAgent, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Free help to quit in ${c.name}", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Quitline advisers are trained to help you make a plan, handle cravings and choose medication. " +
                    "People who use a quitline are more likely to quit for good.",
                style = MaterialTheme.typography.bodyMedium,
            )
            c.quitline?.let { q ->
                Text(q.label, fontWeight = FontWeight.SemiBold)
                Button(onClick = { onDial(q) }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Filled.Call, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Call ${q.display}")
                }
                q.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                c.websites.forEach { w ->
                    OutlinedButton(onClick = { onOpen(w) }) {
                        Text(w.label)
                        Spacer(Modifier.width(4.dp))
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CompactCountryCard(c: CountrySupport, onDial: (PhoneLine) -> Unit, onOpen: (Website) -> Unit) {
    Card {
        Column(Modifier.padding(12.dp)) {
            Text(c.name, style = MaterialTheme.typography.titleSmall)
            c.quitline?.let { q ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${q.label}: ${q.display}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onDial(q) }) {
                        Icon(Icons.Filled.Call, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Call")
                    }
                }
            }
            c.websites.firstOrNull()?.let { w ->
                TextButton(onClick = { onOpen(w) }, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                    Text(w.label)
                    Spacer(Modifier.width(4.dp))
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                }
            }
            Text(
                "Emergency: ${c.emergency.display}" + (c.crisis?.let { "  ·  ${it.label}: ${it.display}" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OtherCountryCard(onOpen: (Website) -> Unit) {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Somewhere else?", style = MaterialTheme.typography.titleSmall)
            Text(
                "Many countries have a free quitline. Your doctor, pharmacist or local health service can point you to it. " +
                    "The World Health Organization also has advice on quitting.",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedButton(onClick = { onOpen(SupportDirectory.whoQuit) }) {
                Text(SupportDirectory.whoQuit.label)
                Spacer(Modifier.width(4.dp))
                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun DoctorCard() {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Medication, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Talk to your doctor or pharmacist", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                "Nicotine replacement (patches, gum, lozenges, sprays) and prescription stop-smoking medicines can ease " +
                    "withdrawal and make quitting more likely, especially combined with support.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "A doctor or pharmacist can help you choose what is right for you. Please check with them first if you are " +
                    "pregnant or breastfeeding, have heart, blood pressure or mental health conditions, or take other medicines.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun TipsCard() {
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SupportDirectory.quickTips.forEach { tip ->
                Row {
                    Icon(
                        Icons.Filled.CheckCircle, contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp).padding(top = 2.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(tip, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
