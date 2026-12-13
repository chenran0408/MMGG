package com.leaf.hyperdragshare.codex

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

/** A short-lived return action owned by the module's existing overlay permission. */
internal object StashSavedNotice {
    private val main = Handler(Looper.getMainLooper())
    private var active: Notice? = null

    fun show(app: Context, count: Int) {
        val notice = active ?: Notice(app).also { active = it }
        notice.show(count)
    }

    fun dismiss() {
        active?.overlay?.dismiss()
    }

    private class Notice(private val app: Context) {
        private val display = requireNotNull(app.getSystemService(DisplayManager::class.java)
            .getDisplay(Display.DEFAULT_DISPLAY))
        private val context = app.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        private var count by mutableIntStateOf(0)
        private val timeout = Runnable { overlay.dismiss() }
        private val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = overlay.dismiss()
        }
        private val dark = DragShareSettings.readLocal(app).isDarkTheme(context)
        private val theme = ThemeController(if (dark) ColorSchemeMode.Dark else ColorSchemeMode.Light)
        val overlay: InteractiveOverlayWindow = InteractiveOverlayWindow(context, OverlayWindowPolicy.application(),
            onDismissed = {
                main.removeCallbacks(timeout)
                app.unregisterReceiver(screenOff)
                if (active === this) active = null
            },
            onFailure = {
                DragShareLog.w("DragShare/Stash", "Unable to display saved notice", it)
                Toast.makeText(app, "已存入中转站", Toast.LENGTH_SHORT).show()
            },
        ) {
            MiuixTheme(controller = theme) {
                Row(
                    Modifier.fillMaxSize()
                        .background(Color.Black, RoundedCornerShape(24.dp))
                        .clickable { open() }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.size(16.dp).background(Color(0xFFFFB020), CircleShape))
                    Text(
                        "已存入 $count 项 · 打开",
                        Modifier.padding(start = 10.dp),
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                    )
                }
            }
        }

        init {
            val metrics = context.getSystemService(WindowManager::class.java).maximumWindowMetrics
            val safe = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val density = context.resources.displayMetrics.density
            val height = (48 * density).toInt()
            overlay.window.attributes = overlay.window.attributes.apply {
                width = (176 * density).toInt().coerceAtMost(metrics.bounds.width() - safe.left - safe.right)
                this.height = height
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = safe.top + (8 * density).toInt()
                flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            }
            app.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        }

        fun show(added: Int) {
            count += added
            main.removeCallbacks(timeout)
            if (overlay.show()) main.postDelayed(timeout, 3_000L)
        }

        private fun open() {
            overlay.dismiss()
            StashOverlayPanel.show(app)
        }
    }
}
