package com.hyperglass.ui.theme

import android.content.Context
import android.content.Intent
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner

/** Sets up the launch surface and observes persisted appearance for the life of the composition. */
fun ComponentActivity.setHyperContent(content: @Composable (HyperThemeState) -> Unit) {
    val store = HyperThemeStore(this)
    val mode = store.load().mode.name
    LaunchBackground.peek(this, mode)?.let { window.setBackgroundDrawable(ColorDrawable(it)) }
    AppNightMode.apply(this, mode)
    lifecycle.addObserver(object : DefaultLifecycleObserver {
        override fun onStop(owner: LifecycleOwner) {
            AppNightMode.apply(this@setHyperContent, store.load().mode.name)
        }
    })
    val view = findViewById<View>(android.R.id.content)
    var ready = false
    view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (!ready) return false
            view.viewTreeObserver.removeOnPreDrawListener(this)
            return true
        }
    })
    view.postDelayed({ ready = true }, 1500L)
    setContent {
        content(store.rememberState().value)
        SideEffect { ready = true }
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
