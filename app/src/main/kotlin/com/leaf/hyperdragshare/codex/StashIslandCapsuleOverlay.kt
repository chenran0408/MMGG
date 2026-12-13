package com.leaf.hyperdragshare.codex

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.roundToInt

internal class StashIslandCapsuleOverlay(
    private val context: Context,
    private val windows: WindowManager,
    private val drag: (View, StashStore.Entry, () -> Boolean) -> Unit,
) {
    private var label: TextView? = null
    private var placement: Rect? = null
    private var press: Any? = null
    private var latest: StashStore.Entry? = null
    private var snoozed = false
    private var count = 0
    private val restore = Runnable { label?.text = "中转站 · $count" }

    fun render(snapshot: StashStore.DockSnapshot?, enabled: Boolean, allowed: Boolean, awake: Boolean, unlocked: Boolean,
               panel: Boolean, inbound: Boolean, saved: Boolean) {
        if (saved || panel || !enabled) snoozed = false
        val count = snapshot?.count() ?: 0
        if (!enabled || !allowed || !awake || !unlocked || panel || inbound || snoozed || count == 0) {
            close()
            return
        }
        latest = snapshot?.latest()
        val metrics = windows.currentWindowMetrics
        val density = context.resources.displayMetrics.density
        val target = StashIslandGeometry.dock(metrics, density)?.target ?: return close()
        val width = (104 * density).roundToInt()
        val height = (36 * density).roundToInt()
        val x = target.centerX() - metrics.bounds.left - width / 2
        val y = target.top - metrics.bounds.top
        val bounds = Rect(x, y, x + width, y + height)
        val visible = metrics.windowInsets.isVisible(WindowInsets.Type.statusBars())
        val view = label ?: createLabel(density).also {
            it.visibility = if (visible) View.VISIBLE else View.INVISIBLE
            val params = LayoutParams(width, height, LayoutParams.TYPE_APPLICATION_OVERLAY,
                LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    LayoutParams.FLAG_LAYOUT_INSET_DECOR, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.LEFT
                layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                setFitInsetsTypes(0)
                this.x = x
                this.y = y
            }
            try {
                windows.addView(it, params)
            } catch (error: WindowManager.BadTokenException) {
                DragShareLog.w("DragShare/Island", "Cannot attach stash capsule", error)
                return
            } catch (error: SecurityException) {
                DragShareLog.w("DragShare/Island", "Stash capsule permission denied", error)
                return
            }
            placement = bounds
            label = it
        }
        if (placement != bounds) {
            val params = view.layoutParams as LayoutParams
            params.x = x
            params.y = y
            params.width = width
            params.height = height
            windows.updateViewLayout(view, params)
            placement = bounds
        }
        // Keep receiving insets while immersive. An invisible window has no input surface.
        view.visibility = if (visible) View.VISIBLE else View.INVISIBLE
        if (this.count == count && !saved) return
        this.count = count
        view.removeCallbacks(restore)
        if (saved && visible) {
            view.text = "已存入 · $count"
            if (ValueAnimator.areAnimatorsEnabled()) {
                view.alpha = .65f
                view.animate().alpha(1f).setDuration(160).start()
            }
            view.postDelayed(restore, 1200)
        } else restore.run()
    }

    private fun createLabel(density: Float) = object : TextView(context) {
        private var downX = 0f
        private var downY = 0f
        var longPressed = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    longPressed = false
                    press = Any()
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!longPressed && press != null && (abs(event.rawX - downX) >= 24 * density ||
                            downY - event.rawY >= 24 * density)) {
                        cancelLongPress()
                        snoozed = true
                        close()
                        return true
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_DOWN -> press = null
            }
            return super.onTouchEvent(event)
        }
    }.apply {
        gravity = Gravity.CENTER
        setSingleLine()
        setTextColor(Color.WHITE)
        setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xf035353b.toInt(), 0xf5121216.toInt())).apply {
            cornerRadius = 18 * density
            setStroke(density.roundToInt(), 0x38ffffff)
        }
        setOnApplyWindowInsetsListener { _, insets ->
            val shown = insets.isVisible(WindowInsets.Type.statusBars())
            if (!shown) press = null
            visibility = if (shown) View.VISIBLE else View.INVISIBLE
            insets
        }
        setOnClickListener { StashOverlayPanel.show(context.applicationContext) }
        setOnLongClickListener { source ->
            val owner = press ?: return@setOnLongClickListener false
            val entry = latest ?: return@setOnLongClickListener false
            longPressed = true
            drag(source, entry) { press === owner && label === source && source.isShown }
            true
        }
    }

    private fun close() {
        val view = label ?: return
        press = null
        latest = null
        view.removeCallbacks(restore)
        view.animate().cancel()
        windows.removeViewImmediate(view)
        label = null
        placement = null
        count = 0
    }
}
