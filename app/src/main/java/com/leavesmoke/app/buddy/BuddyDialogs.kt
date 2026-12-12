package com.leavesmoke.app.buddy

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leavesmoke.app.feature.resources.ContactActions
import com.leavesmoke.app.feature.resources.SupportDirectory
import java.text.DateFormat
import java.util.Date

// ====================================================================== Add a buddy

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AddBuddySheet(vm: BuddiesViewModel, initialCode: String, onDismiss: () -> Unit) {
    val invite by vm.invite.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var code by rememberSaveable { mutableStateOf(BuddyLogic.normalizeCode(initialCode).take(BuddyLogic.CODE_LENGTH)) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Add a buddy", style = MaterialTheme.typography.titleLarge)
            Text(
                "Buddies see your name, emoji and what you choose to share. Never your journal, never your contacts.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // ---- Invite
            Text("Invite a friend", style = MaterialTheme.typography.titleMedium)
            val inv = invite
            if (inv == null) {
                Text("Create a code and send it to someone you trust. It works once, for 48 hours.")
                Button(onClick = vm::createInvite, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Create my invite code") }
            } else {
                Card(
                    Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                ) {
                    Column(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Your code", style = MaterialTheme.typography.labelLarge)
                        Text(
                            BuddyLogic.displayCode(inv.code),
                            fontSize = 44.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 4.sp,
                            modifier = Modifier.semantics { contentDescription = "Invite code " + inv.code.toCharArray().joinToString(" ") },
                        )
                        val until = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(inv.expiresAt))
                        Text("Works until $until", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Button(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, BuddyLogic.inviteShareText(inv.code))
                        try {
                            context.startActivity(Intent.createChooser(send, "Share your invite code"))
                        } catch (_: ActivityNotFoundException) {
                            // No share targets: the big code is still on screen to read out.
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Share code")
                }
                TextButton(onClick = vm::createInvite, enabled = !busy) { Text("Make a new code") }
            }

            HorizontalDivider()

            // ---- Join
            Text("Have a code?", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = code,
                onValueChange = { code = BuddyLogic.normalizeCode(it).take(BuddyLogic.CODE_LENGTH) },
                label = { Text("Friend's code") },
                placeholder = { Text("ABC234") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
                textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, letterSpacing = 3.sp),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { vm.join(code, onJoined = onDismiss) },
                enabled = !busy && code.length == BuddyLogic.CODE_LENGTH,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Join my friend") }
        }
    }
}

// ====================================================================== Small dialogs

@Composable
internal fun MessageDialog(title: String, onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(BuddyLogic.MAX_MESSAGE) },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    placeholder = { Text("You've got this. Ride the wave, it passes.") },
                    supportingText = { Text("${text.length} / ${BuddyLogic.MAX_MESSAGE}") },
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSend(text) }, enabled = text.isNotBlank()) { Text("Send") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(confirm)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

private val reportReasons = listOf(
    "Unkind or harassing messages",
    "Spam or advertising",
    "Encouraging me to smoke",
    "Something else",
)

@Composable
internal fun ReportDialog(name: String, onSubmit: (reason: String, alsoBlock: Boolean) -> Unit, onDismiss: () -> Unit) {
    var reason by rememberSaveable { mutableStateOf(reportReasons[0]) }
    var details by rememberSaveable { mutableStateOf("") }
    var block by rememberSaveable { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report $name") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("What's going on?", style = MaterialTheme.typography.bodyMedium)
                reportReasons.forEach { r ->
                    Row(
                        Modifier.fillMaxWidth().selectable(selected = reason == r, onClick = { reason = r }, role = Role.RadioButton),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = reason == r, onClick = null)
                        Spacer(Modifier.width(8.dp))
                        Text(r)
                    }
                }
                OutlinedTextField(
                    value = details,
                    onValueChange = { details = it.take(300) },
                    label = { Text("Details (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    Modifier.fillMaxWidth().selectable(selected = block, onClick = { block = !block }, role = Role.Checkbox),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = block, onCheckedChange = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Also remove and block $name")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val full = if (details.isBlank()) reason else "$reason: ${details.trim()}"
                onSubmit(full, block)
            }) { Text("Send report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Shown before sending text that may signal a crisis. Offers real help first; the person can still
 * send, because reaching out to a buddy can help too.
 */
@Composable
internal fun BuddySafetyDialog(
    countryCode: String,
    what: String,
    onSupport: () -> Unit,
    onSendAnyway: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val emergency = SupportDirectory.emergencyFor(countryCode)
    val crisis = SupportDirectory.crisisFor(countryCode)
    AlertDialog(
        onDismissRequest = onEdit,
        icon = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
        title = { Text("You don't have to face this alone") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Some of what you wrote sounds really painful. If you feel unsafe or might hurt yourself, please " +
                        "contact someone who can help right now. Your buddy cares, but they may not see this quickly.",
                )
                Button(
                    onClick = { ContactActions.dial(context, emergency.dial) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.LocalHospital, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Call emergency ${emergency.display}")
                }
                if (crisis != null) {
                    OutlinedButton(onClick = { ContactActions.dial(context, crisis.dial) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Call, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("${crisis.label}: ${crisis.display}")
                    }
                }
                OutlinedButton(onClick = onSupport, modifier = Modifier.fillMaxWidth()) { Text("See support options") }
                Text(
                    "You can still send your $what to your buddy.",
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Start,
                )
            }
        },
        confirmButton = { TextButton(onClick = onSendAnyway) { Text("Send to my buddy") } },
        dismissButton = { TextButton(onClick = onEdit) { Text("Not now") } },
    )
}
