package com.leaf.hyperdragshare.codex

import android.database.ContentObserver
import com.leaf.hyperdragshare.gestures.config.AppTarget
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class GesturePreferenceRegressionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = ConfigStore(context)
    private val prefs = store.preferences()

    @Test fun fanKeepsHiddenTargetsAndShortcut() = checkSelection(false)
    @Test fun honeycombKeepsHiddenTargetsShortcutAndSlots() = checkSelection(true)

    private fun checkSelection(honeycomb: Boolean) {
        val key = if (honeycomb) C.KEY_HONEYCOMB_MAX_TARGETS else C.KEY_FAN_MAX_TARGETS
        val original = (1..6).map { AppTarget("pkg$it/.Main") } +
            AppTarget.launcherShortcut("pkg", "chat", "聊天", "intent:#Intent;end", 10) + AppTarget.moreApps()
        fun read() = if (honeycomb) store.getHoneycombTargets() else store.getTargets()
        fun save(targets: List<AppTarget>) {
            val chosen = selectedTargets(targets.map { GestureTargetRow(it, "", "", null) })
            if (honeycomb) store.setHoneycombTargets(chosen) else store.setTargets(chosen)
        }
        store.putInt(key, 8)
        save(original)
        if (honeycomb) store.swapHoneycombSlots(1, 6)
        val positions = store.getHoneycombPositions().serialize()
        store.putInt(key, 5)
        save(read())
        store.putInt(key, 8)
        assertEquals(original.map { it.toJson().toString() }, read().map { it.toJson().toString() })
        if (honeycomb) assertEquals(positions, store.getHoneycombPositions().serialize())
        store.putInt(key, 5)
        save(read() - original[2])
        store.putInt(key, 8)
        assertEquals(original - original[2], read())
    }

    @Test fun layoutDefaultLegacyKeysExplicitModesAndResetAgree() {
        prefs.edit().clear().apply()
        assertEquals(C.FAN_LAYOUT_CUSTOM, ConfigStore.fanLayoutMode(prefs))
        for (legacy in listOf(false, true)) {
            prefs.edit().remove(C.KEY_FAN_LAYOUT_MODE).putBoolean(C.KEY_FAN_FIXED_SEVEN_ROWS, legacy).apply()
            assertEquals(C.FAN_LAYOUT_SMART, ConfigStore.fanLayoutMode(prefs))
            for (mode in 0..2) {
                store.putInt(C.KEY_FAN_LAYOUT_MODE, mode)
                assertEquals(if (mode == 1) 0 else mode, ConfigStore.fanLayoutMode(prefs))
            }
        }
        store.putInt(C.KEY_FAN_LAYOUT_MODE, 0)
        store.resetTuning()
        assertEquals(C.DEFAULT_FAN_LAYOUT_MODE, ConfigStore.fanLayoutMode(prefs))
    }

    @Test fun directionalRequirementsMatchStageAndFreeformRuntime() {
        assertNull(honeycombTargetHint(C.KEY_HONEYCOMB_ENABLED, false))
        assertNull(honeycombTargetHint(C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED, true))
        assertEquals("请先在蜂巢布局中添加目标", honeycombTargetHint(C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED, false))
        for (landscape in listOf(false, true)) for (mask in 0..31) {
            val direction = if (landscape) C.KEY_BOTTOM_LANDSCAPE_ENABLED else C.KEY_BOTTOM_PORTRAIT_ENABLED
            val stage = if (landscape) C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED else C.KEY_BOTTOM_PORTRAIT_SECOND_STAGE_ENABLED
            val launch = if (landscape) C.KEY_BOTTOM_LANDSCAPE_HONEYCOMB_FREEFORM else C.KEY_BOTTOM_PORTRAIT_HONEYCOMB_FREEFORM
            val enabled = listOf(C.KEY_ENABLED, direction, C.KEY_HONEYCOMB_ENABLED, C.KEY_HONEYCOMB_LANDSCAPE_ENABLED, stage)
                .filterIndexed { index, _ -> mask and (1 shl index) != 0 }
            fun available(key: String) = enabled.containsAll(listOf(C.KEY_ENABLED) + secondStageRequirements(key))
            val allowed = mask and 7 == 7 && (!landscape || mask and 8 != 0)
            assertEquals(allowed, available(stage))
            assertEquals(allowed && mask and 16 != 0, available(launch))
        }
    }

    @Test fun disabledGestureCategoriesKeepGuidanceAndFocusedSearchResult() {
        for (category in GESTURE_SETTING_CATEGORIES.drop(1)) {
            val row = SettingEntry(C.KEY_BOTTOM_LANDSCAPE_SECOND_STAGE_ENABLED, "横屏二段", SettingModule.GESTURES,
                category.groups.first(), enabled = false, prerequisite = "请先开启手势增强总开关") {}
            val rows = entriesForGestureCategory(listOf(row), category)
            assertTrue(visibleGestureEntries(rows, null).isEmpty())
            assertEquals("请先开启手势增强总开关", rows.first().prerequisite)
            assertEquals(rows, visibleGestureEntries(rows, row.id))
        }
    }

    @Test fun pendingGestureChangeHasAccurateToastAfterWrite() {
        saveGestureIntegerSetting(context, store, C.KEY_FAN_MAX_TARGETS, 5, true)
        assertEquals(5, prefs.all[C.KEY_FAN_MAX_TARGETS])
        assertEquals("设置已保存，软重启后生效", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        assertEquals("已保存，下次手势生效", gestureSavedMessage(false))
    }

    @Test fun resetPreservesLegacyAndRemoteSwitches() {
        val remote = context.getSharedPreferences(HookFeatureFlags.PREFS, 0)
        for (local in listOf(false, true)) for (override in listOf(null, true, false)) {
            remote.edit().clear().apply { override?.let { putBoolean(HookFeatureFlags.GESTURES, it) } }.apply()
            prefs.edit().putBoolean(C.KEY_ENABLED, local).putBoolean(C.KEY_HAPTIC, !C.DEFAULT_HAPTIC).apply()
            store.resetTuning()
            assertEquals(local, prefs.all[C.KEY_ENABLED])
            assertEquals(override, remote.all[HookFeatureFlags.GESTURES])
            assertEquals(override ?: local, HookFeatureFlags.read(remote).gestures(prefs.getBoolean(C.KEY_ENABLED, !local)))
            assertEquals(C.DEFAULT_HAPTIC, prefs.all[C.KEY_HAPTIC])
        }
    }

    @Test fun writesAreImmediateAndOnlyNotificationIsDelayed() {
        var notifications = 0
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { notifications++ }
        }
        context.contentResolver.registerContentObserver(C.RUNTIME_URI, false, observer)
        store.putInt(C.KEY_FAN_MAX_TARGETS, 8)
        store.putBoolean(C.KEY_HAPTIC, false)
        store.putFloat("ratio", 0.5f)
        store.putInt(C.KEY_FAN_MAX_TARGETS, 5)
        assertEquals(5, ConfigStore(context).preferences().all[C.KEY_FAN_MAX_TARGETS])
        assertEquals(false, prefs.all[C.KEY_HAPTIC])
        assertEquals(0.5f, prefs.all["ratio"])
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(119))
        assertEquals(0, notifications)
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(1))
        assertEquals(1, notifications)
        context.contentResolver.unregisterContentObserver(observer)
    }
}
