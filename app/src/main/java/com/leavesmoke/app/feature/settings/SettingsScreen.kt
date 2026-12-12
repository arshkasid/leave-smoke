package com.leavesmoke.app.feature.settings

import androidx.compose.runtime.Composable
import com.leavesmoke.app.ui.components.PlaceholderScreen

@Composable
fun SettingsScreen(onBack: () -> Unit, onNavigate: (String) -> Unit) {
    PlaceholderScreen("Settings", onBack)
}
