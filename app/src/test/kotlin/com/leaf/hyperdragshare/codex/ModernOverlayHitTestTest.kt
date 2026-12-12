package com.leaf.hyperdragshare.codex

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModernOverlayHitTestTest {
    private val viewport = Rect(0f, 0f, 100f, 200f)

    @Test
    fun onlyTheVisibleIntersectionCanBeHitOnEitherMenuEdge() {
        val leftScrolledItem = Rect(-30f, 20f, 30f, 80f)
        val rightScrolledItem = Rect(80f, 20f, 130f, 80f)
        assertTrue(modernTargetContainsPoint(leftScrolledItem, viewport, 0f, 40f))
        assertFalse(modernTargetContainsPoint(leftScrolledItem, viewport, -1f, 40f))
        assertTrue(modernTargetContainsPoint(rightScrolledItem, viewport, 99f, 40f))
        assertFalse(modernTargetContainsPoint(rightScrolledItem, viewport, 100f, 40f))
    }

    @Test
    fun fullyScrolledItemsAndOutsideCoordinatesCannotHit() {
        assertFalse(modernTargetContainsPoint(Rect(-60f, 20f, -1f, 80f), viewport, 0f, 40f))
        assertFalse(modernTargetContainsPoint(Rect(101f, 20f, 140f, 80f), viewport, 110f, 40f))
        assertFalse(modernTargetContainsPoint(Rect(10f, 20f, 50f, 80f), viewport, 10f, 200f))
    }
}
