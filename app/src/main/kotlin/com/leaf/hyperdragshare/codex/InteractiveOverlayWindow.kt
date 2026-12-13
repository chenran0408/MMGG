package com.leaf.hyperdragshare.codex

import android.content.Context
import android.graphics.Rect
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.DragEvent
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.ViewTreeObserver
import androidx.activity.ComponentDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import com.leaf.hyperdragshare.gestures.config.OverlayTouchRegions

/**
 * One-shot interactive window for a host that already has [policy]'s window capability.
 * Content supplies its own Miuix theme and BackHandler; this does not change passive drag windows.
 * All calls belong on the main thread. A dismissed instance must not be reused.
 */
internal class InteractiveOverlayWindow(
    context: Context,
    policy: OverlayWindowPolicy,
    private val onDismissed: () -> Unit,
    private val onFailure: (RuntimeException) -> Unit,
    content: @Composable () -> Unit,
) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val dialog = ComponentDialog(context, android.R.style.Theme_Translucent_NoTitleBar)
    internal val composeView = ComposeView(dialog.context)
    internal val window: Window = requireNotNull(dialog.window)
    private var disposed = false
    private var dragWindowAttributes: WindowManager.LayoutParams? = null
    private var onDragFinished: ((Boolean) -> Unit)? = null
    private val touchRegionId = OverlayTouchRegions.newWindowId()
    private var observedView: View? = null
    private var observedTree: android.view.ViewTreeObserver? = null
    private var pressConfirmedView: View? = null
    private var pressConfirmedObserver: ViewTreeObserver? = null
    private var pressConfirmedDrawListener: ViewTreeObserver.OnDrawListener? = null
    private var pressConfirmedPostedCallback: Runnable? = null
    private val touchRegionListener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
        publishTouchRegion()
    }
    private val viewAttachStateListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(view: View) {
            if (!disposed && view === observedView) updateObserverOwners(view)
        }

        override fun onViewDetachedFromWindow(view: View) {
            if (view === observedView) unbindViewTreeListeners(view)
        }
    }

    init {
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setCanceledOnTouchOutside(false)
        composeView.setViewTreeViewModelStoreOwner(this)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        composeView.setContent(content)
        dialog.setContentView(composeView)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window.setWindowAnimations(0)
        window.attributes = window.attributes.apply {
            type = policy.windowType
            width = ViewGroup.LayoutParams.MATCH_PARENT
            height = ViewGroup.LayoutParams.MATCH_PARENT
            gravity = Gravity.TOP or Gravity.START
            flags = WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
        }
        dialog.setOnDismissListener { dispose() }
    }

    fun show(pressConfirmedAt: Long = 0L): Boolean {
        check(!disposed) { "Create a new interactive window after dismissal" }
        return try {
            val decor = window.decorView
            observedView = decor
            decor.addOnAttachStateChangeListener(viewAttachStateListener)
            dialog.show()
            val nextTree = decor.viewTreeObserver
            if (observedTree !== nextTree) {
                observedTree?.let { if (it.isAlive) it.removeOnGlobalLayoutListener(touchRegionListener) }
                observedTree = nextTree.also { it.addOnGlobalLayoutListener(touchRegionListener) }
            }
            decor.post(::publishTouchRegion)
            if (pressConfirmedAt > 0L) {
                val view = window.decorView
                val observer = view.viewTreeObserver
                val listener = object : ViewTreeObserver.OnDrawListener {
                    private var delivered = false

                    override fun onDraw() {
                        if (disposed || pressConfirmedDrawListener !== this || delivered) return
                        delivered = true
                        // Queue after drawing; never announce success before a window exists.
                        lateinit var callback: Runnable
                        callback = Runnable {
                            if (disposed || pressConfirmedDrawListener !== this ||
                                pressConfirmedPostedCallback !== callback) return@Runnable
                            removePressConfirmedDrawListener(
                                view,
                                pressConfirmedObserver ?: observer,
                                this,
                            )
                            pressConfirmedView = null
                            pressConfirmedObserver = null
                            pressConfirmedDrawListener = null
                            pressConfirmedPostedCallback = null
                            if (view.isShown) {
                                view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
                                DragShareLog.i("DragShare/Press", "window first draw confirmedToFrameMs=" +
                                    (android.os.SystemClock.uptimeMillis() - pressConfirmedAt))
                            }
                        }
                        pressConfirmedPostedCallback = callback
                        view.post(callback)
                    }
                }
                pressConfirmedView = view
                pressConfirmedObserver = observer
                pressConfirmedDrawListener = listener
                observer.addOnDrawListener(listener)
            }
            true
        } catch (error: WindowManager.BadTokenException) {
            failedToShow(error)
        } catch (error: SecurityException) {
            failedToShow(error)
        }
    }

    fun dismiss() {
        dialog.dismiss()
        dispose()
    }

    val isDragHandoffActive: Boolean get() = dragWindowAttributes != null

    fun observeTextDrag(isCurrent: () -> Boolean) = observeDragHandoff(isCurrent, ::dismiss)

    /** Keep the source attached until ENDED; the target's result only reports its drag acceptance. */
    fun observeDragHandoff(
        isCurrent: () -> Boolean,
        onDropped: () -> Unit,
        onStarted: (() -> Unit)? = null,
        onFinished: ((Boolean) -> Unit)? = null,
        stashSession: String? = null,
    ) {
        check(!disposed && dragWindowAttributes == null)
        val original = WindowManager.LayoutParams().also {
            it.copyFrom(window.attributes)
        }
        dragWindowAttributes = original
        onDragFinished = onFinished
        var observingOwnDrag = false
        // Observe on the source root without consuming the child drag target.
        window.decorView.setOnDragListener { _, event ->
            when (event.action) {
                DragEvent.ACTION_DRAG_STARTED -> {
                    if (stashSession != null
                        && !StashDragContract.matches(stashSession, event.clipDescription)) return@setOnDragListener false
                    observingOwnDrag = true
                    window.attributes = WindowManager.LayoutParams().also {
                        it.copyFrom(original)
                        if (onStarted == null) it.alpha = 0f
                        it.flags = it.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                    }
                    publishTouchRegion()
                    onStarted?.invoke()
                    true
                }
                DragEvent.ACTION_DRAG_ENDED -> {
                    if (!observingOwnDrag) return@setOnDragListener false
                    DragShareLog.i("DragShare/InteractiveWindow", "content drag ended accepted=${event.result}")
                    window.decorView.setOnDragListener(null)
                    dragWindowAttributes = null
                    val finished = onDragFinished
                    onDragFinished = null
                    if (!disposed) {
                        // A successful drop hands focus to the target; restoring the source first closes its editor.
                        if (!event.result) window.attributes = original
                        publishTouchRegion()
                        finished?.invoke(event.result)
                        if (!isCurrent()) dismiss()
                        else if (event.result) onDropped()
                    }
                    true
                }
                // Observing the source must never count as accepting its own dropped content.
                DragEvent.ACTION_DROP -> false
                else -> observingOwnDrag
            }
        }
    }

    fun cancelTextDragObservation() {
        val original = dragWindowAttributes ?: return
        window.decorView.setOnDragListener(null)
        dragWindowAttributes = null
        val finished = onDragFinished
        onDragFinished = null
        if (!disposed) {
            window.attributes = original
            publishTouchRegion()
            finished?.invoke(false)
        }
    }

    private fun failedToShow(error: RuntimeException): Boolean {
        DragShareLog.w("DragShare/InteractiveWindow", "Unable to show interactive window", error)
        dispose()
        onFailure(error)
        return false
    }

    private fun dispose() {
        if (disposed) return
        disposed = true
        val view = observedView ?: pressConfirmedView
        if (view != null) {
            unbindViewTreeListeners(view)
            view.removeOnAttachStateChangeListener(viewAttachStateListener)
        }
        observedView = null
        pressConfirmedView = null
        pressConfirmedObserver = null
        pressConfirmedDrawListener = null
        pressConfirmedPostedCallback = null
        OverlayTouchRegions.update(dialog.context, touchRegionId, null)
        window.decorView.setOnDragListener(null)
        dragWindowAttributes = null
        onDragFinished = null
        composeView.disposeComposition()
        viewModelStore.clear()
        onDismissed()
    }

    private fun updateObserverOwners(view: View) {
        val currentObserver = view.viewTreeObserver
        if (observedTree != null) observedTree = currentObserver
        if (pressConfirmedObserver != null) pressConfirmedObserver = currentObserver
    }

    private fun unbindViewTreeListeners(view: View) {
        val globalObserver = observedTree
        if (globalObserver != null) {
            if (globalObserver.isAlive) globalObserver.removeOnGlobalLayoutListener(touchRegionListener)
            val currentObserver = view.viewTreeObserver
            if (currentObserver !== globalObserver && currentObserver.isAlive) {
                currentObserver.removeOnGlobalLayoutListener(touchRegionListener)
            }
        }
        observedTree = null

        val drawListener = pressConfirmedDrawListener
        val drawObserver = pressConfirmedObserver
        if (drawListener != null && drawObserver != null) {
            removePressConfirmedDrawListener(view, drawObserver, drawListener)
        }
        pressConfirmedObserver = null

        val callback = pressConfirmedPostedCallback
        if (callback != null) view.removeCallbacks(callback)
        pressConfirmedPostedCallback = null
        pressConfirmedDrawListener = null
        pressConfirmedView = null
    }

    private fun removePressConfirmedDrawListener(
        view: View,
        registeredObserver: ViewTreeObserver,
        listener: ViewTreeObserver.OnDrawListener,
    ) {
        if (registeredObserver.isAlive) registeredObserver.removeOnDrawListener(listener)
        val currentObserver = view.viewTreeObserver
        if (currentObserver !== registeredObserver && currentObserver.isAlive) {
            currentObserver.removeOnDrawListener(listener)
        }
    }

    private fun publishTouchRegion() {
        if (disposed) return
        val decor = window.decorView
        val flags = window.attributes.flags
        if (!dialog.isShowing || !decor.isShown
            || flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) {
            OverlayTouchRegions.update(dialog.context, touchRegionId, null)
            return
        }
        val bounds = Rect()
        val location = IntArray(2)
        decor.getLocationOnScreen(location)
        bounds.set(location[0], location[1], location[0] + decor.width, location[1] + decor.height)
        val visible = Rect()
        if (decor.getLocalVisibleRect(visible)) {
            visible.offset(location[0], location[1])
            if (!bounds.intersect(visible)) bounds.setEmpty()
        } else {
            bounds.setEmpty()
        }
        if (!bounds.isEmpty) {
            OverlayTouchRegions.update(dialog.context, touchRegionId, bounds)
        } else {
            OverlayTouchRegions.update(dialog.context, touchRegionId, null)
        }
    }
}
