package com.hyperglass.ui.util

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PageScaffoldOs3Test {
    @Test fun standaloneUsesDefaultHost() = assertTrue(os3PageOwnsPopupHost(false))
    @Test fun tabUsesOnlyShellHost() = assertFalse(os3PageOwnsPopupHost(true))
}
