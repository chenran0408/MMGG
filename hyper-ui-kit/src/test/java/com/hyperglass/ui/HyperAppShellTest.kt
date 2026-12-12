package com.hyperglass.ui

import org.junit.Assert.assertThrows
import org.junit.Test

class HyperAppShellTest {
    @Test fun acceptsEveryPageForTwoToFourTabs() {
        for (count in 2..4) for (page in 0 until count) validateHyperTabs(count, page)
    }

    @Test fun rejectsUnsupportedTabCounts() {
        for (count in listOf(0, 1, 5)) {
            assertThrows(IllegalArgumentException::class.java) { validateHyperTabs(count, 0) }
        }
    }

    @Test fun rejectsInvalidInitialPages() {
        assertThrows(IllegalArgumentException::class.java) { validateHyperTabs(2, -1) }
        assertThrows(IllegalArgumentException::class.java) { validateHyperTabs(4, 4) }
    }
}
