package com.animation.libelulart.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Sprint4 U-18 / U-2 / U-7: global app preferences (theme, accessibility).
 * Backed by SharedPreferences; Compose observes via mutable state.
 */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    var themeMode by mutableStateOf(loadThemeMode())
        private set

    var dynamicColor by mutableStateOf(prefs.getBoolean(KEY_DYNAMIC_COLOR, true))
        private set

    var highContrast by mutableStateOf(prefs.getBoolean(KEY_HIGH_CONTRAST, false))
        private set

    /** Extra font scale multiplier for accessibility (1f = system, 1.15 = larger). */
    var fontScaleBoost by mutableStateOf(prefs.getFloat(KEY_FONT_SCALE, 1f).coerceIn(1f, 1.35f))
        private set

    var toolbarCompact by mutableStateOf(prefs.getBoolean(KEY_TOOLBAR_COMPACT, false))
        private set

    fun updateThemeMode(mode: ThemeMode) {
        themeMode = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    fun updateDynamicColor(enabled: Boolean) {
        dynamicColor = enabled
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
    }

    fun updateHighContrast(enabled: Boolean) {
        highContrast = enabled
        prefs.edit().putBoolean(KEY_HIGH_CONTRAST, enabled).apply()
    }

    fun updateFontScaleBoost(scale: Float) {
        fontScaleBoost = scale.coerceIn(1f, 1.35f)
        prefs.edit().putFloat(KEY_FONT_SCALE, fontScaleBoost).apply()
    }

    fun updateToolbarCompact(enabled: Boolean) {
        toolbarCompact = enabled
        prefs.edit().putBoolean(KEY_TOOLBAR_COMPACT, enabled).apply()
    }

    private fun loadThemeMode(): ThemeMode {
        val raw = prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.name)
        return runCatching { ThemeMode.valueOf(raw ?: ThemeMode.SYSTEM.name) }
            .getOrDefault(ThemeMode.SYSTEM)
    }

    enum class ThemeMode {
        SYSTEM,
        DARK,
        LIGHT
    }

    companion object {
        private const val PREFS = "libelulart_app_settings"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_DYNAMIC_COLOR = "dynamic_color"
        private const val KEY_HIGH_CONTRAST = "high_contrast"
        private const val KEY_FONT_SCALE = "font_scale_boost"
        private const val KEY_TOOLBAR_COMPACT = "toolbar_compact"
    }
}
