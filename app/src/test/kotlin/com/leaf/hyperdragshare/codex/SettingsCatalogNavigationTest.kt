package com.leaf.hyperdragshare.codex

import androidx.activity.ComponentActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.platform.ComposeView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.time.Duration
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class SettingsCatalogNavigationTest {
    @Test fun restartSearchLeadsToRuntimeDiagnostics() {
        for (query in listOf("重启", "重载 作用域", "软重启 android", "运行诊断")) {
            assertTrue(query, matchesRuntimeDiagnostics(query))
        }
    }

    @Test
    fun resultLocationOmitsRepeatedTitleWhileFullTitleRemainsSearchable() {
        val entries = productionEntries(SettingModule.PORTAL)
        assertEquals(SettingModule.PORTAL.groups.toSet(), entries.map { it.group }.toSet())
        val entry = entries.single { it.id == "press.single" }
        assertEquals("传送门与大爆炸 › 触发与识别", entry.location)
        assertEquals("传送门与大爆炸 › 触发与识别 › 单指长按拖拽", entry.path)
        assertTrue(entry.matches("单指 拖拽"))
        assertTrue(entries.single { it.id == "press.dual" }.matches("双指 分词"))
    }

    @Test
    fun actualGestureCatalogEntriesMapExactlyOnceAndKeepSearchFocusDestination() {
        val entries = productionEntries(SettingModule.GESTURES)
        val assignedGroups = GESTURE_SETTING_CATEGORIES.flatMap { it.groups }
        assertEquals(SettingModule.GESTURES.groups.toSet(), assignedGroups.toSet())
        assertEquals(assignedGroups.size, assignedGroups.distinct().size)
        assertTrue("production gesture catalog should not be empty", entries.isNotEmpty())
        assertEquals(entries.size, entries.map { it.id }.distinct().size)
        entries.forEach { entry ->
            assertNotNull("${entry.id} has a category", gestureCategoryFor(entry))
            assertEquals(1, GESTURE_SETTING_CATEGORIES.count { category ->
                entriesForGestureCategory(entries, category).any { it.id == entry.id }
            })
        }
        GESTURE_SETTING_CATEGORIES.forEach { category ->
            val categorized = entriesForGestureCategory(entries, category)
            assertEquals(categorized.size, categorized.map { it.id }.distinct().size)
        }

        val bottomEntry = entries.first { it.id == "bottom_targets" }
        assertEquals("bottom", gestureCategoryFor(bottomEntry)?.id)
        assertTrue(bottomEntry.matches("底角斜滑"))
        val visibleCategoryRows = entriesForGestureCategory(entries, GESTURE_SETTING_CATEGORIES.first { it.id == "bottom" })
            .filter { it.enabled || it.prerequisite == null || it.id == bottomEntry.id }
        assertEquals("bottom_targets", visibleCategoryRows.first().id)
        val honeycomb = GESTURE_SETTING_CATEGORIES.first { it.id == "honeycomb" }
        assertEquals("honeycomb_targets", entriesForGestureCategory(entries, honeycomb).first().id)
        val bottomIndex = settingEntryListIndex(visibleCategoryRows, bottomEntry.id)
        assertNotNull(bottomIndex)
        assertEquals(bottomIndex, settingEntryListKeys(visibleCategoryRows).indexOf(bottomEntry.id))
        assertEquals(
            SettingsFocusTarget(bottomEntry.id, bottomIndex),
            settingsFocusTarget(settingEntryListKeys(visibleCategoryRows), bottomEntry.id),
        )
        assertEquals("bottom", gestureFocusCategoryId(entries, bottomEntry.id))
        assertEquals("module:GESTURES", settingsModuleListKey(SettingModule.GESTURES))
        assertEquals("module:GESTURES:category:bottom", gestureCategoryListKey("bottom"))
    }

    @Test
    fun lastListPositionSurvivesStateSnapshotAndSaverRestore() {
        val store = SettingsScrollPositionStore()
        val moduleKey = "module:GESTURES:categories"
        val bottomKey = "module:GESTURES:category:bottom"
        val finalRootState = LazyListState(5, 18)
        val finalBottomState = LazyListState(7, 36)
        store.save(moduleKey, finalRootState)
        store.save(bottomKey, finalBottomState)

        val saverScope = object : SaverScope {
            override fun canBeSaved(value: Any): Boolean = true
        }
        val saved = with(SettingsScrollPositionStore.Saver) { saverScope.save(store) }
        val restored = SettingsScrollPositionStore.Saver.restore(requireNotNull(saved))
            ?: error("scroll position saver did not restore")

        val restoredRoot = restored.createListState(moduleKey)
        val restoredBottom = restored.createListState(bottomKey)
        assertEquals(5, restoredRoot.firstVisibleItemIndex)
        assertEquals(18, restoredRoot.firstVisibleItemScrollOffset)
        assertEquals(7, restoredBottom.firstVisibleItemIndex)
        assertEquals(36, restoredBottom.firstVisibleItemScrollOffset)
    }

    @Test
    fun lowFrequencyGroupsStartCollapsedWithoutRemovingSettings() {
        assertEquals(
            setOf("菜单外观"),
            defaultCollapsedSettingGroups(SettingModule.PORTAL),
        )
        assertEquals(
            setOf("窗体布局", "窗外操作"),
            defaultCollapsedSettingGroups(SettingModule.FREEFORM),
        )
        assertTrue(defaultCollapsedSettingGroups(SettingModule.GESTURES).isEmpty())
        assertTrue(defaultCollapsedSettingGroups(SettingModule.PORTAL).all {
            it in SettingModule.PORTAL.groups
        })
    }

    @Test
    fun collapsedRowsStayInCatalogAndFocusedRowsCanBeIndexedAfterExpansion() {
        val entries = listOf(
            testEntry("main", "常用"),
            testEntry("tuning", "高级"),
        )
        val collapsed = setOf("高级")
        assertEquals(listOf("group:常用", "main", "group:高级"), settingEntryListKeys(entries, collapsed))
        assertEquals(1, settingEntryListIndex(entries, "main", collapsed))
        assertEquals(3, settingEntryListIndex(entries, "tuning", emptySet()))
        assertEquals(null, settingEntryListIndex(entries, "tuning", collapsed))
    }

    private fun testEntry(id: String, group: String) = SettingEntry(
        id = id,
        title = id,
        module = SettingModule.GENERAL,
        group = group,
        content = {},
    )

    @Test fun islandSearchLocatesTheStashSwitch() {
        val entries = productionEntries(SettingModule.PORTAL)
        val island = entries.single { it.id == "stash.island" }
        assertEquals("中转站与分词", island.group)
        for (query in listOf("超级岛", "岛")) {
            assertTrue(island.matches(query))
            assertNotNull(settingsFocusTarget(settingEntryListKeys(entries), island.id))
        }
    }

    private fun productionEntries(module: SettingModule): List<SettingEntry> {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeView = ComposeView(activity)
        val captured = AtomicReference<List<SettingEntry>?>()
        try {
            activity.setContentView(composeView)
            composeView.setContent {
                val entries = if (module == SettingModule.PORTAL) {
                    portalSettingEntries(activity, DragShareSettings.readLocal(activity), true, true, false,
                        {}, {}, {}, {}, {}, {}, { error("Unexpected save") })
                } else gestureSettingEntries(activity, onManageTargets = {})
                SideEffect { captured.set(entries.filter { it.module == module }) }
            }
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
            while (System.nanoTime() < deadline && captured.get() == null) {
                ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(16))
            }
            return captured.get() ?: error("Compose did not produce gesture setting entries")
        } finally {
            composeView.disposeComposition()
            controller.pause().stop().destroy()
            ShadowLooper.shadowMainLooper().idle()
        }
    }

    @Test fun everyFeatureTabEntryExplainsItsPurpose() {
        SettingModule.entries.filterNot { it == SettingModule.GENERAL }.forEach {
            assertTrue(it.title, !it.featureSummary().isNullOrBlank())
        }
    }
}
