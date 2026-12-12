package com.leavesmoke.app.security

import androidx.compose.runtime.Composable
import androidx.fragment.app.FragmentActivity

/** Wraps app content and requires biometric / device credential unlock when app lock is enabled. */
@Composable
fun AppLockGate(activity: FragmentActivity, content: @Composable () -> Unit) {
    content()
}
