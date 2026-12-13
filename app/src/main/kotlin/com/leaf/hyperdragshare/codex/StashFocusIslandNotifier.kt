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
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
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
    private const val KEY_TAG = "notification_tag"
    private const val KEY_TAG_SEQ = "notification_tag_seq"
    private const val PREVIEW_TIMEOUT_MS = 45_000L
    private const val FOCUS_PROVIDER = "content://miui.statusbar.notification.public"
    private val scope = CoroutineScope(SupervisorJob() + stashImportDispatcher)
    private lateinit var app: Context
    private lateinit var settings: SharedPreferences
    private lateinit var state: SharedPreferences
    private lateinit var manager: NotificationManager
    private var badgeCache: Bitmap? = null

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

    enum class Access { APP_BLOCKED, CHANNEL_BLOCKED, READY }

    fun access(context: Context): Access {
        val notifications = context.getSystemService(NotificationManager::class.java)
        return when {
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
                !notifications.areNotificationsEnabled() -> Access.APP_BLOCKED
            notifications.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE ->
                Access.CHANNEL_BLOCKED
            else -> Access.READY
        }
    }

    /** The public HyperOS capability query; false when the provider or the grant is absent. */
    fun hasFocusPermission(context: Context): Boolean = try {
        context.contentResolver.call(Uri.parse(FOCUS_PROVIDER), "canShowFocus", null,
            Bundle().apply { putString("package", context.packageName) })
            ?.getBoolean("canShowFocus", false) == true
    } catch (error: RuntimeException) {
        // The system Provider is missing on non-HyperOS builds and rejects unknown callers.
        DragShareLog.i("DragShare/Island", "Focus capability query unavailable: ${error.javaClass.simpleName}")
        false
    }

    /** 0 = unsupported, 1 = OS1, 2 = OS2, 3 = OS3 island templates. */
    fun focusProtocolVersion(context: Context): Int =
        Settings.System.getInt(context.contentResolver, "notification_focus_protocol", 0)

    fun settingsIntent(context: Context): Intent {
        val channel = access(context) != Access.APP_BLOCKED &&
            context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL) != null
        return Intent(if (channel) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            else Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            if (channel) putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL)
        }
    }

    fun contentAdded(): Boolean {
        refresh(added = true)
        return settings.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true) && access(app) == Access.READY
    }

    /** One-off island sample that never touches the stash database. */
    fun preview(): Job = publish(added = true, preview = true)

    fun dismiss() {
        state.edit().putBoolean("snoozed", true).apply()
        refresh()
    }

    fun refresh(added: Boolean = false, opened: Boolean = false): Job {
        if (added || opened) state.edit().remove("snoozed").apply()
        return publish(added)
    }

    // Serialize reads, thumbnail decoding and publication with share imports.
    private fun publish(added: Boolean, preview: Boolean = false) = scope.launch {
        if (!preview && (!settings.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true) ||
                state.getBoolean("snoozed", false))) {
            cancelAll()
            return@launch
        }
        if (app.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED ||
            !manager.areNotificationsEnabled()) return@launch
        if (!ensureChannel()) return@launch
        try {
            StashStore(app).use { store ->
                val snapshot = store.dockSnapshot()
                val empty = snapshot.count() == 0
                if (empty && !preview) {
                    cancelAll()
                    return@launch
                }
                val rows = if (empty) sampleRows() else snapshot.recent().map { entry ->
                    if (entry.kind != StashStore.KIND_IMAGE) Row("文字", entry.text.take(80), null)
                    else {
                        val thumbnail = try {
                            decodeDragThumbnail(store.openImage(entry.id), edgeLimit = 96)
                        } catch (error: IOException) {
                            DragShareLog.w("DragShare/Island", "Cannot load stash preview ${entry.id}", error)
                            null
                        }
                        Row(if (entry.nodeThumbnail) "缩略图" else "图片", if (entry.nodeThumbnail) "缩略图" else "图片", thumbnail)
                    }
                }
                val total = if (empty) rows.size else snapshot.count()
                val count = if (preview) "样式预览" else "$total 项"
                val ticker = if (preview) "$TITLE · 样式预览" else "$TITLE · $count"
                val tag = if (added || preview) freshTag() else currentTag()
                manager.notify(tag, ID, build(count, ticker, rows, added || preview, preview))
            }
        } catch (error: IOException) {
            DragShareLog.w("DragShare/Island", "Cannot read stash for focus notification", error)
        }
    }

    private fun ensureChannel(): Boolean {
        val channel = manager.getNotificationChannel(CHANNEL)
        if (channel?.importance == NotificationManager.IMPORTANCE_NONE) return false
        if (channel == null) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "超级岛中转站",
                NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) })
        }
        return true
    }

    /**
     * HyperOS remembers per notification key whether the island already floated. A fresh post
     * therefore needs a new tag, otherwise the island never comes up a second time.
     */
    private fun freshTag(): String {
        val previous = state.getString(KEY_TAG, null)
        val next = "stash-${state.getInt(KEY_TAG_SEQ, 0) + 1}"
        state.edit().putInt(KEY_TAG_SEQ, state.getInt(KEY_TAG_SEQ, 0) + 1)
            .putString(KEY_TAG, next).apply()
        if (previous != null && previous != next) manager.cancel(previous, ID)
        return next
    }

    private fun currentTag(): String = state.getString(KEY_TAG, null) ?: freshTag()

    private fun cancelAll() {
        val tag = state.getString(KEY_TAG, null)
        if (tag != null) manager.cancel(tag, ID)
        manager.cancel(ID)
        state.edit().remove(KEY_TAG).apply()
    }

    private data class Row(val kind: String, val summary: String, val thumbnail: Bitmap?)

    private fun sampleRows(): List<Row> = listOf(
        Row("文字", "示例文字 · 按住可直接拖出", null),
        Row("图片", "示例图片", badge()),
        Row("文字", "示例文字 · 第二项", null),
    )

    // HyperCustomSuite FocusParamBuilder template_v2 and IslandSender RemoteViews contract.
    private fun build(count: String, ticker: String, rows: List<Row>, fresh: Boolean,
                      preview: Boolean): Notification {
        val icon = Icon.createWithBitmap(badge())
        val appIcon = Icon.createWithResource(app, R.mipmap.ic_launcher)
        val open = PendingIntent.getActivity(app, 0, Intent(app, StashWindowActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val clear = PendingIntent.getActivity(app, 1, Intent(app, StashWindowActivity::class.java)
            .putExtra("confirm_clear", true), PendingIntent.FLAG_IMMUTABLE)
        val dismiss = PendingIntent.getBroadcast(app, 0, Intent(app, StashFocusDismissReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE)
        val pics = Bundle().apply {
            for (key in listOf("icon_light", "icon_light_secondary", "icon_dark", "icon_main", "app",
                "ticker", "im_badge", "aod", "stash_badge")) {
                putParcelable("miui.focus.pic_$key", icon)
            }
        }
        val actions = Bundle().apply {
            putParcelable("miui.focus.action_open", Notification.Action.Builder(icon, "打开中转站", open).build())
            putParcelable("miui.focus.action_clear", Notification.Action.Builder(
                Icon.createWithResource(app, android.R.drawable.ic_menu_delete), "清空", clear).build())
        }
        val summary = if (preview) "样式预览 · 45 秒后自动关闭" else "长按内容直接拖出，或点此打开"
        val card = RemoteViews(app.packageName, R.layout.stash_focus_card).apply {
            setImageViewBitmap(R.id.stash_logo, badge())
            setTextViewText(R.id.stash_title, TITLE)
            setTextViewText(R.id.stash_count_chip, count)
            setViewVisibility(R.id.stash_count_chip,
                if (preview || count == null) View.GONE else View.VISIBLE)
            setTextViewText(R.id.stash_status, summary)
            setOnClickPendingIntent(R.id.stash_card, open)
            setOnClickPendingIntent(R.id.stash_open, open)
            setOnClickPendingIntent(R.id.stash_clear, clear)
            // RemoteViews.reapply can reuse a card from a previous snapshot.
            val lines = intArrayOf(R.id.stash_line_0, R.id.stash_line_1, R.id.stash_line_2)
            val kinds = intArrayOf(R.id.stash_kind_0, R.id.stash_kind_1, R.id.stash_kind_2)
            val labels = intArrayOf(R.id.stash_summary_0, R.id.stash_summary_1, R.id.stash_summary_2)
            val images = intArrayOf(R.id.stash_thumbnail_0, R.id.stash_thumbnail_1, R.id.stash_thumbnail_2)
            for (i in lines.indices) {
                val row = rows.getOrNull(i)
                setViewVisibility(lines[i], if (row == null) View.GONE else View.VISIBLE)
                setTextViewText(kinds[i], row?.kind.orEmpty())
                setViewVisibility(kinds[i], if (row == null) View.GONE else View.VISIBLE)
                setTextViewText(labels[i], row?.summary.orEmpty())
                setImageViewBitmap(images[i], row?.thumbnail)
                setViewVisibility(images[i], if (row?.thumbnail == null) View.GONE else View.VISIBLE)
            }
        }
        val compact = RemoteViews(app.packageName, R.layout.stash_focus_island).apply {
            setImageViewBitmap(R.id.stash_logo_small, badge())
            setTextViewText(R.id.stash_count, if (preview) "预览" else count)
            setViewVisibility(R.id.stash_title_small, if (preview) View.VISIBLE else View.GONE)
        }
        val param = params(count, ticker, fresh, summary)
        val extras = Bundle().apply {
            putBundle("miui.focus.pics", pics)
            putParcelable("miui.appIcon", appIcon)
            putBundle("miui.focus.actions", actions)
            // HyperOS reads .custom when a card is attached; HyperIsland-style readers use the
            // wrapped param. Write both shapes so either path resolves param_island.
            putString("miui.focus.param", JSONObject().put("param_v2", JSONObject(param)).toString())
            putString("miui.focus.param.custom", param)
            putParcelable("miui.focus.rv", card)
            putParcelable("miui.focus.rvNight", card)
            putParcelable("miui.focus.rv.island", compact)
            putParcelable("miui.focus.rv.fullAod", compact)
            putParcelable("miui.focus.rv.island.expand", card)
            putString("miui.focus.ticker", ticker)
        }
        val builder = Notification.Builder(app, CHANNEL)
            .setSmallIcon(R.drawable.ic_stash).setContentTitle(TITLE).setContentText(count)
            .setOngoing(false).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_RECOMMENDATION).setShowWhen(false)
            .setContentIntent(open).setDeleteIntent(dismiss)
            .setCustomContentView(compact).setCustomBigContentView(card)
            .addExtras(extras)
        if (preview) builder.setTimeoutAfter(PREVIEW_TIMEOUT_MS)
        return builder.build()
    }

    private fun params(count: String, ticker: String, fresh: Boolean, summary: String): String {
        val pic = JSONObject().put("type", 1).put("pic", BADGE)
        val left = JSONObject().put("type", 1).put("picInfo", pic)
            .put("textInfo", JSONObject().put("title", TITLE))
        val right = JSONObject().put("type", 2).put("textInfo", JSONObject().put("title", count))
        val big = JSONObject().put("imageTextInfoLeft", left).put("imageTextInfoRight", right)
        val small = JSONObject().put("picInfo", pic)
        val share = JSONObject().put("title", TITLE).put("pic", "miui.focus.pic_icon_light")
            .put("content", count).put("shareContent", ticker)
        val island = JSONObject().put("islandProperty", 1).put("islandPriority", 2)
            .put("islandTimeout", 7200).put("bigIslandArea", big)
            .put("smallIslandArea", small).put("shareData", share)
        val base = JSONObject().put("type", 2).put("title", TITLE).put("content", summary)
        return JSONObject().put("protocol", 1).put("business", "mmgg_stash").put("scene", "template_v2")
            .put("updatable", true).put("ticker", ticker).put("tickerPic", BADGE)
            .put("aodTitle", ticker).put("aodPic", BADGE).put("reopen", "reopen")
            .put("enableFloat", fresh).put("islandFirstFloat", fresh)
            .put("title", TITLE).put("content", summary).put("baseInfo", base)
            .put("picInfo", pic).put("param_island", island).toString()
    }

    /** A crisp circular badge for the island; the adaptive launcher icon is too dense at 22dp. */
    private fun badge(): Bitmap = badgeCache ?: Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888).also { bmp ->
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = 0xFFFFB020.toInt()
        canvas.drawCircle(48f, 48f, 48f, paint)
        // Soft top highlight so the dot reads as a lit capsule, not a flat disc.
        paint.shader = RadialGradient(48f, 30f, 44f,
            intArrayOf(0x66FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 1f),
            android.graphics.Shader.TileMode.CLAMP)
        canvas.drawCircle(48f, 48f, 48f, paint)
        paint.shader = null
        paint.color = Color.WHITE
        canvas.drawRoundRect(RectF(26f, 37f, 70f, 45f), 4f, 4f, paint)
        canvas.drawRoundRect(RectF(26f, 53f, 70f, 63f), 5f, 5f, paint)
        badgeCache = bmp
    }
}
