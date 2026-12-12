package com.leavesmoke.app.buddy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.ui.components.AppScaffold
import com.leavesmoke.app.ui.components.appViewModel
import com.leavesmoke.app.ui.nav.Routes
import kotlinx.coroutines.launch

private val tabTitles = listOf("Buddies", "Feed", "Reflection")

/**
 * Buddies: quit together with a few trusted friends. Opening this screen is what signs the person in
 * (anonymously); nothing is shared until they set up a profile.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BuddiesScreen(onBack: () -> Unit, onNavigate: (String) -> Unit, joinCode: String? = null) {
    val context = LocalContext.current
    if (!Buddies.isAvailable(context)) {
        AppScaffold(title = "Buddies", onBack = onBack) { p ->
            CenteredMessage(Modifier.padding(p), "Buddies isn't available in this version of the app.")
        }
        return
    }
    val vm = appViewModel { c -> BuddiesViewModel(c) }
    val setup by vm.setup.collectAsStateWithLifecycle()
    val me by vm.me.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val pending by vm.pendingSafety.collectAsStateWithLifecycle()
    val country by vm.countryCode.collectAsStateWithLifecycle()
    val deleted by vm.accountDeleted.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var showAddSheet by rememberSaveable { mutableStateOf(joinCode != null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(message) {
        val m = message ?: return@LaunchedEffect
        vm.messageShown()
        snackbar.showSnackbar(m)
    }
    LaunchedEffect(deleted) { if (deleted) onBack() }

    val showError: (String) -> Unit = { text -> scope.launch { snackbar.showSnackbar(text) } }

    BackHandler(enabled = settingsOpen) { settingsOpen = false }

    val profile = (me as? ProfileLoad.Loaded)?.profile
    val ready = setup == SetupState.Ready && profile != null

    AppScaffold(
        title = if (settingsOpen) "Profile and privacy" else "Buddies",
        onBack = { if (settingsOpen) settingsOpen = false else onBack() },
        actions = {
            if (ready && !settingsOpen) {
                IconButton(onClick = { settingsOpen = true }) {
                    Icon(Icons.Filled.ManageAccounts, contentDescription = "Profile and privacy")
                }
            }
        },
        floatingActionButton = {
            if (ready && !settingsOpen && tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showAddSheet = true },
                    icon = { Icon(Icons.Filled.PersonAdd, contentDescription = null) },
                    text = { Text("Add a buddy") },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when {
                setup is SetupState.Working -> Loading("Getting Buddies ready")
                setup is SetupState.Failed -> SetupFailed((setup as SetupState.Failed).message, onRetry = vm::start)
                me is ProfileLoad.Loading -> Loading("Loading your profile")
                profile == null -> ProfileSetup(vm = vm, busy = busy, onError = showError)
                settingsOpen -> BuddySettings(vm = vm, profile = profile, busy = busy, onError = showError)
                else -> Column(Modifier.fillMaxSize()) {
                    PrimaryTabRow(selectedTabIndex = tab) {
                        tabTitles.forEachIndexed { i, t ->
                            Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) })
                        }
                    }
                    when (tab) {
                        0 -> BuddiesTab(vm = vm, me = profile, onAdd = { showAddSheet = true })
                        1 -> FeedTab(vm = vm, me = profile, onAdd = { showAddSheet = true })
                        else -> ReflectionTab(vm = vm, onAdd = { showAddSheet = true })
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp))
        }
    }

    if (showAddSheet && ready) {
        AddBuddySheet(vm = vm, initialCode = joinCode.orEmpty(), onDismiss = { showAddSheet = false; vm.clearInvite() })
    }

    BuddyAccountDialogs(vm = vm, onError = showError)

    pending?.let { p ->
        BuddySafetyDialog(
            countryCode = country,
            onSupport = { vm.cancelPendingSend(); onNavigate(Routes.RESOURCES) },
            onSendAnyway = vm::confirmPendingSend,
            onEdit = vm::cancelPendingSend,
            what = if (p is PendingSend.ReflectionAnswer) "reflection" else "message",
        )
    }
}

@Composable
internal fun Loading(text: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator()
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
internal fun CenteredMessage(modifier: Modifier, text: String) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun SetupFailed(message: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Filled.WifiOff, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("We couldn't connect to Buddies", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(message, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        Text(
            "Everything else in Leave Smoke works offline. Buddies needs a connection the first time.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onRetry, modifier = Modifier.fillMaxWidth().widthIn(max = 420.dp)) { Text("Try again") }
    }
}
