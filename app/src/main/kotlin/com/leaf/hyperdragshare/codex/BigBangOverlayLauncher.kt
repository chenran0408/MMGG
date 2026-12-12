package com.leaf.hyperdragshare.codex

import androidx.core.view.WindowCompat
import android.content.Context
import android.content.ClipData
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast

/** Requests enter through the provider's module/portal UID check; UI stays in the module process. */
object BigBangOverlayLauncher {
    const val METHOD_OPEN = "open_bigbang_window"
    const val METHOD_DISMISS_PRESS = "dismiss_press_bigbang_window"
    private val main = Handler(Looper.getMainLooper())
    private var active: InteractiveOverlayWindow? = null
    private var activeHost: android.app.Activity? = null
    private var generation = 0L
    private var activePressAt = 0L
    @Volatile private var cancelledPressAt = 0L

    /** Cancels only this gesture's queued or visible panel, never a later user request. */
    @JvmStatic fun dismissPressWindow(input: Bundle?): Bundle {
        val confirmedAt = input?.getLong("press_confirmed_at") ?: 0L
        require(confirmedAt > 0L) { "缺少按压窗口标识" }
        val operation = OperationTrace.read(input)
        cancelledPressAt = confirmedAt
        main.post {
            if (activePressAt == confirmedAt) active?.dismiss()
        }
        OperationTrace.event(operation, "text_window_dismiss", "accepted")
        return Bundle().apply { putBoolean("accepted", true) }
    }

    @JvmStatic fun request(context: Context, input: Bundle?): Bundle {
        val args = requireNotNull(input) { "缺少分词窗口请求" }
        val text = args.getString("text").orEmpty()
        require(text.isNotBlank()) { "没有可分词的文字" }
        check(Settings.canDrawOverlays(context)) { "请先在模块设置中允许悬浮窗权限" }
        val x = args.getInt("x", -1)
        val y = args.getInt("y", -1)
        val before = args.getString("before_text")
        val after = args.getString("after_text")
        val pressConfirmedAt = args.getLong("press_confirmed_at")
        val copyDirect = args.getBoolean("copy_direct_source")
        val dragPreview = args.getBoolean("drag_preview")
        val operation = OperationTrace.read(args).let {
            if (it == "-") OperationTrace.fresh("bigbang") else it
        }
        OperationTrace.event(operation, "text_window", "accepted")
        main.post { open(context.applicationContext, text, x, y, before = before, after = after,
            pressConfirmedAt = pressConfirmedAt, copyDirect = copyDirect, dragPreview = dragPreview,
            operation = operation) }
        return Bundle().apply { putBoolean("accepted", true) }
    }

    /** Text captured over system Settings uses this Activity's window token. */
    @JvmStatic fun requestHosted(activity: android.app.Activity, input: Bundle?): Boolean {
        val args = input ?: return false
        val text = args.getString("text").orEmpty()
        if (text.isBlank() || activity.isFinishing || activity.isDestroyed) return false
        val operation = OperationTrace.read(args).let {
            if (it == "-") OperationTrace.fresh("bigbang") else it
        }
        OperationTrace.event(operation, "text_window", "accepted")
        main.post {
            if (activity.isFinishing || activity.isDestroyed) {
                OperationTrace.event(operation, "text_window", "late_ignored")
                return@post
            }
            open(activity, text, args.getInt("x", -1), args.getInt("y", -1),
                before = args.getString("before_text"), after = args.getString("after_text"),
                pressConfirmedAt = args.getLong("press_confirmed_at"),
                copyDirect = args.getBoolean("copy_direct_source"),
                dragPreview = args.getBoolean("drag_preview"), host = activity, operation = operation)
        }
        return true
    }

    @JvmStatic fun dismissHosted(activity: android.app.Activity) {
        main.post { if (activeHost === activity) active?.dismiss() }
    }

    @JvmStatic fun showText(context: Context, text: String, x: Int, y: Int): Boolean {
        return showTextWithAdjacent(context, text, x, y, null, null)
    }

    @JvmStatic fun showTextWithAdjacent(context: Context, text: String, x: Int, y: Int,
        before: String?, after: String?): Boolean {
        if (!Settings.canDrawOverlays(context)) {
            Toast.makeText(context, "请先在模块设置中允许悬浮窗权限", Toast.LENGTH_LONG).show()
            return false
        }
        if (text.isBlank()) return false
        if (main.looper.isCurrentThread) {
            return open(context.applicationContext, text, x, y, before = before, after = after)
        }
        main.post { open(context.applicationContext, text, x, y, before = before, after = after) }
        return true
    }

