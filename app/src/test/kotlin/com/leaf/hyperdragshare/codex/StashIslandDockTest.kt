package com.leaf.hyperdragshare.codex

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Proxy
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35], qualifiers = "w400dp-h800dp-mdpi")
class StashIslandDockTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private var metrics = StashIslandGeometryTest.metrics(400, 800, 24, null)
    private var capsule: TextView? = null
    private var additions = 0
    private var removals = 0
    private var updates = 0
    private val real = app.getSystemService(WindowManager::class.java)
    private val windows = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(WindowManager::class.java)) { _, method, args ->
        when (method.name) {
            "getCurrentWindowMetrics" -> metrics
            "addView" -> {
                assertNull(capsule)
                capsule = args[0] as TextView
                val params = args[1] as WindowManager.LayoutParams
                assertEquals(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
                assertEquals(0, params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                assertTrue(params.width in 1..112 && params.height in 1..40)
                capsule!!.setOnApplyWindowInsetsListener { _, _ -> metrics.windowInsets }
                real.addView(capsule, params)
                additions++
            }
            "updateViewLayout" -> {
                assertSame(capsule, args[0])
                real.updateViewLayout(capsule, args[1] as WindowManager.LayoutParams)
                updates++
            }
            "removeViewImmediate" -> {
                assertSame(capsule, args[0])
                real.removeViewImmediate(capsule)
                capsule = null
                removals++
            }
            else -> error(method.name)
        }
    } as WindowManager

    @Test fun countAndVisibilityOwnExactlyOneWindow() {
        val dock = StashIslandCapsuleOverlay(app, windows) { _, _, _ -> fail() }
        fun render(count: Int = 3, enabled: Boolean = true, allowed: Boolean = true,
                   awake: Boolean = true, unlocked: Boolean = true, panel: Boolean = false, inbound: Boolean = false) {
            dock.render(StashStore.DockSnapshot(count, null), enabled, allowed, awake, unlocked, panel, inbound, false)
        }
        render(0)
        assertNull(capsule)
        render(1)
        assertEquals("中转站 · 1", capsule!!.text)
        render()
        assertEquals("中转站 · 3", capsule!!.text)
        assertEquals(1, additions)
        for (hide in listOf<() -> Unit>({ render(enabled = false) }, { render(allowed = false) },
                { render(awake = false) }, { render(unlocked = false) }, { render(panel = true) }, { render(inbound = true) })) {
            hide()
            assertNull(capsule)
            render()
            assertNotNull(capsule)
        }
        metrics = StashIslandGeometryTest.metrics(800, 400, 24, null)
        render()
        assertNull(capsule)
        metrics = StashIslandGeometryTest.metrics(400, 800, 0, null)
        render()
        assertFalse(capsule?.visibility == View.VISIBLE)
        metrics = StashIslandGeometryTest.metrics(400, 800, 24, null)
        render()
        assertEquals(View.VISIBLE, capsule!!.visibility)
        assertTrue(updates > 0)
        render(0)
        render(0)
        assertNull(capsule)
        assertEquals(additions, removals)
    }

    @Implements(value = StashOverlayPanel::class, isInAndroidSdk = false)
    class Panel {
        companion object {
            var opened: Context? = null
            @JvmStatic @Implementation fun show(context: Context) { opened = context }
        }
    }

    @Implements(value = StashDragImageCache::class, isInAndroidSdk = false)
    class Images {
        companion object {
            @JvmStatic @Implementation fun uri(context: Context, entry: StashStore.Entry, source: File): Uri {
                assertTrue(source.isFile)
                return Uri.parse("content://${context.packageName}/${entry.id}")
            }
        }
    }

    @Test @Config(shadows = [Panel::class, Images::class])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tapOpensShelfAndHoldDragsNewestStoredItemUntilRelease() {
        StashStore(app).use { store ->
            val dragged = mutableListOf<StashStore.Entry>()
            var held: (() -> Boolean)? = null
            val dock = StashIslandCapsuleOverlay(app, windows) { view, latest, permission ->
                held = permission
                runBlocking {
                    startStashDrag(view, listOf(latest), -1, 0, { source, clip, shadow, flags ->
                        assertSame(capsule, source)
                        assertNotNull(StashDragContract.session(clip.description))
                        val size = android.graphics.Point()
                        shadow.onProvideShadowMetrics(size, android.graphics.Point())
                        assertTrue(size.x > 0 && size.y > 0)
                        assertEquals(1, clip.itemCount)
                        if (latest.kind == StashStore.KIND_TEXT) {
                            assertEquals("latest", clip.getItemAt(0).text)
                            assertEquals(View.DRAG_FLAG_GLOBAL, flags)
                        } else {
                            assertEquals(latest.id, clip.getItemAt(0).uri.lastPathSegment)
                            assertEquals(View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ, flags)
                        }
                        dragged.add(latest)
                        true
                    }, permission)
                }
            }
            fun refresh(saved: Boolean) {
                dock.render(store.dockSnapshot(), true, true, true, true, false, false, saved)
            }
            fun touch(action: Int) {
                val event = MotionEvent.obtain(0, 0, action, 20f, 16f, 0)
                capsule!!.dispatchTouchEvent(event)
                event.recycle()
            }
            val looper = shadowOf(Looper.getMainLooper())
            store.addText("older")
            val text = store.addText("latest")
            refresh(true)
            assertEquals("已存入 · 2", capsule!!.text)
            looper.idleFor(Duration.ofMillis(1250))
            assertEquals("中转站 · 2", capsule!!.text)
            touch(MotionEvent.ACTION_DOWN)
            touch(MotionEvent.ACTION_UP)
            looper.idle()
            assertSame(app, Panel.opened)
            Panel.opened = null
            fun hold(entry: StashStore.Entry) {
                refresh(true)
                touch(MotionEvent.ACTION_DOWN)
                looper.idleFor(Duration.ofMillis(650))
                assertEquals(entry.id, dragged.last().id)
                assertTrue(held!!())
                touch(MotionEvent.ACTION_UP)
                assertFalse(held!!())
                looper.idle()
                assertNull(Panel.opened)
            }
            hold(text)
            val png = ByteArrayOutputStream().apply {
                Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, this)
            }.toByteArray()
            for (thumbnail in listOf(false, true)) {
                hold(store.addImage(png.inputStream(), "image/png", thumbnail))
                assertEquals(thumbnail, dragged.last().nodeThumbnail)
            }
            assertEquals(3, dragged.size)
            touch(MotionEvent.ACTION_DOWN)
            val swipe = MotionEvent.obtain(0, 10, MotionEvent.ACTION_MOVE, 58f, 16f, 0)
            capsule!!.dispatchTouchEvent(swipe)
            swipe.recycle()
            refresh(false)
            assertNull(capsule)
            store.addText("new")
            refresh(true)
            assertEquals("已存入 · 5", capsule!!.text)
            store.listEntries().forEach { store.delete(it.id) }
            refresh(false)
            assertNull(capsule)
            assertEquals(2, additions)
            assertEquals(2, removals)
        }
    }
}
