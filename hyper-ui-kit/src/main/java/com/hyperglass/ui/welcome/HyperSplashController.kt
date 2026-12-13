package com.hyperglass.ui.welcome

import android.graphics.drawable.ColorDrawable
import android.os.SystemClock
import android.view.ViewTreeObserver
import android.window.SplashScreenView
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import com.hyperglass.ui.theme.LaunchBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Installed by setHyperContent. Only pass this to WelcomeScreen on a fresh launch. */
class HyperSplashController internal constructor(
    activity: ComponentActivity,
    mode: String,
    val fromSplash: Boolean,
) : DefaultLifecycleObserver, ViewTreeObserver.OnPreDrawListener {
    private val decor = activity.window.decorView
    private val activitySplash = if (fromSplash) activity.splashScreen else null
    private var pending: SplashScreenView? = null
    private var ready = false
    private val deadline = SystemClock.uptimeMillis() + 2_000L
    var icon by mutableStateOf<SplashIcon?>(null)
        private set
    var gone = !fromSplash
        private set

    init {
        LaunchBackground.peek(activity, mode)?.let { activity.window.setBackgroundDrawable(ColorDrawable(it)) }
        activity.lifecycle.addObserver(this)
        decor.viewTreeObserver.addOnPreDrawListener(this)
        if (activitySplash != null) {
            val timeout = activity.lifecycleScope.launch {
                delay(2_000)
                gone = true
            }
            activitySplash.setOnExitAnimationListener { splash ->
                pending = splash
                activity.lifecycleScope.launch {
                    if (!gone) {
                        readSplashIcon(splash)
                        // Allow Compose to draw at the measured position under the system layer.
                        delay(32)
                    }
                    splash.remove()
                    pending = null
                    while (splash.isAttachedToWindow && !gone) delay(16)
                    gone = true
                    timeout.cancel()
                }
            }
        }
    }

    private suspend fun readSplashIcon(splash: SplashScreenView) {
        for (attempt in 0..3) {
            val view = splash.iconView
            if (view != null && view.width > 0 && view.height > 0) {
                val position = IntArray(2)
                view.getLocationInWindow(position)
                icon = SplashIcon(
                    centerX = position[0] + view.width / 2f,
                    centerY = position[1] + view.height / 2f,
                    size = view.width.toFloat(),
                )
                return
            }
            if (attempt < 3) delay(16)
        }
    }

    internal fun contentReady() { ready = true }

    override fun onPreDraw(): Boolean {
        if (!ready && SystemClock.uptimeMillis() < deadline) return false
        decor.viewTreeObserver.removeOnPreDrawListener(this)
        return true
    }

    override fun onDestroy(owner: LifecycleOwner) {
        decor.viewTreeObserver.removeOnPreDrawListener(this)
        activitySplash?.clearOnExitAnimationListener()
        pending?.remove()
        pending = null
    }
}
