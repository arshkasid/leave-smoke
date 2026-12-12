package com.leavesmoke.app.buddy

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Gets a Google ID token from Credential Manager, then hands it to [action]. */
private class GoogleTokenLauncher(
    val available: Boolean,
    val launch: (action: (String) -> Unit) -> Unit,
)

@Composable
private fun rememberGoogleTokenLauncher(onError: (String) -> Unit): GoogleTokenLauncher {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clientId = remember { GoogleAccountLinker.webClientId(context) }
    return remember(clientId) {
        GoogleTokenLauncher(available = clientId != null) { action ->
            val id = clientId
            if (id != null) scope.launch {
                try {
                    action(GoogleAccountLinker.requestIdToken(context, id))
                } catch (_: GoogleAccountLinker.Cancelled) {
                    // Picker closed: nothing to do.
                } catch (e: Exception) {
                    onError(BuddyErrors.friendly(e))
                }
            }
        }
    }
}

// ====================================================================== First-time setup

@Composable
internal fun ProfileSetup(vm: BuddiesViewModel, busy: Boolean, onError: (String) -> Unit) {
    val localName by vm.localName.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    var nameTouched by rememberSaveable { mutableStateOf(false) }
    var emoji by rememberSaveable { mutableStateOf(BuddyLogic.AVATAR_EMOJIS[0]) }
    var sharing by remember { mutableStateOf(SharingSettings()) }
    val google = rememberGoogleTokenLauncher(onError)

    LaunchedEffect(localName) { if (!nameTouched && name.isBlank()) name = localName.take(BuddyLogic.MAX_NAME) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Quit together", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Buddies lets a few friends you trust cheer you on, see your streak and send strength when a craving hits.",
            style = MaterialTheme.typography.bodyLarge,
        )
        PrivacyNotes()

        Text("Your buddy profile", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(BuddyLogic.MAX_NAME); nameTouched = true },
            label = { Text("Name your buddies will see") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Pick an avatar", style = MaterialTheme.typography.labelLarge)
        EmojiPicker(selected = emoji, onSelect = { emoji = it })

        Text("What to share", style = MaterialTheme.typography.titleMedium)
        SharingSwitches(sharing, enabled = true, onChange = { sharing = it })

        Button(
            onClick = { vm.saveProfile(name, emoji, sharing) },
            enabled = !busy && name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Start with Buddies") }

        if (google.available) {
            OutlinedButton(onClick = { google.launch { vm.restoreWithGoogle(it) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Used Buddies before? Restore with Google")
            }
        }
    }
}

@Composable
private fun PrivacyNotes() {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrivacyLine(Icons.Filled.Lock, "Your journal, notes and cravings never leave your phone.")
            PrivacyLine(Icons.Filled.Visibility, "Buddies only see what you switch on below. You can change it any time.")
            PrivacyLine(Icons.Filled.Shield, "No contact upload and no public search. People join only with your code.")
        }
    }
}

@Composable
private fun PrivacyLine(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun EmojiPicker(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BuddyLogic.AVATAR_EMOJIS.forEach { e ->
            val isSelected = e == selected
            Box(
                Modifier
                    .size(48.dp)
                    .border(
                        width = if (isSelected) 3.dp else 1.dp,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape,
                    )
                    .selectable(selected = isSelected, onClick = { onSelect(e) }, role = Role.RadioButton)
                    .semantics { contentDescription = "Avatar $e" },
                contentAlignment = Alignment.Center,
            ) {
                Text(e, fontSize = 24.sp)
            }
        }
    }
}

@Composable
internal fun SharingSwitches(sharing: SharingSettings, enabled: Boolean, onChange: (SharingSettings) -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            SwitchRow("Share my streak", "Buddies see how many days you've been smoke-free.", sharing.streak, enabled) {
                onChange(sharing.copy(streak = it))
            }
            SwitchRow("Share milestones", "Post health milestones to your buddies' feed.", sharing.milestones, enabled) {
                onChange(sharing.copy(milestones = it))
            }
            SwitchRow("Share slips", "Let buddies know when you slip, so they can help you get back on track.", sharing.slips, enabled) {
                onChange(sharing.copy(slips = it))
            }
            SwitchRow("Craving SOS", "Ping your buddies for strength during a craving.", sharing.sos, enabled) {
                onChange(sharing.copy(sos = it))
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

// ====================================================================== Profile and privacy

@Composable
internal fun BuddySettings(vm: BuddiesViewModel, profile: BuddyProfile, busy: Boolean, onError: (String) -> Unit) {
    val auth by vm.auth.collectAsStateWithLifecycle()
    var name by rememberSaveable(profile.displayName) { mutableStateOf(profile.displayName) }
    var emoji by rememberSaveable(profile.emoji) { mutableStateOf(profile.emoji) }
    var confirmDelete by remember { mutableStateOf(false) }
    val google = rememberGoogleTokenLauncher(onError)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Your profile", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(BuddyLogic.MAX_NAME) },
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        EmojiPicker(selected = emoji, onSelect = { emoji = it })
        val changed = BuddyLogic.cleanName(name) != profile.displayName || emoji != profile.emoji
        Button(
            onClick = { vm.saveProfile(name, emoji, profile.sharing) },
            enabled = !busy && changed && name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Save profile") }

        Text("What to share", style = MaterialTheme.typography.titleMedium)
        SharingSwitches(profile.sharing, enabled = !busy, onChange = vm::updateSharing)
        Text(
            "Your journal never syncs. Turning off streak sharing removes your dates from your profile.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Text("Keep your buddies", style = MaterialTheme.typography.titleMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val a = auth
                when {
                    a?.googleLinked == true -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(10.dp))
                        Text(
                            if (a.email.isNullOrBlank()) "Linked to your Google account" else "Linked to ${a.email}",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    google.available -> {
                        Text(
                            "Right now your Buddies account lives only on this phone. Link a Google account so your buddies " +
                                "are still here if you reinstall or switch phones.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        OutlinedButton(onClick = { google.launch(vm::linkGoogle) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                            Text("Link Google account")
                        }
                    }
                    else -> {
                        Text(
                            "Right now your Buddies account lives only on this phone, so reinstalling the app means inviting your buddies again.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            "Google linking will be available soon",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Text("Delete Buddies account", style = MaterialTheme.typography.titleMedium)
        Text(
            "Removes your profile, leaves all your buddies, clears your shared feeds and deletes your Buddies account. " +
                "Everything else in the app stays on your phone.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(
            onClick = { confirmDelete = true },
            enabled = !busy,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Filled.DeleteForever, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Delete my Buddies account")
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete your Buddies account?",
            text = "Your buddies will no longer see you, and your shared feeds and reflections will be deleted. This can't be undone. " +
                "Your quit progress and journal on this phone are not affected.",
            confirm = "Delete",
            onConfirm = { confirmDelete = false; vm.deleteAccount() },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Account dialogs that must survive the profile disappearing mid-flow (for example during deletion). */
@Composable
internal fun BuddyAccountDialogs(vm: BuddiesViewModel, onError: (String) -> Unit) {
    val googleInUse by vm.googleInUse.collectAsStateWithLifecycle()
    val needsReauth by vm.needsReauth.collectAsStateWithLifecycle()
    val google = rememberGoogleTokenLauncher(onError)
    if (googleInUse != null) {
        AlertDialog(
            onDismissRequest = vm::dismissGoogleInUse,
            title = { Text("This Google account already has Buddies") },
            text = {
                Text(
                    "You can switch to that account to get those buddies back. The Buddies account on this phone, " +
                        "and any buddies added to it, will be removed.",
                )
            },
            confirmButton = { TextButton(onClick = vm::switchToGoogleAccount) { Text("Switch account") } },
            dismissButton = { TextButton(onClick = vm::dismissGoogleInUse) { Text("Keep this one") } },
        )
    }
    if (needsReauth) {
        AlertDialog(
            onDismissRequest = vm::dismissReauth,
            title = { Text("Confirm with Google") },
            text = {
                Text("Your buddy data is already deleted. To finish removing the account, please confirm it's you with Google.")
            },
            confirmButton = {
                TextButton(onClick = { google.launch(vm::reauthAndDelete) }, enabled = google.available) { Text("Continue") }
            },
            dismissButton = { TextButton(onClick = vm::dismissReauth) { Text("Not now") } },
        )
    }
}
