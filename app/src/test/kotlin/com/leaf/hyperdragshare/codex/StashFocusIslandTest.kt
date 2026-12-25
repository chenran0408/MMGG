package com.leaf.hyperdragshare.codex

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.os.Looper
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import android.widget.TextView
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.util.Base64

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StashFocusIslandTest {
    private val app = RuntimeEnvironment.getApplication()
    private val manager = app.getSystemService(NotificationManager::class.java)
    private val island = StashFocusIslandNotifier

    @Before fun setup() {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        runBlocking { island.install(app).join() }
    }

    private fun current() = manager.activeNotifications.single().notification
    private fun params() = JSONObject(current().extras.getString("miui.focus.param.custom")!!)

    // Robolectric on Windows cannot decode an ImageDecoder.FileSource.
    @Implements(ImageDecoder::class)
    class Decoder {
        companion object {
            @JvmStatic @Implementation
            fun decodeBitmap(source: ImageDecoder.Source, listener: ImageDecoder.OnHeaderDecodedListener): Bitmap =
                Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
        }
    }

    @Config(shadows = [Decoder::class])
    @Test fun nativeProtocolAndExpandedRows() = runBlocking {
        StashStore(app).use {
            it.addText("地铁线路")
            val png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII=")
            it.addImage(png.inputStream(), "image/png", true)
        }
        island.refresh(added = true).join()
        val notification = current()
        assertEquals(0, notification.flags and Notification.FLAG_ONGOING_EVENT)
        assertTrue(notification.flags and Notification.FLAG_ONLY_ALERT_ONCE != 0)
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertNull(notification.publicVersion)
        assertEquals(StashWindowActivity::class.java.name, shadowOf(notification.contentIntent).savedIntent.component!!.className)
        val json = params()
        val wrapped = JSONObject(notification.extras.getString("miui.focus.param")!!)
        assertEquals(json.toString(), wrapped.getJSONObject("param_v2").toString())
        assertTrue(json.getJSONObject("param_island").has("smallIslandArea"))
        assertTrue(json.has("baseInfo"))
        assertTrue(json.getString("ticker").startsWith("中转站"))
        assertEquals(1, json.getInt("protocol"))
        assertEquals("template_v2", json.getString("scene"))
        assertTrue(json.getBoolean("enableFloat"))
        val area = json.getJSONObject("param_island")
        assertEquals(7200, area.getInt("islandTimeout"))
        val big = area.getJSONObject("bigIslandArea")
        assertEquals("中转站", big.getJSONObject("imageTextInfoLeft").getJSONObject("textInfo").getString("title"))
        assertEquals("2 项", big.getJSONObject("imageTextInfoRight").getJSONObject("textInfo").getString("title"))
        val extras = notification.extras
        assertTrue(extras.getBundle("miui.focus.pics")!!.containsKey(json.getJSONObject("picInfo").getString("pic")))
        assertEquals(2, extras.getBundle("miui.focus.actions")!!.size())
        for (key in listOf("rv", "rvNight", "rv.island", "rv.fullAod", "rv.island.expand")) {
            val view = extras.getParcelable("miui.focus.$key", RemoteViews::class.java)!!.apply(app, FrameLayout(app))
            if (key == "rv.island.expand") {
                val rows = view.findViewById<ViewGroup>(R.id.stash_rows)
                assertEquals(3, rows.childCount)
                assertEquals(2, (0 until rows.childCount).count { rows.getChildAt(it).visibility == 0 })
                val thumbnail = rows.getChildAt(0).findViewById<ImageView>(R.id.stash_thumbnail_0)
                assertEquals(0, thumbnail.visibility)
                assertNotNull(thumbnail.drawable)
                assertEquals("缩略图", rows.getChildAt(0).findViewById<TextView>(R.id.stash_summary_0).text)
                assertEquals("地铁线路", rows.getChildAt(1).findViewById<TextView>(R.id.stash_summary_1).text)
                assertTrue(view.findViewById<ImageView>(R.id.stash_clear).performClick())
                assertTrue(shadowOf(app).nextStartedActivity.getBooleanExtra("confirm_clear", false))
            }
        }
    }

    @Test fun dismissKeepsDataAndAddOrOpenRestoresUntilLastDeletion() = runBlocking {
        StashStore(app).use { store ->
            val first = store.addText("保留")
            island.refresh(added = true).join()
            fun dismiss() {
                current().deleteIntent.send()
                shadowOf(Looper.getMainLooper()).idle()
            }
            dismiss()
            island.refresh().join()
            assertTrue(manager.activeNotifications.isEmpty())
            assertEquals(first.id, store.listEntries().single().id)
            island.refresh(opened = true).join()
            assertFalse(params().getBoolean("enableFloat"))
            dismiss()
            val second = store.addText("新增")
            island.refresh(added = true).join()
            assertTrue(params().getBoolean("islandFirstFloat"))
            store.delete(second.id)
            island.refresh().join()
            assertFalse(params().getBoolean("enableFloat"))
            assertEquals("中转站 · 1 项", current().extras.getString("miui.focus.ticker"))
            store.delete(first.id)
            island.refresh().join()
            assertTrue(manager.activeNotifications.isEmpty())
        }
    }

    @Test fun reapplyPreservesViewsAndErasesRemovedRows() = runBlocking {
        StashStore(app).use { store ->
            store.addText("保留")
            val b = store.addText("旧内容")
            val c = store.addText("旧内容二")
            island.refresh(added = true).join()
            val card = current().bigContentView.apply(app, FrameLayout(app))
            val first = card.findViewById<TextView>(R.id.stash_summary_0)
            val second = card.findViewById<TextView>(R.id.stash_summary_1)
            assertEquals("旧内容", second.text)
            store.delete(b.id)
            store.delete(c.id)
            island.refresh().join()
            current().bigContentView.reapply(app, card)
            assertSame(first, card.findViewById<TextView>(R.id.stash_summary_0))
            assertEquals("保留", first.text)
            assertEquals("", second.text.toString())
            assertEquals(android.view.View.GONE, card.findViewById<ViewGroup>(R.id.stash_line_1).visibility)
            assertEquals(android.view.View.GONE, card.findViewById<ViewGroup>(R.id.stash_line_2).visibility)
        }
    }
    @Test fun freshPostsRotateTheKeyAndSilentUpdatesReuseIt() = runBlocking {
        StashStore(app).use { it.addText("第一条") }
        island.refresh(added = true).join()
        assertEquals(1, manager.activeNotifications.size)
        island.refresh(added = true).join()
        assertEquals(1, manager.activeNotifications.size)
        island.refresh().join()
        assertEquals(1, manager.activeNotifications.size)
        assertEquals("1 项", current().extras.getString("miui.focus.ticker")!!.substringAfter("· "))
    }

    @Test fun previewPostsWhenTheStashIsEmptyWithoutWritingEntries() = runBlocking {
        assertTrue(manager.activeNotifications.isEmpty())
        island.preview().join()
        val notification = current()
        assertEquals(Notification.VISIBILITY_PUBLIC, notification.visibility)
        assertEquals("样式预览", notification.extras.getCharSequence(Notification.EXTRA_TEXT))
        val json = JSONObject(notification.extras.getString("miui.focus.param.custom")!!)
        assertTrue(json.getJSONObject("param_island").has("bigIslandArea"))
        StashStore(app).use { assertEquals(0, it.listEntries().size) }
    }

    @Test fun focusCapabilityQueriesDegradeWithoutTheSystemProvider() {
        assertFalse(island.hasFocusPermission(app))
        assertEquals(0, island.focusProtocolVersion(app))
    }

    @Test fun disabledNotificationsAndDeniedPermissionSkipPosting() = runBlocking {
        StashStore(app).use { it.addText("保留") }
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertEquals(StashFocusIslandNotifier.Access.APP_BLOCKED, island.access(app))
        assertEquals(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS, island.settingsIntent(app).action)
        island.refresh(added = true).join()
        assertTrue(manager.activeNotifications.isEmpty())
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(manager).setNotificationsEnabled(false)
        island.refresh(added = true).join()
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
