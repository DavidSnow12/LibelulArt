package com.animation.libelulart.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val DarkColorScheme = darkColorScheme(
    primary = AccentPink,
    onPrimary = TextPrimaryDark,
    primaryContainer = AccentPinkDark,
    onPrimaryContainer = TextPrimaryDark,
    secondary = AccentPinkLight,
    onSecondary = TextPrimaryDark,
    background = DarkBackground,
    onBackground = TextPrimaryDark,
    surface = DarkSurface,
    onSurface = TextPrimaryDark,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = TextSecondaryDark,
    outline = DividerColor,
    outlineVariant = TimelineFrameBorder
)

private val LightColorScheme = lightColorScheme(
    primary = AccentPink,
    onPrimary = TextPrimaryLight,
    primaryContainer = AccentPinkLight,
    onPrimaryContainer = Color.White,
    secondary = AccentPink,
    onSecondary = TextPrimaryLight,
    background = LightBackground,
    onBackground = TextPrimaryLight,
    surface = LightSurface,
    onSurface = TextPrimaryLight,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = TextSecondaryLight,
    outline = DividerColor,
    outlineVariant = TimelineFrameBorder
)

/**
 * Sprint0 U-3: Material You dynamic color opt-in. On Android 12+ (API 31, S)
 * the system derives color schemes from the user's wallpaper. We surface a
 * `dynamicColor: Boolean = true` parameter so a future AppSettings sheet
 * (U-18) can let the user opt out and force the brand palette. Below API 31
 * we always fall back to the brand `DarkColorScheme`/`LightColorScheme`.
 *
 * The Compose `dynamicLightColorScheme` / `dynamicDarkColorScheme` APIs are
 * declared stable in Material3 but gated by `Build.VERSION.SDK_INT >= S`
 * at the call site, so the conditional branch is fully resolvable on
 * minSdk=29 without needing `@RequiresApi` annotations (no class loader
 * loads the dynamic-branch constant class on pre-S devices because the
 * dead branch is never executed).
 */
/**
 * Sprint4 U-2 / U-7: theme + accessibility wrapper.
 * [forceDark] null = follow system; true/false = force brand dark/light.
 */
@Composable
fun LibelulArtTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    highContrast: Boolean = false,
    fontScaleBoost: Float = 1f,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val supportsDynamic = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val baseScheme = when {
        supportsDynamic && darkTheme -> dynamicDarkColorScheme(context)
        supportsDynamic && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    // Sprint4 U-7: boost contrast by darkening/lightening surfaces and on-surface.
    val colorScheme = if (highContrast) {
        baseScheme.copy(
            onBackground = if (darkTheme) Color.White else Color.Black,
            onSurface = if (darkTheme) Color.White else Color.Black,
            onSurfaceVariant = if (darkTheme) Color(0xFFE0E0E0) else Color(0xFF1A1A1A),
            outline = if (darkTheme) Color(0xFFB0B0B0) else Color(0xFF404040)
        )
    } else {
        baseScheme
    }

    val resolvedBackground = colorScheme.background

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            @Suppress("DEPRECATION")
            window.statusBarColor = resolvedBackground.toArgb()
            @Suppress("DEPRECATION")
            window.navigationBarColor = resolvedBackground.toArgb()
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }

    val baseTypography = Typography
    val scaledTypography = if (fontScaleBoost > 1.001f) {
        baseTypography.copy(
            bodyLarge = baseTypography.bodyLarge.copy(
                fontSize = baseTypography.bodyLarge.fontSize * fontScaleBoost
            ),
            bodyMedium = baseTypography.bodyMedium.copy(
                fontSize = baseTypography.bodyMedium.fontSize * fontScaleBoost
            ),
            bodySmall = baseTypography.bodySmall.copy(
                fontSize = baseTypography.bodySmall.fontSize * fontScaleBoost
            ),
            labelLarge = baseTypography.labelLarge.copy(
                fontSize = baseTypography.labelLarge.fontSize * fontScaleBoost
            ),
            labelMedium = baseTypography.labelMedium.copy(
                fontSize = baseTypography.labelMedium.fontSize * fontScaleBoost
            ),
            labelSmall = baseTypography.labelSmall.copy(
                fontSize = baseTypography.labelSmall.fontSize * fontScaleBoost
            ),
            titleMedium = baseTypography.titleMedium.copy(
                fontSize = baseTypography.titleMedium.fontSize * fontScaleBoost
            ),
            titleSmall = baseTypography.titleSmall.copy(
                fontSize = baseTypography.titleSmall.fontSize * fontScaleBoost
            )
        )
    } else {
        baseTypography
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = scaledTypography,
        content = content
    )
}