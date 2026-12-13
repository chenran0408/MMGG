package com.hyperglass.ui.theme

import android.content.Context
import android.content.Intent
import com.hyperglass.ui.welcome.HyperSplashController
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Sets up the launch surface and observes persisted appearance for the life of the composition. */
fun ComponentActivity.setHyperContent(content: @Composable (HyperThemeState) -> Unit) {
    setHyperContent(fromSplash = false) { theme, _ -> content(theme) }
}

fun ComponentActivity.setHyperContent(
    fromSplash: Boolean,
    content: @Composable (HyperThemeState, HyperSplashController) -> Unit,
) {
    val store = HyperThemeStore(this)
    val mode = store.load().mode.name
    val splash = HyperSplashController(this, mode, fromSplash)
    AppNightMode.apply(this, mode)
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            AppNightMode.apply(this@setHyperContent, store.load().mode.name)
        }
    })
    setContent {
        content(store.rememberState().value, splash)
        SideEffect { splash.contentReady() }
    }
}

class HyperThemeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = HyperThemeStore(this)
        setContent { HyperThemeSettingsPage(store.rememberState().value, store::save, ::finish) }
    }

    companion object {
        fun intent(context: Context): Intent = Intent(context, HyperThemeActivity::class.java)
    }
}
