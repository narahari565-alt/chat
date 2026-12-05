package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

private val ChatSyncDarkColorScheme = darkColorScheme(
    primary = ElectricTeal,
    onPrimary = ObsidianBg,
    primaryContainer = Color(0xFF003D31),
    onPrimaryContainer = Color(0xFF70FFE1),
    secondary = CobaltSky,
    onSecondary = ObsidianBg,
    secondaryContainer = Color(0xFF142F4D),
    onSecondaryContainer = Color(0xFFB3DAFF),
    tertiary = CoralPulse,
    onTertiary = Color.White,
    background = ObsidianBg,
    onBackground = IceWhite,
    surface = ObsidianSurface,
    onSurface = IceWhite,
    surfaceVariant = ObsidianSurfaceElevated,
    onSurfaceVariant = MutedSlateText,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianSurfaceElevated,
    surfaceContainerHigh = ObsidianSurfaceHigh,
    outline = ObsidianOutline,
    error = CoralPulse,
    onError = Color.White
)

private val ChatSyncLightColorScheme = lightColorScheme(
    primary = DeepTealPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFFAEA),
    onPrimaryContainer = Color(0xFF00382B),
    secondary = CobaltBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E8FF),
    onSecondaryContainer = Color(0xFF0A2E5C),
    tertiary = CoralPulse,
    onTertiary = Color.White,
    background = DaylightBg,
    onBackground = CharcoalInk,
    surface = DaylightSurface,
    onSurface = CharcoalInk,
    surfaceVariant = DaylightSurfaceElevated,
    onSurfaceVariant = SlateSecondaryText,
    surfaceContainerLow = DaylightSurface,
    surfaceContainer = DaylightSurfaceElevated,
    surfaceContainerHigh = DaylightSurfaceHigh,
    outline = DaylightOutline,
    error = Color(0xFFD32F2F),
    onError = Color.White
)

val ChatSyncShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun ChatSyncTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colorScheme = if (isDark) ChatSyncDarkColorScheme else ChatSyncLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(isDark) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ChatSyncTypography,
        shapes = ChatSyncShapes,
        content = content
    )
}
