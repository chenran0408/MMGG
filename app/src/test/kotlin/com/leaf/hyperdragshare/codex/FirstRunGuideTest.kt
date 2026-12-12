package com.leaf.hyperdragshare.codex

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FirstRunGuideTest {
    @Test fun confirmationPersistsAndManualReopenStillWorks() {
        val context = RuntimeEnvironment.getApplication()
        val preferences = context.getSharedPreferences("first_run_guide", Context.MODE_PRIVATE)
        fun visible(requested: Boolean) = guideVisible(requested, true, preferences.getBoolean("confirmed", false))
        assertTrue(visible(false))
        assertFalse(guideVisible(false, false, false))
        var dismissals = 0
        var navigations = 0
        confirmGuide(context, { dismissals++ }, null)
        assertFalse(visible(false))
        assertTrue(visible(true))
        assertEquals(1, dismissals)
        assertEquals(0, navigations)
        confirmGuide(context, { dismissals++ }) { navigations++ }
        assertEquals(2, dismissals)
        assertEquals(1, navigations)
    }
}
