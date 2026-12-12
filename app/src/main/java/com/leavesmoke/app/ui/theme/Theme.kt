package com.leavesmoke.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

val Leaf = Color(0xFF2E7D5B)
val LeafLight = Color(0xFF8FD3B0)
val Sky = Color(0xFF3B6EA8)
val Ember = Color(0xFFE07A3F)
val Danger = Color(0xFFC6423A)

private val LightColors = lightColorScheme(
    primary = Leaf, onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEFDC), onPrimaryContainer = Color(0xFF00210F),
    secondary = Sky, onSecondary = Color.White,
    secondaryContainer = Color(0xFFD5E3FF), onSecondaryContainer = Color(0xFF001C3B),
    tertiary = Ember, onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDBCB), onTertiaryContainer = Color(0xFF341100),
    error = Danger,
    background = Color(0xFFF7FBF8), surface = Color(0xFFF7FBF8),
)

private val DarkColors = darkColorScheme(
    primary = LeafLight, onPrimary = Color(0xFF00391F),
    primaryContainer = Color(0xFF0F5235), onPrimaryContainer = Color(0xFFCDEFDC),
    secondary = Color(0xFFA7C8FF), onSecondary = Color(0xFF003060),
    secondaryContainer = Color(0xFF1F4878), onSecondaryContainer = Color(0xFFD5E3FF),
    tertiary = Color(0xFFFFB690), onTertiary = Color(0xFF552100),
    tertiaryContainer = Color(0xFF783100), onTertiaryContainer = Color(0xFFFFDBCB),
    error = Color(0xFFFFB4AB),
    background = Color(0xFF101413), surface = Color(0xFF101413),
)

@Composable
fun LeaveSmokeTheme(dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}
