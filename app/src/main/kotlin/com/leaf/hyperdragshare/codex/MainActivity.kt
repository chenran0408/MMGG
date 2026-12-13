package com.leaf.hyperdragshare.codex

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import com.hyperglass.ui.theme.HyperAppTheme
import com.hyperglass.ui.welcome.WelcomeScreen
import androidx.activity.ComponentActivity
import com.hyperglass.ui.theme.setHyperContent
import com.hyperglass.ui.theme.HyperThemeStore
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = HyperThemeStore(this)
        store.initializeMode(when (DragShareSettings.readLocal(applicationContext).colorMode) {
            0 -> ColorSchemeMode.Light
            1 -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.System
        })
        val preferences = getSharedPreferences("main_ui", MODE_PRIVATE)
        val firstLaunch = !preferences.getBoolean("welcome_shown", false)
        val coldStart = firstLaunch && savedInstanceState == null
        setHyperContent(coldStart) { theme, splash ->
            var welcome by rememberSaveable { mutableStateOf(firstLaunch) }
            var fromSplash by remember { mutableStateOf(coldStart) }
            fun closeWelcome() {
                preferences.edit().putBoolean("welcome_shown", true).apply()
                fromSplash = false
                welcome = false
            }
            DragShareSettingsApp(applicationContext, theme,
                openGestures = intent?.data?.let { it.scheme == "hypergesture" && it.host == "settings" } == true,
                welcomeVisible = welcome, onWelcome = { welcome = true })
            if (welcome) {
                BackHandler(onBack = ::closeWelcome)
                HyperAppTheme(theme) {
                    WelcomeScreen(
                        // Keep touches outside the continue button on the welcome surface.
                        modifier = Modifier.pointerInput(Unit) {
                            awaitPointerEventScope { while (true) awaitPointerEvent() }
                        },
                        appName = stringResource(R.string.app_name),
                        splashIcon = if (fromSplash) splash.icon else null,
                        splashGone = { !fromSplash || splash.gone },
                        fromSplash = fromSplash,
                        onDone = ::closeWelcome,
                    )
                }
            }
        }
    }
}
