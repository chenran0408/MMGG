package com.leaf.hyperdragshare.codex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeobfuscatedUrlExtractorTest {
    @Test fun removesNoiseFromAuthorityAndNormalizesFullWidthSeparators() {
        assertEquals("https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.findHttpUrl("https：／／pan.baidu删.com／s／1abc"))
        assertEquals("https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.findHttpUrl("https://pan.baidu点com/s/1abc"))
        assertEquals("https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.findHttpUrl("https : / / pan.baidu删.com/s/1abc"))
        assertEquals("https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.findHttpUrl("http://localhost/ 或 https://pan.baidu删.com/s/1abc"))
        assertEquals("https://example.com/中文?q=值", DeobfuscatedUrlExtractor.findHttpUrl("https://example.com/中文?q=值"))
        assertEquals("https://example.com?q=防和谐", DeobfuscatedUrlExtractor.findHttpUrl("https://example.com?q=防和谐"))
        assertEquals("https://example.com/a", DeobfuscatedUrlExtractor.findHttpUrl("https://example.com/a。提取码：abcd"))
        assertNull(DeobfuscatedUrlExtractor.findHttpUrl("https://pan.baidu. com/s/1abc"))
        assertNull(DeobfuscatedUrlExtractor.findHttpUrl("没有链接"))
    }

    @Test fun extractsAndAddsBaiduPasswordWithoutReplacingExistingQuery() {
        assertEquals("abcd", DeobfuscatedUrlExtractor.extractShareCode("提取码：abcd"))
        assertEquals("a1b2c3", DeobfuscatedUrlExtractor.extractShareCode("访问码：a1b2c3"))
        assertNull(DeobfuscatedUrlExtractor.extractShareCode("error code 4040"))
        assertEquals("https://pan.baidu.com/s/1abc?pwd=abcd", DeobfuscatedUrlExtractor.appendBaiduPanPwdIfNeeded("https://pan.baidu.com/s/1abc", "abcd"))
        assertEquals("https://pan.baidu.com/s/1abc?x=1&pwd=abcd", DeobfuscatedUrlExtractor.appendBaiduPanPwdIfNeeded("https://pan.baidu.com/s/1abc?x=1", "abcd"))
        assertEquals("https://pan.baidu.com/s/1abc?pwd=old", DeobfuscatedUrlExtractor.appendBaiduPanPwdIfNeeded("https://pan.baidu.com/s/1abc?pwd=old", "abcd"))
        assertEquals("https://evil.example/?r=https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.appendBaiduPanPwdIfNeeded("https://evil.example/?r=https://pan.baidu.com/s/1abc", "abcd"))
        assertEquals("https://pan.baidu.com/s/1abc", DeobfuscatedUrlExtractor.findWholeHttpUrl("https://pan.baidu删.com/s/1abc，提取码：abcd。"))
    }
}
