package com.leaf.hyperdragshare.codex

import android.os.Bundle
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
        setHyperContent { theme ->
            DragShareSettingsApp(applicationContext, theme,
                openGestures = intent?.data?.let { it.scheme == "hypergesture" && it.host == "settings" } == true)
        }
    }
}
