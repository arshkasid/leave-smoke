package com.leavesmoke.app.feature.journal

import androidx.compose.runtime.Composable
import com.leavesmoke.app.ui.components.PlaceholderScreen

@Composable
fun JournalEditorScreen(entryId: Long?, cravingId: Long?, slipId: Long?, promptId: String?, onBack: () -> Unit, onNavigate: (String) -> Unit) {
    PlaceholderScreen("Journal entry", onBack)
}
