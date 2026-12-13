package com.leaf.hyperdragshare.codex

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.unit.dp

class BigBangSelectionToolbarGeometryTest {
    @Test
    fun compactHeaderShowsOnlyTheSelectionCount() {
        assertEquals("18 字", bigBangHeaderCount(18, 0, false))
        assertEquals("已选 3 / 18", bigBangHeaderCount(18, 3, true))
    }

    @Test
    fun headerStacksWhenWidthOrFontScaleLeavesTooLittleSpaceForItsControls() {
        assertTrue(bigBangHeaderNeedsStack(250.dp, 0.dp, 1.3f))
        assertFalse(bigBangHeaderNeedsStack(380.dp, 0.dp, 1.3f))
        assertTrue(bigBangHeaderNeedsStack(380.dp, 40.dp, 1.4f))
        assertTrue(bigBangHeaderNeedsStack(530.dp, 40.dp, 2f))
        assertFalse(bigBangHeaderNeedsStack(570.dp, 40.dp, 2f))
    }

    @Test
    fun toolbarVisibilityDoesNotChangeDuringAnActiveSelectionGesture() {
        assertEquals(false, selectionToolbarVisibleAfterGesture(false, true, true))
        assertEquals(true, selectionToolbarVisibleAfterGesture(true, false, true))
    }

    @Test
    fun toolbarVisibilityFollowsFinalSelectionAfterGesture() {
        assertEquals(true, selectionToolbarVisibleAfterGesture(false, true, false))
        assertEquals(false, selectionToolbarVisibleAfterGesture(true, false, false))
    }

    @Test
    fun measuredSlotsFoldEditingBeforeTheTargetAndKeepThreeCoreActions() {
        for (width in listOf(320, 360, 411, 419, 420, 600)) {
            for (scale in listOf(1f, 1.3f, 1.5f, 2f)) {
                val available = width - 40
                val minimum = maxOf(48, (22 * scale).toInt() + 12)
                val slots = toolbarSlotCount(available, minimum, (55 * scale).toInt() + 12)
                assertTrue(available / slots >= minimum)
                assertEquals(3, toolbarSlotCount(available, minimum, width))
            }
        }
        assertEquals(5, toolbarSlotCount(400, 48, 80))
        assertEquals(4, toolbarSlotCount(399, 48, 80))
        assertEquals(3, toolbarSlotCount(319, 48, 80))
    }

    @Test fun selectedChipsHaveReadableTextAndVisibleBoundariesForDynamicColors() {
        for (surface in listOf(Color.White, Color(0xFFF4F4F4), Color(0xFF242424), Color.Black)) {
            for (accent in listOf(Color.White, Color.Black, Color.Yellow, Color.Blue, Color(0xFF3578F6))) {
                val fill = chipSelectionColor(accent, surface)
                val text = if (surface.luminance() > 0.18f) Color.White else Color.Black
                fun ratio(other: Color): Float {
                    val a = fill.luminance() + 0.05f
                    val b = other.luminance() + 0.05f
                    return maxOf(a, b) / minOf(a, b)
                }
                assertEquals(1f, fill.alpha)
                assertTrue(ratio(text) >= 4.5f)
                assertTrue(ratio(surface) >= 3f)
            }
        }
    }
}
