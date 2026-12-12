package com.hyperglass.ui.theme

import com.hyperglass.ui.util.AppCard
import com.hyperglass.ui.util.firstCard
import com.hyperglass.ui.util.FoldUnder
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hyperglass.ui.R
import com.hyperglass.ui.util.PageScaffold
import top.yukonga.miuix.kmp.preference.SwitchPreference
import com.hyperglass.ui.util.AppDropdownPreference
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

/** A themed appearance page. Pass HyperThemeStore::save to persist changes. */
@Composable
fun HyperThemeSettingsPage(
    state: HyperThemeState,
    onStateChange: (HyperThemeState) -> Unit,
    onBack: () -> Unit,
) {
    HyperAppTheme(state) {
        ThemePageView(state, onStateChange, onBack)
    }
}

@Composable
private fun ThemePageView(
    state: HyperThemeState,
    onStateChange: (HyperThemeState) -> Unit,
    onBack: () -> Unit,
) {
    val os4Supported = isRuntimeShaderSupported()
    PageScaffold(
        title = stringResource(R.string.settings_theme),
        isBlurEnabled = state.isBlurEnabled,
        onBack = onBack,
    ) {
        item(key = "theme") {
            AppCard(
                modifier = Modifier.firstCard()
                    .padding(bottom = 12.dp)
            ) {
                Column {
                    // The whole app's look, and the first thing on the page because everything
                    // under it depends on the answer. Hidden where the device cannot render
                    // glass: an option that would silently do nothing is worse than no option.
                    if (os4Supported) {
                        val styles = listOf(
                            stringResource(R.string.ui_style_os4),
                            stringResource(R.string.ui_style_os3),
                        )
                        AppDropdownPreference(
                            title = stringResource(R.string.ui_style),
                            items = styles,
                            selectedIndex = if (state.useOs4Ui) 0 else 1,
                            onSelectedIndexChange = { onStateChange(state.copy(useOs4Ui = it == 0)) },
                        )
                    }
                    val modes = listOf(
                        stringResource(R.string.theme_system),
                        stringResource(R.string.theme_light),
                        stringResource(R.string.theme_dark),
                        stringResource(R.string.theme_monet_system),
                        stringResource(R.string.theme_monet_light),
                        stringResource(R.string.theme_monet_dark)
                    )
                    val modesEnum = listOf(
                        ColorSchemeMode.System,
                        ColorSchemeMode.Light,
                        ColorSchemeMode.Dark,
                        ColorSchemeMode.MonetSystem,
                        ColorSchemeMode.MonetLight,
                        ColorSchemeMode.MonetDark
                    )
                    val currentIndex =
                        modesEnum.indexOf(state.mode).takeIf { it >= 0 } ?: 0

                    AppDropdownPreference(
                        title = stringResource(R.string.theme_mode),
                        summary = modes[currentIndex],
                        items = modes,
                        selectedIndex = currentIndex,
                        onSelectedIndexChange = { onStateChange(state.copy(mode = modesEnum[it])) },
                    )

                    val presets = listOf(0, 0xFF3578F6.toInt(), 0xFF08785B.toInt(), 0xFF8054C2.toInt(), 0xFFC35B31.toInt())
                    val presetNames = listOf(
                        stringResource(R.string.accent_default),
                        stringResource(R.string.accent_blue),
                        stringResource(R.string.accent_teal),
                        stringResource(R.string.accent_purple),
                        stringResource(R.string.accent_orange),
                    )
                    val customAccent = state.accent !in presets
                    val accents = if (customAccent) presets + state.accent else presets
                    val accentNames = if (customAccent) presetNames + stringResource(R.string.accent_custom_name) else presetNames
                    val accentIndex = accents.indexOf(state.accent)
                    AppDropdownPreference(
                        title = stringResource(R.string.accent_title),
                        summary = if (state.accent == 0) accentNames[accentIndex]
                            else stringResource(R.string.accent_custom, accentNames[accentIndex]),
                        items = accentNames,
                        selectedIndex = accentIndex,
                        onSelectedIndexChange = { onStateChange(state.copy(accent = accents[it])) },
                    )
                    if (os4Supported) {
                        SwitchPreference(
                            title = stringResource(R.string.dynamic_background),
                            summary = stringResource(R.string.dynamic_background_summary),
                            checked = state.dynamicBackground,
                            onCheckedChange = { onStateChange(state.copy(dynamicBackground = it)) },
                        )
                    }

                    // Only means something while OS4 is the interface being drawn.
                    if (os4Supported && state.useOs4Ui) {
                        SwitchPreference(
                            title = stringResource(R.string.glass_navigation),
                            checked = state.glassNavigation,
                            onCheckedChange = { onStateChange(state.copy(glassNavigation = it)) },
                        )
                        SwitchPreference(
                            title = stringResource(R.string.card_glass),
                            summary = stringResource(R.string.card_glass_summary),
                            checked = state.cardGlass,
                            onCheckedChange = { onStateChange(state.copy(cardGlass = it)) },
                        )
                    }

                    // The three switches below only describe the OS3 chrome, which OS4 replaces
                    // wholesale. Folded rather than disabled, and only folded while OS4 is what
                    // is actually drawn - off, they are exactly the switches they always were,
                    // values kept.
                    FoldUnder(!(state.useOs4Ui && os4Supported)) {
                        Column {
                            SwitchPreference(
                                title = stringResource(R.string.floating_navbar),
                                summary = stringResource(R.string.floating_navbar_summary),
                                checked = state.isFloatingNavbar,
                                onCheckedChange = { onStateChange(state.copy(isFloatingNavbar = it)) }
                            )

                            // Glass is a style of the floating bar, so the row for it only exists
                            // while that bar is the one on screen. Expanding rather than appearing
                            // keeps the card's height continuous - the switch below does not jump.
                            FoldUnder(state.isFloatingNavbar) {
                                SwitchPreference(
                                    title = stringResource(R.string.liquid_glass),
                                    summary = stringResource(R.string.liquid_glass_summary),
                                    checked = state.isLiquidGlass,
                                    onCheckedChange = { onStateChange(state.copy(isLiquidGlass = it)) }
                                )
                            }

                            SwitchPreference(
                                title = stringResource(R.string.blur_enabled),
                                summary = stringResource(R.string.blur_enabled_summary),
                                checked = state.isBlurEnabled,
                                onCheckedChange = { onStateChange(state.copy(isBlurEnabled = it)) }
                            )
                        }
                    }
                }
            }
        }
    }
}
