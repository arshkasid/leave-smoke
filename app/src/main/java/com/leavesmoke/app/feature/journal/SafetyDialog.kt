package com.leavesmoke.app.feature.journal

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.leavesmoke.app.domain.SafetyScanner
import com.leavesmoke.app.feature.resources.ContactActions
import com.leavesmoke.app.feature.resources.SupportDirectory

/**
 * Gentle support dialog shown after saving an entry whose text may signal distress or crisis.
 * The entry is always saved first; this only offers help.
 */
@Composable
fun SafetyDialog(
    level: SafetyScanner.Level,
    medical: Boolean,
    countryCode: String,
    onSupport: () -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val emergency = SupportDirectory.emergencyFor(countryCode)
    val crisis = SupportDirectory.crisisFor(countryCode)
    val isCrisis = level == SafetyScanner.Level.CRISIS
    AlertDialog(
        onDismissRequest = onClose,
        icon = { Icon(Icons.Filled.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary) },
        title = { Text(if (isCrisis) "You do not have to face this alone" else "Thank you for writing this down") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Your entry is saved.")
                when {
                    medical -> Text(
                        "If you have chest pain, trouble breathing or feel very unwell, please call emergency services now.",
                    )
                    isCrisis -> Text(
                        "Some of what you wrote sounds really painful. If you are thinking about harming yourself or feel unsafe, " +
                            "please reach out to someone right now. You deserve support.",
                    )
                    else -> Text(
                        "It sounds like things feel heavy at the moment. Talking to someone you trust, or a support line, " +
                            "can really help. Quitting is hard, and being kind to yourself matters.",
                    )
                }
                if (isCrisis || medical) {
                    Button(
                        onClick = { ContactActions.dial(context, emergency.dial) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.LocalHospital, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Call emergency ${emergency.display}")
                    }
                }
                if (crisis != null) {
                    OutlinedButton(onClick = { ContactActions.dial(context, crisis.dial) }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Call, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("${crisis.label}: ${crisis.display}")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSupport) { Text("See support options") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Close") } },
    )
}
