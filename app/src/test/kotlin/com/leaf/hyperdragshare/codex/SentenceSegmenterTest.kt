package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SentenceSegmenterTest {
    @Test fun splitsChineseAndEnglishSentencesAndKeepsClosingQuotes() {
        val text = "你好！他说：‘走。’ Next. Last?"
        val segments = requireNotNull(SentenceSegmenter.segment(text))
        assertArrayEquals(intArrayOf(0, 2, 3, 9, 11, 15, 17, 21, -1), segments)
    }

    @Test fun protectsUrlsVersionsAndAbbreviationsAndSplitsLines() {
        val text = "Dr. Lee uses v2.4.8 at https://example.com/a.b Done.\nNext line。"
        val segments = requireNotNull(SentenceSegmenter.segment(text))
        assertEqualsText(text, segments, listOf("Dr. Lee uses v2.4.8 at https://example.com/a.b Done.", "Next line。"))
        val chineseUrlText = "访问 https://example.com。下一句。"
        assertEqualsText(chineseUrlText, requireNotNull(SentenceSegmenter.segment(chineseUrlText)),
            listOf("访问 https://example.com。", "下一句。"))
    }

    @Test fun returnsNullForEmptyOrWhitespaceOnlyText() {
        assertNull(SentenceSegmenter.segment(null))
        assertNull(SentenceSegmenter.segment(" \n　"))
    }

    @Test fun keepsInlineEnglishPunctuationAndLineNumberPeriodsInsideTheirText() {
        val text = "Wait!?Next. 1. First item."
        val segments = requireNotNull(SentenceSegmenter.segment(text))
        assertEqualsText(text, segments, listOf("Wait!?Next.", "1. First item."))
    }

    private fun assertEqualsText(source: String, segments: IntArray, expected: List<String>) {
        val actual = segments.asList().chunked(2).dropLast(1).map { source.substring(it[0], it[1] + 1) }
        org.junit.Assert.assertEquals(expected, actual)
    }
}
