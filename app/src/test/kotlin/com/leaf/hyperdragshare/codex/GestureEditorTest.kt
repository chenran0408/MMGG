package com.leaf.hyperdragshare.codex

import android.content.SharedPreferences
import android.database.ContentObserver
import com.leaf.hyperdragshare.gestures.config.AppTarget
import com.leaf.hyperdragshare.gestures.config.ConfigContract as C
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import com.leaf.hyperdragshare.gestures.config.HoneycombPositions
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [35])
class GestureEditorTest {
    private val context = RuntimeEnvironment.getApplication()
    private val store = ConfigStore(context)
    private val targets = (1..5).map { AppTarget("pkg$it/.Main") } + listOf(
        AppTarget("pkg1/.Main", 999), AppTarget.moreApps(),
        AppTarget.launcherShortcut("pkg", "chat", "收藏", "intent:#Intent;end", 10),
    )
    private val owners = targets.map { it.positionIdentity() }
    private val grid = HoneycombPositions.compact(owners, 8).swap(0, 6)

    @Test fun fanMovesOnlyVisibleItemsAndReplacesAtCapacity() {
        val draft = TargetDraft(targets)
        val visible = draft.visible(5, setOf(owners[1]))
        assertEquals(listOf(0, 2, 3, 4, 5), visible.map { targets.indexOf(it) })
        val moved = draft.moveFan(visible, 4, 1)
        assertEquals(listOf(0, 1, 5, 2, 3, 4, 6, 7), moved.targets.map { targets.indexOf(it) })
        val replacement = moved.place(AppTarget.regionOcr(), replace = owners[3])
        assertEquals(AppTarget.regionOcr(), replacement.targets[4])
        assertEquals(targets.takeLast(2), replacement.targets.takeLast(2))
        assertEquals(8, replacement.targets.size)
        assertSame(draft, draft.place(AppTarget("pkg1/pkg1.Main")))
        assertEquals(AppTarget.regionOcr(), draft.place(AppTarget.regionOcr(), before = owners[2]).targets[2])
    }

    @Test fun honeycombVacanciesSwapReplacementCompactAndUndoStayInDraft() {
        val initial = TargetDraft(targets, grid)
        val session = TargetSession(initial)
        val before = store.preferences().all.toMap()
        session.edit(initial.remove(owners[2]))
        assertEquals("", session.draft.positions!!.slots[2].owner)
        session.edit(session.draft.moveCell(6, 2))
        assertEquals(owners[0], session.draft.positions!!.slots[2].owner)
        assertEquals("", session.draft.positions!!.slots[6].owner)
        session.edit(session.draft.place(AppTarget.regionOcr(), slot = 6))
        assertEquals(AppTarget.REGION_OCR_POSITION_ID, session.draft.positions!!.slots[6].owner)
        session.edit(session.draft.moveCell(2, 6))
        session.edit(session.draft.place(targets[2], replace = owners[0]))
        assertEquals(owners[2], session.draft.positions!!.slots[6].owner)
        val manual = session.draft.positions!!.serialize()
        session.edit(session.draft.compact())
        assertNotEquals(manual, session.draft.positions!!.serialize())
        session.undo()
        assertEquals(manual, session.draft.positions!!.serialize())
        assertEquals(before, store.preferences().all)
    }

    @Test fun hiddenOwnersAndHolesSurviveRestoreAndAtomicSave() {
        val draft = TargetDraft(targets, grid).remove(owners[3])
        val restored = TargetDraft.decode(draft.encode())
        assertEquals(draft.positions!!.serialize(), restored.positions!!.serialize())
        assertEquals(draft.targets.map { it.toJson().toString() }, restored.targets.map { it.toJson().toString() })
        store.preferences().edit().putInt(C.KEY_HONEYCOMB_MAX_TARGETS, 5).apply()
        val snapshots = mutableListOf<Map<String, *>>()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, _ -> snapshots.add(prefs.all.toMap()) }
        var notifications = 0
        val observer = object : ContentObserver(null) {
            override fun onChange(selfChange: Boolean) { notifications++ }
        }
        context.contentResolver.registerContentObserver(C.RUNTIME_URI, false, observer)
        store.preferences().registerOnSharedPreferenceChangeListener(listener)
        try {
            restored.save(store)
            ShadowLooper.shadowMainLooper().idle()
            assertEquals(1, notifications)
            assertTrue(snapshots.isNotEmpty())
            assertTrue(snapshots.all { it == store.preferences().all })
        } finally {
            store.preferences().unregisterOnSharedPreferenceChangeListener(listener)
            context.contentResolver.unregisterContentObserver(observer)
        }
        store.preferences().edit().putInt(C.KEY_HONEYCOMB_MAX_TARGETS, 8).apply()
        assertEquals(draft.targets, store.honeycombTargets)
        assertEquals(draft.positions.serialize(), store.honeycombPositions.serialize())
    }

    @Test fun selectedVacancyAndReplacementKeepOtherCellsAfterReopening() {
        val start = TargetDraft(targets, grid).remove(owners[6]).remove(owners[1])
        val placed = start.place(AppTarget.regionOcr(), slot = 10)
        val replaced = placed.place(targets[1], replace = owners[0])
        replaced.save(store)
        val reopened = store.honeycombPositions.slots
        assertEquals(AppTarget.REGION_OCR_POSITION_ID, reopened[10].owner)
        assertEquals(owners[1], reopened[6].owner)
        start.positions!!.slots.forEachIndexed { i, cell ->
            assertEquals(cell.x, reopened[i].x, 0f)
            assertEquals(cell.y, reopened[i].y, 0f)
            if (i != 6) assertEquals(cell.owner, reopened[i].owner)
        }
    }

    @Test fun restoredDraftRemainsSavableWithoutUndoHistory() {
        val session = TargetSession(TargetDraft(targets, grid))
        assertFalse(TargetSession.restore(session.snapshot()).dirty)
        session.edit(session.draft.moveCell(0, 2))
        val restored = TargetSession.restore(session.snapshot())
        assertTrue(restored.dirty)
        assertFalse(restored.canUndo)
        restored.edit(restored.draft.remove(owners[1]))
        restored.undo()
        assertTrue(restored.dirty)
        restored.draft.save(store)
        assertEquals(session.draft.positions!!.serialize(), store.honeycombPositions.serialize())
    }

    @Test fun legacyHoneycombComponentsRoundTripWithSlots() {
        val raw = "[\"pkg1/.Main\",\"pkg2/.Main\"]"
        store.preferences().edit().putString(C.KEY_HONEYCOMB_COMPONENTS, raw).remove(C.KEY_HONEYCOMB_POSITIONS).apply()
        assertEquals(targets.take(2), store.honeycombTargets)
        assertEquals(owners.take(2), store.honeycombPositions.slots.map { it.owner })
    }
}