    private fun open(app: Context, text: String, x: Int, y: Int, savedState: Bundle? = null,
        before: String? = null, after: String? = null, pressConfirmedAt: Long = 0L, copyDirect: Boolean = false,
        dragPreview: Boolean = false, host: android.app.Activity? = null, operation: String = "-"): Boolean {
        if (host == null && pressConfirmedAt > 0L && pressConfirmedAt == cancelledPressAt) {
            OperationTrace.event(operation, "text_window", "ignored_cancelled")
            return false
        }
        if (app.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) {
            OperationTrace.event(operation, "text_window", "rejected_locked")
            Toast.makeText(app, "请解锁后打开分词窗口", Toast.LENGTH_SHORT).show()
            host?.finish()
            return false
        }
        if (activeHost === host) activeHost = null
        active?.dismiss()
        val windowGeneration = ++generation
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        val context: Context = host ?: app.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        lateinit var overlay: InteractiveOverlayWindow
        val screenOff = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = overlay.dismiss()
        }
        lateinit var session: BigBangPanelSession
        session = BigBangPanelSession(context, object : BigBangPanelSession.Actions {
            override fun dismiss() = overlay.dismiss()
            override fun collapse() = overlay.dismiss()
            override fun searchDirect(text: String) {
                SearchOverlayWindow.show(context, overlay.window.decorView, text, BoomActionHandler.SEARCH_WEB,
                    openExternal = ::openExternal)
            }
            override fun search(text: String, type: Int) {
                SearchOverlayWindow.show(context, overlay.window.decorView, text, type,
                    openExternal = { launch(it) })
            }
            override fun openExternal(intent: Intent) = launch(intent, useDirectBrowser = true)
            override fun dragText(source: View, text: String): Boolean {
                val density = context.resources.displayMetrics.density
                val colors = OverlayThemeColors.colors(DragShareSettings.readLocal(context).isDarkTheme(context))
                val preview = TextView(context).apply {
                    this.text = text
                    textSize = 14f
                    maxLines = 3
                    ellipsize = android.text.TextUtils.TruncateAt.END
                    setTextColor(colors[1])
                    background = android.graphics.drawable.GradientDrawable().apply {
                        setColor(colors[0])
                        cornerRadius = 12 * density
                    }
                    val padding = (12 * density).toInt()
                    setPadding(padding, padding, padding, padding)
                    measure(View.MeasureSpec.makeMeasureSpec((200 * density).toInt(), View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec((120 * density).toInt(), View.MeasureSpec.AT_MOST))
                    layout(0, 0, measuredWidth, measuredHeight)
                }
                overlay.observeTextDrag { generation == windowGeneration && active === overlay }
                val started = try {
                    source.startDragAndDrop(ClipData.newPlainText("选中文字", text),
                        View.DragShadowBuilder(preview), null, View.DRAG_FLAG_GLOBAL)
                } catch (error: SecurityException) {
                    overlay.cancelTextDragObservation()
                    report(app, error)
                    return false
                }
                if (started) {
                    DragShareLog.i("DragShare/BigBangWindow", "selected text drag started length=${text.length}")
                    // The attached window waits for ENDED; cancellation restores this same selection.
                } else {
                    overlay.cancelTextDragObservation()
                    Toast.makeText(app, "系统未能开始拖拽，已保留选词", Toast.LENGTH_SHORT).show()
                }
                return started
            }
            private fun launch(intent: Intent, useDirectBrowser: Boolean = false) {
                try {
                    val target = if (useDirectBrowser) CopyDirectBrowser.route(app, intent) else intent
                    context.startActivity(target.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    overlay.dismiss()
                } catch (error: android.content.ActivityNotFoundException) {
                    report(app, error)
                } catch (error: SecurityException) {
                    report(app, error)
                }
            }
        })
        overlay = InteractiveOverlayWindow(context,
            if (host != null) OverlayWindowPolicy.hosted() else OverlayWindowPolicy.application(),
            onDismissed = {
                session.close()
                app.unregisterReceiver(screenOff)
                if (active === overlay) {
                    active = null
                    activePressAt = 0L
                }
                if (host != null && activeHost === host) {
                    activeHost = null
                    host.finish()
                }
            },
            onFailure = { report(app, it) },
        ) { session.Content() }
        WindowCompat.setDecorFitsSystemWindows(overlay.window, false)
        overlay.window.attributes = overlay.window.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        app.registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), Context.RECEIVER_NOT_EXPORTED)
        active = overlay
        activePressAt = pressConfirmedAt
        activeHost = host
        val shown = overlay.show(pressConfirmedAt)
        OperationTrace.event(operation, "text_window", if (shown) "shown" else "show_failed")
        if (shown) {
            session.open(text, x, y, savedState, before, after, dragPreview)
            if (copyDirect) session.showDirectActions(text)
        }
        return shown
    }

    private fun report(context: Context, error: Exception) {
        DragShareLog.w("DragShare/BigBangWindow", "window action failed", error)
        Toast.makeText(context, "分词窗口操作失败：${error.message}", Toast.LENGTH_LONG).show()
    }
}
