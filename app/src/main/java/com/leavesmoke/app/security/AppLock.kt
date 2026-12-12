package com.leavesmoke.app.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pure re-lock rule, kept separate so it can be unit tested. */
object RelockPolicy {
    const val TIMEOUT_MS = 30_000L

    /** True when the app was in the background for longer than the timeout. */
    fun shouldRelock(backgroundedAt: Long, now: Long, timeoutMs: Long = TIMEOUT_MS): Boolean =
        backgroundedAt > 0L && now - backgroundedAt > timeoutMs
}

/**
 * Process-wide app lock state. Starts locked on every cold start; [AppLockGate] shows the lock screen
 * while the lock is enabled in prefs and [unlocked] is false.
 */
object AppLock {
    private val _unlocked = MutableStateFlow(false)
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    @Volatile private var backgroundedAt = 0L
    private var observerInstalled = false
    private var prompting = false

    fun markUnlocked() { _unlocked.value = true }
    fun lock() { _unlocked.value = false }

    /** Registers the background/foreground observer once per process. Must be called on the main thread. */
    fun installLifecycleObserver() {
        if (observerInstalled) return
        observerInstalled = true
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                // The system credential screen can briefly push the app to the background; ignore that.
                if (!prompting) backgroundedAt = System.currentTimeMillis()
            }

            override fun onStart(owner: LifecycleOwner) {
                if (RelockPolicy.shouldRelock(backgroundedAt, System.currentTimeMillis())) lock()
                backgroundedAt = 0L
            }
        })
    }

    private fun canUse(context: Context, authenticators: Int): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    private fun isDeviceSecure(context: Context): Boolean =
        (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceSecure == true

    /** True when the phone has a biometric or a screen lock (PIN, pattern, password) that can unlock the app. */
    fun canAuthenticate(context: Context): Boolean =
        canUse(context, BIOMETRIC_WEAK or DEVICE_CREDENTIAL) || canUse(context, BIOMETRIC_WEAK) || isDeviceSecure(context)

    /**
     * Shows the system authentication prompt. Uses biometrics or the device PIN/pattern/password.
     * On API 26-29 (where some authenticator combinations are restricted) it falls back to
     * biometrics with a cancel button if the combined mode is not available.
     */
    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String?,
        onSuccess: () -> Unit,
        onError: (code: Int, message: String) -> Unit,
    ) {
        val combined = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        val builder = BiometricPrompt.PromptInfo.Builder().setTitle(title)
        if (subtitle != null) builder.setSubtitle(subtitle)
        when {
            // API 30+ supports the combination everywhere. On 26-29 use it when the library reports it
            // usable, or when there is no biometric (screen lock only).
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R || canUse(activity, combined) || !canUse(activity, BIOMETRIC_WEAK) -> {
                builder.setAllowedAuthenticators(combined)
            }
            else -> {
                builder.setAllowedAuthenticators(BIOMETRIC_WEAK)
                builder.setNegativeButtonText("Cancel")
            }
        }
        val info = try {
            builder.build()
        } catch (e: IllegalArgumentException) {
            // Combination rejected on this API level: fall back to the deprecated credential flag.
            @Suppress("DEPRECATION")
            BiometricPrompt.PromptInfo.Builder().setTitle(title).apply { if (subtitle != null) setSubtitle(subtitle) }
                .setDeviceCredentialAllowed(true).build()
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    prompting = false
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    prompting = false
                    onError(errorCode, errString.toString())
                }
            },
        )
        prompting = true
        try {
            prompt.authenticate(info)
        } catch (e: Exception) {
            prompting = false
            onError(BiometricPrompt.ERROR_VENDOR, e.message ?: "Authentication is not available")
        }
    }

    /** Errors meaning the phone can no longer authenticate at all (e.g. the screen lock was removed). */
    fun isUnavailableError(code: Int): Boolean =
        code == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL || code == BiometricPrompt.ERROR_HW_NOT_PRESENT
}
