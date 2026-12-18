package com.example.ui.theme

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

private val AegisDarkColorScheme = darkColorScheme(
    primary = AegisEmeraldBright,
    onPrimary = Color(0xFF032318),
    primaryContainer = AegisEmeraldContainerDark,
    onPrimaryContainer = Color(0xFFA7F3D0),
    secondary = AegisCyanBright,
    onSecondary = Color(0xFF04222D),
    secondaryContainer = AegisCyanContainerDark,
    onSecondaryContainer = Color(0xFFA5F3FC),
    tertiary = AegisAmber,
    onTertiary = Color(0xFF2B1700),
    tertiaryContainer = AegisAmberContainerDark,
    onTertiaryContainer = Color(0xFFFDE68A),
    error = AegisCrimson,
    onError = Color(0xFFFFFFFF),
    errorContainer = AegisCrimsonContainerDark,
    onErrorContainer = Color(0xFFFECACA),
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceMuted,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = DarkSurfaceElevated,
    outline = DarkOutline,
    outlineVariant = DarkOutline.copy(alpha = 0.5f)
)

private val AegisLightColorScheme = lightColorScheme(
    primary = AegisEmeraldDark,
    onPrimary = Color.White,
    primaryContainer = AegisEmeraldContainerLight,
    onPrimaryContainer = Color(0xFF022C22),
    secondary = Color(0xFF0E7490),
    onSecondary = Color.White,
    secondaryContainer = AegisCyanContainerLight,
    onSecondaryContainer = Color(0xFF083344),
    tertiary = Color(0xFFB45309),
    onTertiary = Color.White,
    tertiaryContainer = AegisAmberContainerLight,
    onTertiaryContainer = Color(0xFF451A03),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = AegisCrimsonContainerLight,
    onErrorContainer = Color(0xFF7F1D1D),
    background = LightBackground,
    onBackground = LightOnSurface,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceMuted,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFDCE6F0),
    outline = LightOutline,
    outlineVariant = LightOutline.copy(alpha = 0.6f)
)

@Composable
fun AegisLensTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> AegisDarkColorScheme
        else -> AegisLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AegisTypography,
        shapes = AegisShapes,
        content = content
    )
}
