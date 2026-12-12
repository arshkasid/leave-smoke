package com.leavesmoke.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.leavesmoke.app.LeaveSmokeApp
import com.leavesmoke.app.MainActivity
import com.leavesmoke.app.domain.QuitStats
import com.leavesmoke.app.ui.nav.Routes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import androidx.glance.appwidget.updateAll as glanceUpdateAll

/** What the widget shows. Computed once per update. */
private sealed interface WidgetState {
    data object NotSetUp : WidgetState
    data class Countdown(val daysLeft: Long) : WidgetState
    data class Progress(val days: Long, val money: String) : WidgetState
}

class QuitWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = loadState(context)
        provideContent {
            GlanceTheme {
                WidgetContent(context, state)
            }
        }
    }

    private suspend fun loadState(context: Context): WidgetState {
        val container = (context.applicationContext as? LeaveSmokeApp)?.container ?: return WidgetState.NotSetUp
        return runCatching {
            val prefs = container.prefsStore.current()
            if (!prefs.onboarded || prefs.quitDateMillis <= 0L) return@runCatching WidgetState.NotSetUp
            val now = System.currentTimeMillis()
            if (now < prefs.quitDateMillis) {
                val left = (prefs.quitDateMillis - now + QuitStats.DAY - 1) / QuitStats.DAY
                return@runCatching WidgetState.Countdown(left)
            }
            val stats = QuitStats.compute(prefs, container.db.slipDao().all(), now)
            WidgetState.Progress(stats.days, stats.formatMoney())
        }.getOrDefault(WidgetState.NotSetUp)
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

        /** Redraws every placed instance of the widget. */
        suspend fun updateAll(context: Context) {
            QuitWidget().glanceUpdateAll(context.applicationContext)
        }

        /** Fire-and-forget variant for callers outside a coroutine. */
        fun requestUpdate(context: Context) {
            val app = context.applicationContext
            scope.launch { runCatching { updateAll(app) } }
        }
    }
}

@Composable
private fun WidgetContent(context: Context, state: WidgetState) {
    val openApp: Action = actionStartActivity(MainActivity.intent(context, Routes.HOME))
    val openSos: Action = actionStartActivity(MainActivity.intent(context, Routes.SOS))
    val colors = GlanceTheme.colors
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(12.dp)
            .clickable(openApp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            WidgetState.NotSetUp -> {
                Text("Leave Smoke", style = TextStyle(color = colors.onSurface, fontWeight = FontWeight.Bold, fontSize = 16.sp))
                Spacer(GlanceModifier.height(4.dp))
                Text("Tap to set up your quit plan", style = TextStyle(color = colors.onSurfaceVariant, fontSize = 13.sp))
            }
            is WidgetState.Countdown -> {
                Text("${state.daysLeft}", style = TextStyle(color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 34.sp))
                Text(
                    if (state.daysLeft == 1L) "day until quit day" else "days until quit day",
                    style = TextStyle(color = colors.onSurface, fontSize = 13.sp),
                )
            }
            is WidgetState.Progress -> {
                Text("${state.days}", style = TextStyle(color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 34.sp))
                Text(
                    if (state.days == 1L) "day smoke-free" else "days smoke-free",
                    style = TextStyle(color = colors.onSurface, fontSize = 13.sp),
                )
                Spacer(GlanceModifier.height(4.dp))
                Text("${state.money} saved", style = TextStyle(color = colors.onSurfaceVariant, fontSize = 13.sp))
            }
        }
        Spacer(GlanceModifier.height(8.dp))
        Button(
            text = "SOS craving",
            onClick = openSos,
            modifier = GlanceModifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                backgroundColor = colors.tertiary,
                contentColor = colors.onTertiary,
            ),
        )
    }
}

class QuitWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = QuitWidget()
}
