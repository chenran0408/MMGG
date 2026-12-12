package com.hyperglass.ui.theme

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class HyperThemeStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()

    @Test fun defaultsMatchReference() {
        assertEquals(HyperThemeState(), HyperThemeStore(context).load())
    }

    @Test fun everySettingSurvivesReopeningTheStore() {
        val expected = HyperThemeState(
            mode = ColorSchemeMode.MonetDark,
            accent = 0xFF08785B.toInt(),
            isFloatingNavbar = false,
            isLiquidGlass = false,
            isBlurEnabled = false,
            useOs4Ui = false,
            cardGlass = false,
            glassNavigation = false,
            dynamicBackground = false,
        )
        HyperThemeStore(context).save(expected)
        assertEquals(expected, HyperThemeStore(context).load())
    }

    @Test fun unknownSavedThemeModeUsesSystemAndPreservesOtherSettings() {
        context.getSharedPreferences("app_settings", Context.MODE_PRIVATE).edit()
            .putString("theme_mode", "old-mode").putBoolean("dynamic_background", false).commit()
        assertEquals(HyperThemeState(dynamicBackground = false), HyperThemeStore(context).load())
    }
}
