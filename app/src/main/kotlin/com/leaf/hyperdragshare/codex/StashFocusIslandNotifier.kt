package com.leaf.hyperdragshare.codex

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.Icon
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.IOException

class StashFocusDismissReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        StashFocusIslandNotifier.dismiss()
    }
}

internal object StashFocusIslandNotifier : SharedPreferences.OnSharedPreferenceChangeListener {
    private const val CHANNEL = "stash_focus_island"
    private const val ID = 2301
    private const val TITLE = "中转站"
    private const val BADGE = "miui.focus.pic_stash_badge"
    private val scope = CoroutineScope(SupervisorJob() + stashImportDispatcher)
    private lateinit var app: Context
    private lateinit var settings: SharedPreferences
    private lateinit var state: SharedPreferences
    private lateinit var manager: NotificationManager

    @JvmStatic fun install(context: Context): Job {
        app = context
        manager = app.getSystemService(NotificationManager::class.java)
        state = app.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)
        settings = app.getSharedPreferences(DragShareSettings.PREFS_NAME, Context.MODE_PRIVATE)
        settings.registerOnSharedPreferenceChangeListener(this)
        return refresh()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key == DragShareSettings.KEY_STASH_ISLAND || key == null) refresh()
    }

    fun contentAdded(): Boolean {
        refresh(added = true)
        return settings.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true) &&
            app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            manager.areNotificationsEnabled()
    }

    fun dismiss() {
        state.edit().putBoolean("snoozed", true).apply()
        refresh()
    }

    fun refresh(added: Boolean = false, opened: Boolean = false): Job {
        if (added || opened) state.edit().remove("snoozed").apply()
        return publish(added)
    }

    // Serialize reads, thumbnail decoding and publication with share imports.
    private fun publish(added: Boolean) = scope.launch {
        if (!settings.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true) || state.getBoolean("snoozed", false)) {
            manager.cancel(ID)
            return@launch
        }
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
            !manager.areNotificationsEnabled()) return@launch
        try {
            StashStore(app).use { store ->
                val snapshot = store.dockSnapshot()
                if (snapshot.count() == 0) {
                    manager.cancel(ID)
                    return@launch
                }
                val channel = manager.getNotificationChannel(CHANNEL)
                if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return@launch
                if (channel == null) {
                    manager.createNotificationChannel(NotificationChannel(CHANNEL, "超级岛中转站",
                        NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
                }
                manager.notify(ID, build(store, snapshot, added))
            }
        } catch (error: IOException) {
            DragShareLog.w("DragShare/Island", "Cannot read stash for focus notification", error)
        }
    }

    // HyperCustomSuite FocusParamBuilder template_v2 and IslandSender RemoteViews contract.
    private fun build(store: StashStore, snapshot: StashStore.DockSnapshot, added: Boolean): Notification {
        val count = "${snapshot.count()} 项"
        val ticker = "$TITLE · $count"
        val icon = Icon.createWithResource(app, R.mipmap.ic_launcher)
        val open = PendingIntent.getActivity(app, 0, Intent(app, StashWindowActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val clear = PendingIntent.getActivity(app, 1, Intent(app, StashWindowActivity::class.java)
            .putExtra("confirm_clear", true), PendingIntent.FLAG_IMMUTABLE)
        val dismiss = PendingIntent.getBroadcast(app, 0, Intent(app, StashFocusDismissReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        val pics = Bundle().apply {
            for (key in listOf("icon_light", "icon_light_secondary", "icon_dark", "icon_main", "app", "ticker", "im_badge", "aod", "stash_badge")) {
                putParcelable("miui.focus.pic_$key", icon)
            }
        }
        val actions = Bundle().apply {
            putParcelable("miui.focus.action_open", Notification.Action.Builder(icon, "打开中转站", open).build())
            putParcelable("miui.focus.action_clear", Notification.Action.Builder(
                Icon.createWithResource(app, android.R.drawable.ic_menu_delete), "清空", clear).build())
        }
        val rows = snapshot.recent().map { entry ->
            RemoteViews(app.packageName, R.layout.stash_focus_row).apply {
                if (entry.kind == StashStore.KIND_IMAGE) {
                    setTextViewText(R.id.stash_summary, if (entry.nodeThumbnail) "缩略图" else "图片")
                    try {
                        val bitmap = decodeDragThumbnail(store.openImage(entry.id), edgeLimit = 96)
                        setImageViewBitmap(R.id.stash_thumbnail, bitmap)
                        setViewVisibility(R.id.stash_thumbnail, View.VISIBLE)
                    } catch (error: IOException) {
                        DragShareLog.w("DragShare/Island", "Cannot load stash preview ${entry.id}", error)
                    }
                } else {
                    setTextViewText(R.id.stash_summary, entry.text.take(80))
                }
            }
        }
        fun card(dark: Boolean) = RemoteViews(app.packageName, R.layout.stash_focus_card).apply {
            val foreground = if (dark) Color.WHITE else Color.BLACK
            setInt(R.id.stash_card, "setBackgroundColor", if (dark) Color.BLACK else Color.WHITE)
            setTextViewText(R.id.stash_title, ticker)
            setTextColor(R.id.stash_title, foreground)
            setTextColor(R.id.stash_clear, foreground)
            setTextColor(R.id.stash_open, if (dark) 0xff85baff.toInt() else 0xff0059c9.toInt())
            removeAllViews(R.id.stash_rows)
            for (row in rows) {
                val copy = RemoteViews(row)
                copy.setTextColor(R.id.stash_summary, if (dark) 0xffccccd0.toInt() else 0xff515158.toInt())
                addView(R.id.stash_rows, copy)
            }
            setOnClickPendingIntent(R.id.stash_card, open)
            setOnClickPendingIntent(R.id.stash_open, open)
            setOnClickPendingIntent(R.id.stash_clear, clear)
        }
        val compact = RemoteViews(app.packageName, R.layout.stash_focus_island).apply {
            setTextViewText(R.id.stash_count, count)
        }
        val light = card(false)
        val dark = card(true)
        val extras = Bundle().apply {
            putBundle("miui.focus.pics", pics)
            putParcelable("miui.appIcon", icon)
            putBundle("miui.focus.actions", actions)
            putString("miui.focus.param.custom", params(count, ticker, added))
            putParcelable("miui.focus.rv", light)
            putParcelable("miui.focus.rvNight", dark)
            putParcelable("miui.focus.rv.island", compact)
            putParcelable("miui.focus.rv.fullAod", compact)
            putParcelable("miui.focus.rv.island.expand", dark)
            putString("miui.focus.ticker", ticker)
        }
        return Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stash).setContentTitle(TITLE).setContentText(count)
            .setOngoing(false).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setContentIntent(open).setDeleteIntent(dismiss).setCustomBigContentView(
                if (app.resources.configuration.isNightModeActive) dark else light)
            .addExtras(extras).build()
    }

    private fun params(count: String, ticker: String, added: Boolean): String {
        val pic = JSONObject().put("type", 1).put("pic", BADGE)
        val left = JSONObject().put("type", 1).put("picInfo", pic)
            .put("textInfo", JSONObject().put("title", TITLE))
        val right = JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", count))
        val area = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        val share = JSONObject().put("title", TITLE).put("pic", "miui.focus.pic_icon_light")
            .put("content", count).put("shareContent", ticker)
        val island = JSONObject().put("islandProperty", 1).put("islandTimeout", 7200)
            .put("bigIslandArea", area).put("shareData", share)
        return JSONObject().put("protocol", 1).put("scene", "template_v2").put("updatable", true)
            .put("ticker", ticker).put("reopen", "reopen").put("aodTitle", ticker).put("aodPic", "miui.focus.pic_aod")
            .put("islandFirstFloat", added).put("enableFloat", added)
            .put("picInfo", pic).put("param_island", island).toString()
    }
}
