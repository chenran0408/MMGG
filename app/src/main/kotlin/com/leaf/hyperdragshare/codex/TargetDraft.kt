package com.leaf.hyperdragshare.codex

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.leaf.hyperdragshare.gestures.config.AppTarget
import com.leaf.hyperdragshare.gestures.config.ConfigContract
import com.leaf.hyperdragshare.gestures.config.ConfigStore
import com.leaf.hyperdragshare.gestures.config.HoneycombPositions
import org.json.JSONArray
import org.json.JSONObject

internal data class TargetDraft(val targets: List<AppTarget>, val positions: HoneycombPositions? = null) {
    fun visible(maximum: Int, unavailable: Set<String> = emptySet()) =
        targets.filterNot { it.positionIdentity() in unavailable }.take(maximum)

    fun remove(owner: String): TargetDraft {
        val next = targets.filterNot { it.positionIdentity() == owner }
        if (next.size == targets.size) return this
        return TargetDraft(next, positions?.reconcile(next.map { it.positionIdentity() }))
    }

    fun place(target: AppTarget, before: String? = null, replace: String? = null, slot: Int? = null): TargetDraft {
        val id = target.positionIdentity()
        if (targets.any { it.positionIdentity() == id }) return this
        val max = if (positions == null) ConfigContract.MAX_FAN_MAX_TARGETS else ConfigContract.MAX_HONEYCOMB_MAX_TARGETS
        if (replace == null && targets.size >= max) return this
        val next = targets.toMutableList()
        val anchor = replace ?: before
        val index = if (anchor == null) next.size else next.indexOfFirst { it.positionIdentity() == anchor }
        if (index < 0) return this
        if (replace == null) next.add(index, target) else next[index] = target
        if (positions == null) return TargetDraft(next)
        val destination = if (replace != null) positions.slots.indexOfFirst { it.owner == replace } else slot
        val base = if (destination != null && destination in 0 until max) positions.withEmptySlots(destination + 1) else positions
        if (slot != null && replace == null && base.slots.getOrNull(slot)?.owner != "") return this
        var grid = base.reconcile(next.map { it.positionIdentity() })
        if (destination != null && destination >= 0) {
            grid = grid.swap(grid.slots.indexOfFirst { it.owner == id }, destination)
        }
        return TargetDraft(next, grid)
    }

    fun moveFan(visible: List<AppTarget>, from: Int, to: Int): TargetDraft {
        if (from == to || from !in visible.indices || to !in visible.indices) return this
        val ordered = visible.toMutableList()
        ordered.add(to, ordered.removeAt(from))
        val iterator = ordered.iterator()
        return copy(targets = targets.map { if (it in visible) iterator.next() else it })
    }

    fun moveCell(from: Int, to: Int): TargetDraft {
        val grid = positions ?: return this
        if (from == to || from !in grid.slots.indices || to !in 0 until ConfigContract.MAX_HONEYCOMB_MAX_TARGETS) return this
        return copy(positions = grid.withEmptySlots(to + 1).swap(from, to))
    }

    fun compact() = copy(positions = HoneycombPositions.compact(targets.map { it.positionIdentity() }, targets.size))

    fun save(store: ConfigStore) {
        if (positions == null) store.setTargets(targets) else store.setHoneycombTargets(targets, positions)
    }

    fun encode() = JSONObject().apply {
        put("targets", JSONArray().apply { targets.forEach { put(it.toJson()) } })
        positions?.let { put("positions", it.serialize()) }
    }.toString()

    companion object {
        fun decode(raw: String): TargetDraft {
            val json = JSONObject(raw)
            val items = json.getJSONArray("targets")
            val targets = (0 until items.length()).map { requireNotNull(AppTarget.fromJson(items.getJSONObject(it))) }
            val grid = if (json.has("positions")) HoneycombPositions.read(
                json.getString("positions"), targets.map { it.positionIdentity() }, targets.size
            ) else null
            return TargetDraft(targets, grid)
        }
    }
}

internal class TargetSession(private val initial: TargetDraft, private val restoredDirty: Boolean = false) {
    val dirty get() = restoredDirty || draft != initial

    fun snapshot(): String = JSONObject().put("dirty", dirty).put("draft", draft.encode()).toString()

    companion object {
        fun restore(snapshot: String): TargetSession {
            val json = JSONObject(snapshot)
            return TargetSession(TargetDraft.decode(json.getString("draft")), json.getBoolean("dirty"))
        }
    }
    var draft by mutableStateOf(initial)
        private set
    private val history = ArrayDeque<TargetDraft>()
    var canUndo by mutableStateOf(false)
        private set

    fun edit(next: TargetDraft) {
        if (draft == next) return
        if (history.size == 32) history.removeFirst()
        history.addLast(draft)
        draft = next
        canUndo = true
    }

    fun undo() {
        draft = history.removeLastOrNull() ?: return
        canUndo = history.isNotEmpty()
    }
}
