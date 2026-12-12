package com.leavesmoke.app.security

import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.withResumed
import com.leavesmoke.app.LeaveSmokeApp
import com.leavesmoke.app.data.prefs.UserPrefs
import kotlinx.coroutines.launch

/** Wraps app content and requires biometric / device credential unlock when app lock is enabled. */
@Composable
fun AppLockGate(activity: FragmentActivity, content: @Composable () -> Unit) {
    val container = remember(activity) { (activity.application as LeaveSmokeApp).container }
    val prefs by remember(container) { container.prefsStore.prefs }.collectAsStateWithLifecycle(initialValue = null as UserPrefs?)
    val unlocked by AppLock.unlocked.collectAsStateWithLifecycle()
    remember { AppLock.installLifecycleObserver(); true }
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current

    val p = prefs
    val enabled = p?.appLockEnabled == true
    val locked = enabled && !unlocked

    // Hide app content from recents and screenshots while app lock is on.
    DisposableEffect(activity, enabled) {
        if (enabled) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { }
    }

    var error by remember { mutableStateOf<String?>(null) }

    fun prompt() {
        error = null
        AppLock.authenticate(
            activity = activity,
            title = "Unlock Leave Smoke",
            subtitle = "Use your fingerprint, face or screen lock",
            onSuccess = { AppLock.markUnlocked() },
            onError = { code, message ->
                when {
                    AppLock.isUnavailableError(code) && !AppLock.canAuthenticate(activity) -> {
                        // The phone no longer has any screen lock: never lock people out of their own data.
                        scope.launch { container.prefsStore.update { it.copy(appLockEnabled = false) } }
                        AppLock.markUnlocked()
                        Toast.makeText(activity, "App lock was turned off because this phone no longer has a screen lock.", Toast.LENGTH_LONG).show()
                    }
                    code == BiometricPrompt.ERROR_USER_CANCELED || code == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                        code == BiometricPrompt.ERROR_CANCELED -> error = null
                    else -> error = message
                }
            },
        )
    }

    LaunchedEffect(locked) {
        if (locked) {
            focus.clearFocus(force = true)
            if (!AppLock.canAuthenticate(activity)) {
                container.prefsStore.update { it.copy(appLockEnabled = false) }
                AppLock.markUnlocked()
                Toast.makeText(activity, "App lock was turned off because this phone no longer has a screen lock.", Toast.LENGTH_LONG).show()
            } else {
                activity.lifecycle.withResumed { prompt() }
            }
        }
    }

    if (p == null) {
        // Settings still loading: show nothing rather than flashing content.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        return
    }

    Box(Modifier.fillMaxSize()) {
        Box(if (locked) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
            content()
        }
        if (locked) {
            BackHandler { activity.moveTaskToBack(true) }
            LockScreen(error = error, onUnlock = ::prompt)
        }
    }
}

@Composable
private fun LockScreen(error: String?, onUnlock: () -> Unit) {
    Surface(
        Modifier
            .fillMaxSize()
            // Swallow touches so nothing underneath can be used while locked.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = {}),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(64.dp), tint = MaterialTheme.colorScheme.primary)
            Text("Leave Smoke is locked", style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
            Text(
                "Unlock to see your progress and journal. Your data is encrypted and stays on this phone.",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (error != null) {
                Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            }
            Button(onClick = onUnlock) {
                Icon(Icons.Filled.Lock, contentDescription = null)
                Text("  Unlock")
            }
        }
    }
}
