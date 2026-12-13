package com.leaf.hyperdragshare.codex

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams as WindowParams
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.animation.doOnEnd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

internal class StashIslandCapsuleOverlay(
    private val context: Context,
    private val windows: WindowManager,
    private val drag: (View, StashStore.Entry, () -> Boolean) -> Unit,
) {
    private var capsule: Capsule? = null
    private var snoozed = false
    private val density get() = context.resources.displayMetrics.density
    private fun dp(value: Int) = (value * density).roundToInt()

    fun render(snapshot: StashStore.DockSnapshot?, enabled: Boolean, allowed: Boolean, awake: Boolean, unlocked: Boolean,
               panel: Boolean, inbound: Boolean, saved: Boolean) {
        if (saved || panel || !enabled) snoozed = false
        if (!enabled || !allowed || !awake || !unlocked || panel || inbound || snoozed || snapshot == null || snapshot.count() == 0) {
            return close()
        }
        val metrics = windows.currentWindowMetrics
        val target = StashIslandGeometry.dock(metrics, density)?.target ?: return close()
        val view = capsule ?: Capsule()
        view.center = target.centerX() - metrics.bounds.left
        view.topOffset = target.top - metrics.bounds.top
        view.availableWidth = 2 * minOf(view.center, metrics.bounds.width() - view.center) - dp(24)
        view.showBars(metrics.windowInsets.isVisible(WindowInsets.Type.statusBars()))
        view.bind(snapshot, saved)
        if (capsule != null) return
        try {
            windows.addView(view, view.params)
        } catch (error: WindowManager.BadTokenException) {
            DragShareLog.w("DragShare/Island", "Cannot attach stash capsule", error)
            return
        } catch (error: SecurityException) {
            DragShareLog.w("DragShare/Island", "Stash capsule permission denied", error)
            return
        }
        capsule = view
    }

    private fun close() {
        val view = capsule ?: return
        capsule = null
        view.dispose()
        windows.removeViewImmediate(view)
    }

    private inner class Capsule : FrameLayout(context) {
        val params = WindowParams(WindowParams.TYPE_APPLICATION_OVERLAY,
            WindowParams.FLAG_NOT_FOCUSABLE or WindowParams.FLAG_LAYOUT_IN_SCREEN or
                WindowParams.FLAG_NOT_TOUCH_MODAL or WindowParams.FLAG_WATCH_OUTSIDE_TOUCH or
                WindowParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            layoutInDisplayCutoutMode = WindowParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            setFitInsetsTypes(0)
        }
        var center = 0
        var topOffset = 0
        var availableWidth = 0
        private val previews = MainScope()
        private val title = label().apply {
            setSingleLine()
            setAutoSizeTextTypeUniformWithConfiguration(10, 14, 1, TypedValue.COMPLEX_UNIT_SP)
            setOnClickListener { resize(!expanded) }
            setOnLongClickListener { beginDrag(it, recent.firstOrNull()) }
        }
        private val all = label().apply {
            text = "全部"
            tag = "全部"
            setTextColor(0xff91caff.toInt())
            setOnClickListener {
                resize(false)
                StashOverlayPanel.show(context.applicationContext)
            }
        }
        private val cards = LinearLayout(context).apply {
            tag = "recent"
            orientation = LinearLayout.VERTICAL
        }
        private var recent = emptyList<StashStore.Entry>()
        private var count = 0
        private var expanded = false
        private val restore = Runnable { title.text = "中转站 · $count" }
        private var animation: ValueAnimator? = null
        private var press: Any? = null
        private var dragging = false
        private var swiping = false
        private var downX = 0f
        private var downY = 0f

        init {
            background = rounded(Color.BLACK, 30)
            clipToOutline = true
            isClickable = true
            addView(title)
            addView(all, LayoutParams(dp(72), dp(48), Gravity.END))
            addView(cards, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
                setMargins(dp(12), dp(48), dp(12), 0)
            })
            setOnApplyWindowInsetsListener { _, insets ->
                showBars(insets.isVisible(WindowInsets.Type.statusBars()))
                insets
            }
        }

        private fun label() = TextView(context).apply {
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 14f
        }

        private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

        fun showBars(shown: Boolean) {
            if (!shown) press = null
            visibility = if (shown) VISIBLE else INVISIBLE
        }

        fun bind(snapshot: StashStore.DockSnapshot, saved: Boolean) {
            val changed = recent != snapshot.recent() || count != snapshot.count()
            recent = snapshot.recent()
            count = snapshot.count()
            if (changed || saved) {
                press = null
                removeCallbacks(restore)
                restore.run()
                if (saved && visibility == VISIBLE) {
                    title.text = "已存入 · $count"
                    postDelayed(restore, 1200)
                }
                if (expanded) populateCards()
            }
            if (changed || saved) swiping = false
            if (!swiping) place()
        }

        private fun place() {
            stopAnimation()
            scaleX = 1f
            scaleY = 1f
            all.visibility = if (expanded) VISIBLE else GONE
            cards.visibility = all.visibility
            title.layoutParams = LayoutParams(dp(104), dp(if (expanded) 48 else 36), Gravity.START).apply {
                marginStart = if (expanded) dp(8) else 0
            }
            params.width = if (expanded) minOf(dp(320), availableWidth) else dp(104)
            params.height = if (expanded) dp(54) + recent.size * (dp(50) + dp(6)) else dp(36)
            move(0f, 0f, 1f)
        }

        private fun resize(open: Boolean) {
            if (expanded == open || capsule !== this) return
            press = null
            if (open) {
                expanded = true
                populateCards()
                place()
            }
            pivotX = params.width / 2f
            pivotY = 0f
            val compactX = dp(104).toFloat() / params.width
            val compactY = dp(36).toFloat() / params.height
            animateProgress(onEnd = {
                if (!open) {
                    expanded = false
                    populateCards()
                    place()
                }
            }) { fraction ->
                val progress = if (open) fraction else 1f - fraction
                scaleX = compactX + (1f - compactX) * progress
                scaleY = compactY + (1f - compactY) * progress
            }
        }

        private fun populateCards() {
            previews.coroutineContext.cancelChildren()
            cards.removeAllViews()
            if (!expanded) return
            for (entry in recent) {
                val card = label().apply {
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    background = rounded(0xff222224.toInt(), 16)
                    setPadding(dp(14), 0, dp(14), 0)
                    maxLines = 2
                    ellipsize = TextUtils.TruncateAt.END
                    setOnLongClickListener { beginDrag(it, entry) }
                }
                cards.addView(card, LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dp(50)).apply {
                    bottomMargin = dp(6)
                })
                if (entry.kind == StashStore.KIND_IMAGE) {
                    card.text = if (entry.nodeThumbnail) "缩略图" else "图片"
                    loadPreview(card, entry)
                } else card.text = entry.text.take(160).replace('\n', ' ')
            }
        }

        private fun loadPreview(card: TextView, entry: StashStore.Entry) {
            previews.launch {
                val bitmap = try {
                    withContext(Dispatchers.IO) {
                        StashStore(context.applicationContext).use { decodeDragThumbnail(it.openImage(entry.id)) }
                    }
                } catch (error: IOException) {
                    DragShareLog.w("DragShare/Island", "Cannot load stash preview", error)
                    return@launch
                }
                val scale = dp(36).toFloat() / maxOf(bitmap.width, bitmap.height)
                val preview = BitmapDrawable(resources, bitmap).apply {
                    setBounds(0, 0, (bitmap.width * scale).roundToInt(), (bitmap.height * scale).roundToInt())
                }
                card.compoundDrawablePadding = dp(12)
                card.setCompoundDrawablesRelative(preview, null, null, null)
            }
        }

        private fun beginDrag(source: View, entry: StashStore.Entry?): Boolean {
            val owner = press ?: return false
            if (entry == null || dragging || swiping) return false
            dragging = true
            drag(source, entry) { press === owner && capsule === this && source.isShown }
            return true
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val dx = event.rawX - downX
            val dy = minOf(0f, event.rawY - downY)
            when (event.actionMasked) {
                MotionEvent.ACTION_OUTSIDE -> {
                    resize(false)
                    return true
                }
                MotionEvent.ACTION_DOWN -> {
                    if (animation != null) place()
                    downX = event.rawX
                    downY = event.rawY
                    press = Any()
                    dragging = false
                    swiping = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && press != null && maxOf(abs(dx), -dy) >= dp(12)) {
                        swiping = true
                        press = null
                        cancelChildrenTouch(event)
                    }
                    if (swiping) {
                        move(dx, dy, (1f - maxOf(abs(dx), -dy) / dp(120)).coerceAtLeast(.35f))
                        return true
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_UP -> {
                    press = null
                    if (swiping) {
                        swiping = false
                        finishSwipe(dx, dy, event.actionMasked == MotionEvent.ACTION_UP)
                        return true
                    }
                    if (event.actionMasked == MotionEvent.ACTION_POINTER_DOWN) {
                        cancelChildrenTouch(event)
                        return true
                    }
                }
            }
            return super.dispatchTouchEvent(event)
        }

        private fun cancelChildrenTouch(event: MotionEvent) {
            val cancel = MotionEvent.obtain(event)
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
            cancel.recycle()
        }

        private fun move(dx: Float, dy: Float, opacity: Float) {
            params.x = center - params.width / 2 + dx.roundToInt()
            params.y = topOffset + dy.roundToInt()
            alpha = opacity
            if (capsule === this) windows.updateViewLayout(this, params)
        }

        private fun finishSwipe(dx: Float, dy: Float, released: Boolean) {
            val upward = -dy > abs(dx)
            val dismiss = released && maxOf(abs(dx), -dy) >= dp(72)
            val collapse = released && expanded && upward && -dy >= dp(12) && !dismiss
            if (collapse) {
                move(0f, 0f, 1f)
                return resize(false)
            }
            val fromX = (params.x + params.width / 2 - center).toFloat()
            val fromY = params.y - topOffset.toFloat()
            val fromAlpha = alpha
            val endX = if (dismiss && !upward) dx + Math.copySign(width.toFloat(), dx) else 0f
            val endY = if (dismiss && upward) dy - height else 0f
            val endAlpha = if (dismiss) 0f else 1f
            animateProgress(onEnd = {
                if (dismiss) {
                    snoozed = true
                    close()
                }
            }) { fraction ->
                move(fromX + (endX - fromX) * fraction, fromY + (endY - fromY) * fraction,
                    fromAlpha + (endAlpha - fromAlpha) * fraction)
            }
        }

        private fun animateProgress(onEnd: () -> Unit = {}, frame: (Float) -> Unit) {
            stopAnimation()
            if (!ValueAnimator.areAnimatorsEnabled()) {
                frame(1f)
                onEnd()
                return
            }
            val animator = ValueAnimator.ofFloat(0f, 1f)
            animation = animator
            animator.duration = 180
            animator.addUpdateListener { frame(it.animatedFraction) }
            animator.doOnEnd {
                animation = null
                onEnd()
            }
            animator.start()
        }

        private fun stopAnimation() {
            animation?.removeAllListeners()
            animation?.cancel()
            animation = null
        }

        fun dispose() {
            press = null
            removeCallbacks(restore)
            stopAnimation()
            previews.coroutineContext.cancelChildren()
        }
    }
}
