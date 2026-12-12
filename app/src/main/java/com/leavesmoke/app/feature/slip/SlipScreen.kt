package com.leavesmoke.app.feature.slip

import androidx.compose.runtime.Composable
import com.leavesmoke.app.ui.components.PlaceholderScreen

@Composable
fun SlipScreen(cravingId: Long?, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    PlaceholderScreen("Log a slip", onBack)
}
