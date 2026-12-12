package com.hyperglass.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

data class HyperThemeState(
    val mode: ColorSchemeMode = ColorSchemeMode.System,
    /** ARGB key color. Zero uses the selected theme's palette. */
    val accent: Int = 0,
    val isFloatingNavbar: Boolean = true,
    val isLiquidGlass: Boolean = true,
    val isBlurEnabled: Boolean = true,
    val useOs4Ui: Boolean = true,
    val cardGlass: Boolean = true,
    val glassNavigation: Boolean = true,
    val dynamicBackground: Boolean = true,
) {
    internal val keyColor get() = if (accent == 0) null else Color(accent)
}

/** All instances in the app use the same preferences, including HyperThemeActivity. */
class HyperThemeStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    fun initializeMode(mode: ColorSchemeMode) {
        if (!prefs.contains("theme_mode")) prefs.edit { putString("theme_mode", mode.name) }
    }

    fun load(): HyperThemeState = with(prefs) {
        val modeName = getString("theme_mode", null)
        HyperThemeState(
            mode = ColorSchemeMode.entries.firstOrNull { it.name == modeName } ?: ColorSchemeMode.System,
            accent = getInt("accent", 0),
            isFloatingNavbar = getBoolean("floating_navbar", true),
            isLiquidGlass = getBoolean("liquid_glass", true),
            isBlurEnabled = getBoolean("blur_enabled", true),
            useOs4Ui = getBoolean("os4_ui", true),
            cardGlass = getBoolean("card_glass", true),
            glassNavigation = getBoolean("glass_navigation", true),
            dynamicBackground = getBoolean("dynamic_background", true),
        )
    }

    fun save(state: HyperThemeState) = prefs.edit {
        putString("theme_mode", state.mode.name)
        putInt("accent", state.accent)
        putBoolean("floating_navbar", state.isFloatingNavbar)
        putBoolean("liquid_glass", state.isLiquidGlass)
        putBoolean("blur_enabled", state.isBlurEnabled)
        putBoolean("os4_ui", state.useOs4Ui)
        putBoolean("card_glass", state.cardGlass)
        putBoolean("glass_navigation", state.glassNavigation)
        putBoolean("dynamic_background", state.dynamicBackground)
    }

    @Composable
    fun rememberState(): State<HyperThemeState> {
        val state = remember(this) { mutableStateOf(load()) }
        DisposableEffect(this) {
            val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> state.value = load() }
            prefs.registerOnSharedPreferenceChangeListener(listener)
            state.value = load()
            onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        return state
    }
}
