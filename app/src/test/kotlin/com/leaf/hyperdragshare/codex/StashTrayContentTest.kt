package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StashTrayContentTest {
    private val photo = entry("photo", "mixed", 1, image = true)
    private val first = entry("first", "mixed", 0)
    private val last = entry("last", "mixed", 2)
    private val other = entry("other", "other", 0)
    private val batches = stashBatches(listOf(last, other, photo, first))

    @Test fun filteringMixedGroupsKeepsDragOrderAndOmitsEmptyGroups() {
        val text = TrayContent(batches, null, TrayFilter.TextOnly)
        assertEquals(listOf(listOf(first, last), listOf(other)), text.rows)
        val images = TrayContent(batches, null, TrayFilter.Images)
        assertEquals(listOf(listOf(photo)), images.rows)
        assertEquals(listOf(first, photo, last), TrayContent(batches, null, TrayFilter.All).rows.first())
    }

    @Test fun switchingFiltersCannotRestoreHiddenRemovalTargets() {
        val all = TrayContent(batches, null, TrayFilter.All)
        val text = TrayContent(batches, null, TrayFilter.TextOnly)
        val selected = text.visibleSelection(all.toggleAll(emptySet()))
        assertEquals(setOf("first", "last", "other"), all.visibleSelection(selected))
        assertTrue(TrayContent(batches, null, TrayFilter.Images).visibleSelection(selected).isEmpty())
    }

    @Test fun groupSelectAllAndRemovalOnlyAffectVisibleMembers() {
        val group = TrayContent(batches, "mixed", TrayFilter.TextOnly)
        assertEquals(listOf(listOf(first), listOf(last)), group.rows)
        val outside = setOf(photo.id, other.id)
        val selected = group.toggleAll(outside + first.id)
        assertEquals(setOf(first.id, last.id), group.visibleSelection(selected))
        assertEquals(outside, group.toggleAll(selected))
        assertTrue(TrayContent(batches, "other", TrayFilter.Images).rows.isEmpty())
    }

    @Test fun refreshDuringConfirmationExcludesNewAndAlreadyRemovedItems() {
        val selected = TrayContent(batches, null, TrayFilter.TextOnly).toggleAll(emptySet())
        val incoming = entry("incoming", "mixed", 3)
        val refreshed = TrayContent(stashBatches(listOf(incoming, first, photo)), null, TrayFilter.TextOnly)
        assertEquals(setOf(first.id), refreshed.visibleSelection(selected))
    }

    private fun entry(id: String, batch: String, order: Int, image: Boolean = false): StashStore.Entry {
        val constructor = StashStore.Entry::class.java.declaredConstructors.single().apply { isAccessible = true }
        return constructor.newInstance(id, if (image) StashStore.KIND_IMAGE else StashStore.KIND_TEXT,
            if (image) null else id, if (image) id else null, if (image) "image/png" else null,
            1L, batch, order) as StashStore.Entry
    }
}
