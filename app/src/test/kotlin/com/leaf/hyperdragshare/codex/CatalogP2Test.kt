package com.leaf.hyperdragshare.codex

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.ui.platform.ComposeView
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class CatalogP2Test {
    private val host = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    private val activity = host.get()
    private val view = ComposeView(activity).also { activity.setContentView(it) }

    @After fun close() {
        view.disposeComposition()
        host.pause().stop().destroy()
    }

    private fun compose(content: @Composable () -> Unit) {
        view.setContent(content)
        ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(100))
    }

    @Test fun recentsSwitchIsUniqueAndSearchableInGeneral() {
        var entries = emptyList<SettingEntry>()
        compose {
            val rows = gestureSettingEntries(activity, {})
            SideEffect { entries = rows }
        }
        val row = entries.single { it.id == C.KEY_HIDE_SYSTEM_RECENTS_CLEAR }
        assertTrue(row.enabled && row.matches("最近任务 清理按钮"))
        assertEquals("general", gestureCategoryFor(row)?.id)
    }

    @Test fun tabQueriesClearIndependentlyAndDispatchResults() {
        lateinit var queries: Map<CatalogTab, MutableState<String>>
        compose { queries = rememberCatalogQueries() }
        var opened = false
        val rows = listOf(
            SettingEntry("window", "悬浮窗", SettingModule.FREEFORM, "窗体布局") {},
            SettingEntry("feedback", "反馈", SettingModule.GENERAL, "工具与诊断", open = { opened = true }) {},
            SettingEntry("theme", "主题", SettingModule.GENERAL, "显示") {},
        )
        queries.getValue(CatalogTab.HOME).value = "悬浮窗"
        queries.getValue(CatalogTab.FEATURES).value = "反馈"
        queries.getValue(CatalogTab.SETTINGS).value = "主题"
        fun result(tab: CatalogTab) = rows.single { it.matches(queries.getValue(tab).value) }.openSearchResult()
        assertEquals(SettingsRoute.Module(SettingModule.FREEFORM, "window"), result(CatalogTab.HOME))
        assertNull(result(CatalogTab.FEATURES))
        assertTrue(opened)
        queries.getValue(CatalogTab.FEATURES).value = ""
        assertEquals(listOf("悬浮窗", "", "主题"), queries.values.map { it.value })
        assertEquals(SettingsRoute.Module(SettingModule.GENERAL, "theme"), result(CatalogTab.SETTINGS))
        assertEquals(SettingsRoute.ProblemDiagnostics, unifiedDiagnosticsEntry {}.openSearchResult())
    }

    @Test fun handledFocusRespectsCollapseAndHighlightExpiresOnOriginalTimer() {
        val row = SettingEntry("blur", "模糊半径", SettingModule.GESTURES, "外观与布局") {}
        val collapsed = mutableStateOf(listOf(row.group))
        val group = pendingFocusGroup(listOf(row), row.id, false)
        assertEquals(row.group, group)
        collapsed.value = collapsed.value - row.group
        assertEquals(0, settingEntryListIndex(listOf(row), row.id))
        val dispatcher = android.os.Handler(activity.mainLooper).asCoroutineDispatcher()
        val frames = BroadcastFrameClock()
        val scope = CoroutineScope(dispatcher + frames)
        val recomposer = Recomposer(scope.coroutineContext)
        view.setParentCompositionContext(recomposer)
        scope.launch { recomposer.runRecomposeAndApplyChanges() }
        lateinit var highlight: State<String?>
        var observedGroups = emptyList<String>()
        compose {
            val current = rememberSearchHighlight(row.id)
            val groups = collapsed.value
            SideEffect {
                highlight = current
                observedGroups = groups
            }
        }
        val clock = ShadowLooper.shadowMainLooper()
        clock.idleFor(Duration.ofMillis(900))
        collapsed.value = listOf(row.group)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        clock.idle()
        frames.sendFrame(System.nanoTime())
        clock.idleFor(Duration.ofMillis(300))
        assertEquals(listOf(row.group), observedGroups)
        assertNull(pendingFocusGroup(listOf(row), row.id, true))
        assertEquals(row.id, highlight.value)
        clock.idleFor(Duration.ofMillis(800))
        assertNull(highlight.value)
        recomposer.cancel()
    }

    @Test fun eachDurationFollowsItsOwnSwitchAndRemainsSearchable() {
        ThumbTriggerSettings.setEnabled(activity, true)
        val catalogs = mutableMapOf<Pair<Boolean, Boolean>, List<SettingEntry>>()
        compose {
            for (single in listOf(true, false)) {
                for (dual in listOf(true, false)) {
                    val settings = DragShareSettings.defaults().toBuilder().setSingleFingerDragEnabled(single)
                        .setTwoFingerBigBangEnabled(dual).build()
                    val rows = portalSettingEntries(activity, settings, true, true, false,
                        {}, {}, {}, {}, {}, {}, { error("Unexpected save") })
                    SideEffect { catalogs[single to dual] = rows }
                }
            }
        }
        assertEquals(4, catalogs.size)
        catalogs.forEach { (switches, entries) ->
            val (single, dual) = switches
            val singleDuration = entries.single { it.matches("单指 确认时间") }
            val dualDuration = entries.single { it.matches("双指 确认时间") }
            assertEquals(single, singleDuration.enabled)
            assertEquals(dual, dualDuration.enabled)
            assertEquals(single, singleDuration.prerequisite == null)
            assertEquals(dual, dualDuration.prerequisite == null)
        }
    }

    @Test fun bothDurationsAreEditableAndSavedIndependentlyAcrossTriggerStates() {
        var entries = emptyList<SettingEntry>()
        fun openPage() = compose {
            val rows = portalSettingEntries(activity, DragShareSettings.readLocal(activity), true, true, false,
                {}, {}, {}, {}, {}, {}, { error("Unexpected save") })
            SideEffect { entries = rows }
        }
        ThumbTriggerSettings.setEnabled(activity, false)
        openPage()
        fun durations() = entries.filter { it.id in listOf("press.duration", "drag.twoFingerLongPressTimeout") }
            .filter { it.enabled && it.prerequisite == null }.map { it.id }
        assertEquals(2, entries.count { it.id == "press.duration" || it.id == "drag.twoFingerLongPressTimeout" })
        assertTrue(durations().isEmpty())
        DragShareSettings.readLocal(activity).toBuilder().setAccessibilityLongPressTimeoutMillis(850).build().saveLocal(activity)
        DragShareSettings.readLocal(activity).toBuilder().setTwoFingerLongPressTimeoutMillis(1200).build().saveLocal(activity)
        ThumbTriggerSettings.setEnabled(activity, true)
        view.disposeComposition()
        openPage()
        assertEquals(2, durations().size)
        val saved = DragShareSettings.readLocal(activity)
        assertEquals(850, saved.accessibilityLongPressTimeoutMillis)
        assertEquals(1200, saved.twoFingerLongPressTimeoutMillis)
    }
}
