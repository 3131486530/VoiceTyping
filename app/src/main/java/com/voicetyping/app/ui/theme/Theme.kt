package com.voicetyping.app.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val BrandTeal = Color(0xFF2C6E63)
private val BrandTealLight = Color(0xFF4E9C8F)
private val PaperLight = Color(0xFFFBFAF7)
private val PaperDark = Color(0xFF16181A)

private val LightColors = lightColorScheme(
    primary = BrandTeal,
    secondary = BrandTealLight,
    background = PaperLight,
    surface = Color(0xFFFFFFFF),
    onBackground = Color(0xFF1F2328),
    onSurface = Color(0xFF1F2328),
)

private val DarkColors = darkColorScheme(
    primary = BrandTealLight,
    secondary = BrandTeal,
    background = PaperDark,
    surface = Color(0xFF1E2124),
    onBackground = Color(0xFFE6E8EA),
    onSurface = Color(0xFFE6E8EA),
)

@Composable
fun VoiceTypingTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
