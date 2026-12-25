package com.example.data.local

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lightweight, synchronous-read persistent app preferences for theme mode and font scaling.
 * Defaults strictly to Light Mode (isDarkMode = false) and 1.0x font scale on first launch.
 */
class AppPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _isDarkMode = MutableStateFlow(prefs.getBoolean(KEY_DARK_MODE, false))
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    private val _fontScale = MutableStateFlow(
        prefs.getFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE).coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
    )
    val fontScale: StateFlow<Float> = _fontScale.asStateFlow()

    fun setDarkMode(enabled: Boolean) {
        if (_isDarkMode.value == enabled && prefs.contains(KEY_DARK_MODE)) return
        prefs.edit().putBoolean(KEY_DARK_MODE, enabled).apply()
        _isDarkMode.value = enabled
    }

    fun toggleDarkMode(): Boolean {
        val next = !_isDarkMode.value
        setDarkMode(next)
        return next
    }

    fun setFontScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
        // Round to 2 decimal places for smooth, stable state updates
        val rounded = kotlin.math.round(clamped * 100f) / 100f
        prefs.edit().putFloat(KEY_FONT_SCALE, rounded).apply()
        _fontScale.value = rounded
    }

    fun resetFontScale() {
        setFontScale(DEFAULT_FONT_SCALE)
    }

    companion object {
        const val PREFS_NAME = "nahbal_app_preferences"
        const val KEY_DARK_MODE = "dark_mode_enabled"
        const val KEY_FONT_SCALE = "app_font_scale"
        const val DEFAULT_FONT_SCALE = 1.0f
        const val MIN_FONT_SCALE = 0.85f
        const val MAX_FONT_SCALE = 1.40f
    }
}
