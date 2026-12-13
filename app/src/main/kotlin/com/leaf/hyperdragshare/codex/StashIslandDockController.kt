package com.leaf.hyperdragshare.codex

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.RemoteException
import android.os.ResultReceiver
import android.provider.Settings
import android.view.Display
import android.view.View
import android.view.WindowManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** Process-wide owner. All window and lease changes run on the module main thread. */
internal object StashIslandDockController : SharedPreferences.OnSharedPreferenceChangeListener {
    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var app: Context
    private var capsule: StashIslandCapsuleOverlay? = null
    private var snapshot: StashStore.DockSnapshot? = null
    private var reading: Job? = null
    private var panel = false
    private var enabled = false
    private var inbound: PortalIsland? = null
    private var saved = false

    @JvmStatic fun install(context: Context) {
        app = context
        val prefs = app.getSharedPreferences(DragShareSettings.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.registerOnSharedPreferenceChangeListener(this)
        enabled = prefs.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true)
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) = render()
        }, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_CONFIGURATION_CHANGED)
        }, Context.RECEIVER_NOT_EXPORTED)
        app.getSystemService(AppOpsManager::class.java).startWatchingMode(
            AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, app.packageName
        ) { _, _ -> main.post { reload() } }
        reload()
    }

    override fun onSharedPreferenceChanged(prefs: SharedPreferences, key: String?) {
        if (key != DragShareSettings.KEY_STASH_ISLAND && key != null) return
        enabled = prefs.getBoolean(DragShareSettings.KEY_STASH_ISLAND, true)
        if (enabled) StashSavedNotice.dismiss()
        reload()
    }

    fun panelChanged(expanded: Boolean) {
        panel = expanded
        if (!::app.isInitialized) return
        // The shelf owns edits while open. Re-read after dismissal, including partial deletes.
        reload()
    }

    fun contentAdded(): Boolean {
        if (!enabled || !Settings.canDrawOverlays(app)) return false
        saved = !panel
        reload()
        return true
    }

    private fun reload() {
        reading?.cancel()
        if (panel || !enabled || !Settings.canDrawOverlays(app)) {
            saved = false
            snapshot = null
            render()
            return
        }
        reading = scope.launch {
            snapshot = try {
                withContext(stashImportDispatcher) { StashStore(app).use { it.dockSnapshot() } }
            } catch (error: IOException) {
                DragShareLog.w("DragShare/Island", "Cannot read stash capsule", error)
                null
            }
            render()
        }
    }

    private fun render() {
        val count = snapshot?.count() ?: 0
        if (count == 0 && capsule == null) return
        val dock = capsule ?: run {
            val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            val context = app.createDisplayContext(display)
                .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
            StashIslandCapsuleOverlay(context, context.getSystemService(WindowManager::class.java),
                ::dragLatest).also { capsule = it }
        }
        dock.render(snapshot, enabled, Settings.canDrawOverlays(app),
            app.getSystemService(PowerManager::class.java).isInteractive,
            !app.getSystemService(KeyguardManager::class.java).isKeyguardLocked,
            panel, inbound != null, saved)
        if (inbound == null) saved = false
    }

    private fun dragLatest(view: View, latest: StashStore.Entry, held: () -> Boolean) {
        scope.launch {
            startStashDrag(view, listOf(latest), Color.WHITE, 0xff19191d.toInt(),
                { source, clip, shadow, flags -> source.startDragAndDrop(clip, shadow, null, flags) }, held)
        }
    }

    private class PortalIsland(val owner: IBinder) : IBinder.DeathRecipient {
        override fun binderDied() = portalChanged(owner, null)
    }

    @JvmStatic fun portalChanged(owner: IBinder, ready: ResultReceiver?) {
        main.post {
            if (ready == null && owner != inbound?.owner) return@post
            inbound?.let { it.owner.unlinkToDeath(it, 0) }
            inbound = null
            if (ready != null) {
                try {
                    inbound = PortalIsland(owner).also { owner.linkToDeath(it, 0) }
                } catch (error: RemoteException) {
                    DragShareLog.w("DragShare/Island", "Portal closed before capsule handoff", error)
                }
            }
            render()
            ready?.send(1, null)
        }
    }
}
