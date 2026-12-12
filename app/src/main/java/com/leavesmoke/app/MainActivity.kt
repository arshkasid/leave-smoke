package com.leavesmoke.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.fragment.app.FragmentActivity
import com.leavesmoke.app.security.AppLockGate
import com.leavesmoke.app.ui.nav.AppNavHost
import com.leavesmoke.app.ui.theme.LeaveSmokeTheme

class MainActivity : FragmentActivity() {
    /** Route requested by a notification, widget or shortcut via the [EXTRA_ROUTE] extra. */
    private val pendingRoute = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingRoute.value = intent?.getStringExtra(EXTRA_ROUTE)
        val container = (application as LeaveSmokeApp).container
        setContent {
            LeaveSmokeTheme {
                val prefs by container.prefsStore.prefs.collectAsState(initial = null)
                val p = prefs
                if (p != null) {
                    val route by remember { pendingRoute }
                    AppLockGate(this) {
                        AppNavHost(onboarded = p.onboarded, startRoute = route)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingRoute.value = intent.getStringExtra(EXTRA_ROUTE)
    }

    companion object {
        const val EXTRA_ROUTE = "route"

        fun intent(context: android.content.Context, route: String? = null): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                if (route != null) putExtra(EXTRA_ROUTE, route)
            }
    }
}
