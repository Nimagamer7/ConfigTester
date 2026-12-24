package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Immutable
data class RadarColors(
    val online: Color,
    val onlineContainer: Color,
    val onOnlineContainer: Color,
    val medium: Color,
    val mediumContainer: Color,
    val onMediumContainer: Color,
    val offline: Color,
    val offlineContainer: Color,
    val onOfflineContainer: Color,
    val cardBorder: Color,
    val monoMuted: Color
)

private val DarkRadarColors = RadarColors(
    online = EmeraldSignal,
    onlineContainer = EmeraldContainer,
    onOnlineContainer = OnEmeraldContainer,
    medium = AmberWarn,
    mediumContainer = AmberContainer,
    onMediumContainer = OnAmberContainer,
    offline = RoseOffline,
    offlineContainer = RoseContainer,
    onOfflineContainer = OnRoseContainer,
    cardBorder = SlateBorder,
    monoMuted = DarkTextSecondary
)

private val LightRadarColors = RadarColors(
    online = LightSecondary,
    onlineContainer = LightSecondaryContainer,
    onOnlineContainer = LightOnSecondaryContainer,
    medium = LightTertiary,
    mediumContainer = LightTertiaryContainer,
    onMediumContainer = LightOnTertiaryContainer,
    offline = LightError,
    offlineContainer = LightErrorContainer,
    onOfflineContainer = LightOnErrorContainer,
    cardBorder = LightBorder,
    monoMuted = LightTextSecondary
)

val LocalRadarColors = staticCompositionLocalOf { DarkRadarColors }

private val DarkColorScheme = darkColorScheme(
    primary = CyanPulse,
    onPrimary = Color(0xFF04222A),
    primaryContainer = CyanContainer,
    onPrimaryContainer = OnCyanContainer,
    secondary = EmeraldSignal,
    onSecondary = Color(0xFF032117),
    secondaryContainer = EmeraldContainer,
    onSecondaryContainer = OnEmeraldContainer,
    tertiary = AmberWarn,
    onTertiary = Color(0xFF2B1F02),
    tertiaryContainer = AmberContainer,
    onTertiaryContainer = OnAmberContainer,
    error = RoseOffline,
    onError = Color(0xFF330815),
    errorContainer = RoseContainer,
    onErrorContainer = OnRoseContainer,
    background = MidnightCanvas,
    onBackground = DarkTextPrimary,
    surface = SlateSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = SlateSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    outline = SlateBorder,
    outlineVariant = SlateBorder.copy(alpha = 0.6f)
)

private val LightColorScheme = lightColorScheme(
    primary = LightPrimary,
    onPrimary = Color.White,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = Color.White,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    onTertiary = Color.White,
    tertiaryContainer = LightTertiaryContainer,
    onTertiaryContainer = LightOnTertiaryContainer,
    error = LightError,
    onError = Color.White,
    errorContainer = LightErrorContainer,
    onErrorContainer = LightOnErrorContainer,
    background = LightCanvas,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    outline = LightBorder,
    outlineVariant = LightBorder.copy(alpha = 0.7f)
)

private val PingYabShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun PingYabTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val radarColors = if (darkTheme) DarkRadarColors else LightRadarColors
    val view = LocalView.current

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalRadarColors provides radarColors
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = PingYabTypography,
            shapes = PingYabShapes,
            content = content
        )
    }
}
