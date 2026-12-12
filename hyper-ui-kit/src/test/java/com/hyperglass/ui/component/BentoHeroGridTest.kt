package com.hyperglass.ui.component

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class BentoHeroGridTest {
    @Test fun allStatusesProvideDistinctIconsAndAdaptiveColors() {
        val icons = BentoStatus.entries.map { status ->
            val spec = BentoStatusCardSpec(status, "Title", "Subtitle")
            assertNotEquals(bentoStatusColors(status, false).first, bentoStatusColors(status, true).first)
            assertNull(spec.onClick)
            spec.icon
        }
        assertEquals(BentoStatus.entries.size, icons.distinct().size)
    }

    @Test fun activeAndInactiveColorsMatchReference() {
        assertEquals(Color(0xFFDFFAE4) to Color(0xFF36D167), bentoStatusColors(BentoStatus.Active, false))
        assertEquals(Color(0xFF1A3825) to Color(0xFF36D167), bentoStatusColors(BentoStatus.Active, true))
        assertEquals(Color(0xFFFDE8E8) to Color(0xFFDC3545), bentoStatusColors(BentoStatus.Inactive, false))
        assertEquals(Color(0xFF3D1C1C) to Color(0xFFDC3545), bentoStatusColors(BentoStatus.Inactive, true))
    }

    @Test fun statusAllowsCustomIconAndAction() {
        var clicks = 0
        val icon = BentoStatus.Accent.defaultIcon
        val spec = BentoStatusCardSpec(BentoStatus.Warning, "Warning", "Details", icon) { clicks++ }
        assertSame(icon, spec.icon)
        spec.onClick?.invoke()
        assertEquals(1, clicks)
    }

    @Test fun narrowOrEnlargedTextUsesFullWidthCards() {
        assertEquals(false, stackBentoCards(360f, 1f))
        assertEquals(true, stackBentoCards(310f, 1f))
        assertEquals(true, stackBentoCards(411f, 1.5f))
        assertEquals(true, stackBentoCards(600f, 2f))
    }
}
