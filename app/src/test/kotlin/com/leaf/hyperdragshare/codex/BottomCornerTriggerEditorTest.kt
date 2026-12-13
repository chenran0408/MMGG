package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertEquals
import org.junit.Test

class BottomCornerTriggerEditorTest {
    @Test
    fun previewUsesRuntimeGeometryAndDpRounding() {
        val left = bottomCornerHotZoneBounds(
            width = 1080,
            height = 2400,
            topInset = 72,
            widthPercent = 12,
            heightPercent = 18,
            gapDp = 17,
            density = 2.75f,
            right = false,
        )
        val right = bottomCornerHotZoneBounds(
            width = 1080,
            height = 2400,
            topInset = 72,
            widthPercent = 12,
            heightPercent = 18,
            gapDp = 17,
            density = 2.75f,
            right = true,
        )

        assertEquals(0, left.left)
        assertEquals(130, left.right)
        assertEquals(2353, left.bottom)
        assertEquals(1921, left.top)
        assertEquals(1921, right.top)
        assertEquals(2353, right.bottom)
        assertEquals(950, right.left)
        assertEquals(1080, right.right)
    }
}
