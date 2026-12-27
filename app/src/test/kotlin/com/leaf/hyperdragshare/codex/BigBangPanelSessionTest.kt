package com.leaf.hyperdragshare.codex

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class BigBangPanelSessionTest {
    private fun BigBangPanelSession.chipPage() = BigBangPanelSession::class.java.getDeclaredField("boomChipPage")
        .apply { isAccessible = true }.get(this) as BoomChipPage

    @Test
    fun directActionFollowsCompletedSelectionAndReturnsToOriginalWhenCleared() {
        val dragged = mutableListOf<String>()
        val host = object : BigBangPanelSession.Actions {
            override fun dismiss() = error("Selection must leave the panel open")
            override fun collapse() = Unit
            override fun searchDirect(text: String) = Unit
            override fun search(text: String, type: Int) = Unit
            override fun dragText(source: View, text: String): Boolean {
                dragged += text
                return false
            }
            override fun openExternal(intent: Intent) = error("Selecting words must not launch an app")
        }
        val session = BigBangPanelSession(RuntimeEnvironment.getApplication(), host)
        try {
            val page = session.chipPage()
            fun flushSelection() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(40))

            val prefix = "https://example.com/"
            val number = "01012345678"
            val url = prefix + number
            session.open(url, -1, -1, savedText(url).apply {
                putIntArray("saved_segment", intArrayOf(0, prefix.lastIndex, prefix.length, url.lastIndex, -1))
            })
            flushSelection()
            assertEquals(url, session.directAction?.intent?.dataString)
            page.selectAll()
            flushSelection()
            assertEquals(url, session.directAction?.intent?.dataString)
            page.mBoomActionHandler.deSelect(0, 0)
            flushSelection()
            assertEquals(Intent.ACTION_DIAL, session.directAction?.intent?.action)
            assertEquals(number, session.directAction?.intent?.data?.schemeSpecificPart)
            assertEquals(false, session.dragSelection(number))
            assertEquals(listOf(number), dragged)
            assertEquals(number, page.selectedTextOrOriginal())
            assertEquals(false, session.dragSelection(url))
            assertEquals(1, dragged.size)
            page.handleClick()
            flushSelection()
            assertEquals(url, session.directAction?.intent?.dataString)

            session.open("普通文字", -1, -1, savedText("普通文字"))
            flushSelection()
            assertNull(session.directAction)
        } finally {
            session.close()
        }
    }

    @Test
    fun undoRestoresTextWithoutChangingHowThePanelWasOpened() {
        for (dragPreview in listOf(true, false)) {
            val session = BigBangPanelSession(RuntimeEnvironment.getApplication(), object : BigBangPanelSession.Actions {
                override fun dismiss() = error("The restored text should stay open")
                override fun collapse() = Unit
                override fun searchDirect(text: String) = Unit
                override fun search(text: String, type: Int) = Unit
                override fun dragText(source: View, text: String) = false
                override fun openExternal(intent: Intent) = Unit
            })
            try {
                val state = savedText("edited").apply {
                    putBundle(BigBangPanelSession.UNDO_EDIT, savedText("original"))
                }
                session.open("edited", -1, -1, state, dragPreview = dragPreview)
                BigBangPanelSession::class.java
                    .getDeclaredMethod("handleMoreAction", BigBangMoreAction::class.java)
                    .apply { isAccessible = true }
                    .invoke(session, BigBangMoreAction.UndoEdit)

                val restored = Bundle().also(session::saveState)
                assertEquals("original", restored.getString("saved_text"))
                val mode = BigBangPanelSession::class.java.getDeclaredField("dragPreviewEnabled\$delegate")
                    .apply { isAccessible = true }.get(session) as State<*>
                assertEquals(dragPreview, mode.value)
            } finally {
                session.close()
            }
        }
    }

    private fun session() = BigBangPanelSession(RuntimeEnvironment.getApplication(), object : BigBangPanelSession.Actions {
        override fun dismiss() = error("Expected the panel to stay open")
        override fun collapse() = Unit
        override fun searchDirect(text: String) = Unit
        override fun search(text: String, type: Int) = Unit
        override fun dragText(source: View, text: String) = false
        override fun openExternal(intent: Intent) = Unit
    })

    @Test
    fun modeSwitchMapsPartialSelectionToSentenceAndBackToAllItsWords() {
        val session = session()
        try {
            val page = session.chipPage()
            val text = "First word. Next sentence."
            session.open(text, -1, -1, savedText(text).apply {
                putIntArray("saved_segment", TextSegmenter.get(RuntimeEnvironment.getApplication()).segment(text))
            })
            page.restoreSelectionNow(sortedSetOf(1))
            assertEquals("word", page.selectedTextOrOriginal())

            fun switchTo(mode: BigBangSegmentationMode) {
                session.setSegmentationMode(mode)
                val pending = Bundle().also(session::saveState)
                assertEquals(mode.name, pending.getString("saved_segmentation_mode"))
                assertNull(pending.getIntArray("saved_segment"))
                assertNotNull(pending.getSerializable("selected_state"))
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
                while (Bundle().also(session::saveState).getIntArray("saved_segment") == null) {
                    check(System.nanoTime() < deadline) { "Segmentation did not finish" }
                    shadowOf(Looper.getMainLooper()).idle()
                    Thread.yield()
                }
                assertNull(page.mSavedData)
                assertEquals("First word.", page.selectedTextOrOriginal())
            }

            switchTo(BigBangSegmentationMode.Sentence)
            assertEquals(setOf(0), page.mBoomActionHandler.mSelectedId)
            switchTo(BigBangSegmentationMode.Word)
            assertEquals(setOf(0, 1, 2), page.mBoomActionHandler.mSelectedId)
        } finally {
            session.close()
        }
    }

    @Test
    fun linkAccentIsReadableOnLightAndDarkChipsAndUsesNormalSelectedText() {
        for (surface in listOf(Color(0xFFF4F4F4), Color(0xFF242424))) {
            for (accent in listOf(Color.Yellow, Color.Blue, Color(0xFF3578F6))) {
                val link = chipSelectionColor(accent, surface, surfaceContrast = 4.5f)
                val a = link.luminance() + 0.05f
                val b = surface.luminance() + 0.05f
                assertTrue(maxOf(a, b) / minOf(a, b) >= 4.5f)
            }
        }
        val session = session()
        try {
            val page = session.chipPage()
            fun chip(text: String): TextView {
                session.open(text, -1, -1, savedText(text))
                return requireNotNull(page.mScroller.findViewById<TextView>(R.id.word))
            }
            val plain = chip("请访问 https://example.com")
            val url = chip("https://example.com")
            assertNotEquals(plain.currentTextColor, url.currentTextColor)
            page.selectAll()
            val selected = intArrayOf(android.R.attr.state_selected)
            assertEquals(plain.textColors.getColorForState(selected, 0), url.currentTextColor)
        } finally {
            session.close()
        }
    }

    @Test
    fun modeSwitchVisibilityFollowsOriginalTextAndAlwaysAllowsReturningToWords() {
        val session = session()
        try {
            for (text in listOf("验证码 482913", "https://example.com/a.b", "你好。")) {
                session.open(text, -1, -1, savedText(text))
                assertEquals(false, session.showSegmentationModeSwitch)
            }
            val text = "你好。明天见！"
            session.open(text, -1, -1, savedText(text))
            assertEquals(true, session.showSegmentationModeSwitch)
            session.open("你好", -1, -1, savedText("你好").apply {
                putString("saved_segmentation_mode", BigBangSegmentationMode.Sentence.name)
            })
            assertEquals(true, session.showSegmentationModeSwitch)
        } finally {
            session.close()
        }
    }

    @Test
    fun segmentationModePersistsAndSmartHintTracksCurrentText() {
        val first = session()
        try {
            first.open("验证码 482913", -1, -1, savedText("验证码 482913"))
            BigBangPanelSession::class.java.getDeclaredMethod("updateSelectionSummary")
                .apply { isAccessible = true }.invoke(first)
            assertEquals("482913", first.smartHint?.copyValue)
            first.setSegmentationMode(BigBangSegmentationMode.Sentence)
            val saved = Bundle().also(first::saveState).apply {
                putString("saved_text", "验证码 482913")
                putIntArray("saved_segment", intArrayOf(0, "验证码 482913".lastIndex, -1))
            }
            val second = session()
            try {
                second.open("ignored", -1, -1, saved)
                assertEquals(BigBangSegmentationMode.Sentence, second.segmentationMode)
            } finally {
                second.close()
            }
        } finally {
            first.close()
        }
    }

    private fun savedText(text: String) = Bundle().apply {
        putString("saved_text", text)
        putIntArray("saved_segment", intArrayOf(0, text.length - 1, -1))
    }
}
