package com.leaf.hyperdragshare.codex

import java.net.URI

/**
 * Adapted for MMGG on 2026-12-27 from https://github.com/SednaMi/HyperHalo
 * (UrlExtractor.kt, GPL-3.0).
 */
object DeobfuscatedUrlExtractor {
    private val shareCodeRegex = Regex(
        """(?i)(?:(?:提取码|提取碼|访问码|訪問碼|密码|密碼|口令|分享码)(?:[ \t]*[:：=][ \t]*|[ \t]+)?|(?<![A-Za-z])(?:(?:pwd|passcode|password)(?:[ \t]*[:：=][ \t]*|[ \t]+)|code[ \t]*[:：=][ \t]*))[\[\(（【「『]?([0-9A-Za-z]{4,8})(?![0-9A-Za-z])"""
    )
    private val trailingShareCodeOnlyRegex = Regex(
        """(?i)^[\s，,;；、]*(?:(?:提取码|提取碼|访问码|訪問碼|密码|密碼|口令|分享码)(?:[ \t]*[:：=][ \t]*|[ \t]+)?|(?:(?:pwd|passcode|password)(?:[ \t]*[:：=][ \t]*|[ \t]+)|code[ \t]*[:：=][ \t]*))(?:[0-9A-Za-z]{4,8}|\[[0-9A-Za-z]{4,8}\]|\([0-9A-Za-z]{4,8}\)|（[0-9A-Za-z]{4,8}）|【[0-9A-Za-z]{4,8}】|「[0-9A-Za-z]{4,8}」|『[0-9A-Za-z]{4,8}』)[。.\s]*$"""
    )
    private val validCodeRegex = Regex("""^[0-9A-Za-z]{4,8}$""")
    private val bracketEmojiRegex = Regex("""\[[\p{IsHan}]{1,6}\]""")
    private val surrogatePairRegex = Regex("""[\uD800-\uDBFF][\uDC00-\uDFFF]""")
    private val httpStartRegex = Regex("""(?i)https?\s*(?:[:：]\s*)?[/／]\s*[/／]""")
    private val httpSchemePrefixRegex = Regex("""(?i)^https?://""")
    private val secondHttpRegex = Regex("""(?i)https?://""")
    private val domainContinuationRegex = Regex("""^\s+[A-Za-z0-9-]""")
    private val noise = setOf(
        '删', '去', '掉', '空', '格', '点', '防', '和', '谐', '吞', '屏', '蔽', '河', '蟹',
        '字', '中', '文', '汉', '符', '号', '加', '插', '入', '无', '视', '忽', '略', '剔', '除',
    )

    @JvmStatic
    fun findHttpUrl(rawText: String?): String? = findSpan(rawText)?.url

    internal fun findWholeHttpUrl(rawText: String): String? {
        val text = rawText.trim()
        if (text.isEmpty() || '\n' in text || '\r' in text) return null
        val span = findSpan(text) ?: return null
        if (span.prefix.isNotBlank()) return null
        val suffix = span.suffix.trim()
        if (suffix.isEmpty()) return span.url
        if (secondHttpRegex.containsMatchIn(suffix)) return null
        return if (trailingShareCodeOnlyRegex.matches(suffix)) span.url else null
    }

    internal fun stripHttpUrls(rawText: String): String {
        if (rawText.isBlank()) return rawText
        val spans = findAllSpans(rawText)
        if (spans.isEmpty()) return rawText
        val builder = StringBuilder(rawText.length)
        var cursor = 0
        for (span in spans) {
            if (span.start > cursor) builder.append(rawText, cursor, span.start)
            builder.append(' ')
            cursor = maxOf(cursor, span.end)
        }
        if (cursor < rawText.length) builder.append(rawText, cursor, rawText.length)
        return builder.toString()
    }

    private data class ExtractedSpan(val url: String, val start: Int, val end: Int, val prefix: String, val suffix: String)

    private fun findSpan(rawText: String?): ExtractedSpan? = findAllSpans(rawText).firstOrNull()

    private fun findAllSpans(rawText: String?): List<ExtractedSpan> {
        if (rawText.isNullOrBlank()) return emptyList()
        val results = mutableListOf<ExtractedSpan>()
        for (start in httpStartRegex.findAll(rawText)) {
            val schemeCompact = start.value
                .replace('：', ':')
                .replace('／', '/')
                .filterNot(Char::isWhitespace)
            val scheme = if (schemeCompact.contains(':')) schemeCompact
            else schemeCompact.replaceFirst("//", "://")
            var afterScheme = start.range.last + 1
            while (afterScheme < rawText.length && rawText[afterScheme] in " \t\u00A0") afterScheme++
            val rest = rawText.substring(afterScheme)
            val hostEndInRest = findHostEnd(rest)
            val rawAuthority = rest.substring(0, hostEndInRest)
            val restAfterHost = rest.substring(hostEndInRest)
            val pathEndInRest = if (restAfterHost.isNotEmpty() && restAfterHost[0] in "/／?#") {
                restAfterHost.indexOfFirst { it.isWhitespace() || it in "<>{}|\\\"“”。，；、" }
                    .let { if (it < 0) restAfterHost.length else it }
            } else 0
            val rawPath = restAfterHost.substring(0, pathEndInRest)
            val totalEnd = afterScheme + hostEndInRest + pathEndInRest
            val suffix = rawText.substring(totalEnd)
            val cleanedAuthority = rawAuthority
                .replace('：', ':')
                .replace('。', '.')
                .replace(bracketEmojiRegex, "")
                .replace(surrogatePairRegex, "")
                .replace("点", ".")
                .filterNot { it in noise }
            if (cleanedAuthority.endsWith('.') && rawPath.isEmpty() && domainContinuationRegex.containsMatchIn(suffix)) {
                continue
            }
            val cleanedPath = rawPath.replace('／', '/').replace('：', ':')
            var candidate = (scheme + cleanedAuthority + cleanedPath)
                .trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '}', '"', '\'')
            if (!httpSchemePrefixRegex.containsMatchIn(candidate)) continue
            val parsed = runCatching { URI(candidate) }.getOrNull()
            val host = parsed?.host ?: continue
            if (!host.contains('.') || candidate.length <= 8) continue
            results += ExtractedSpan(
                url = candidate,
                start = start.range.first,
                end = totalEnd,
                prefix = rawText.substring(0, start.range.first),
                suffix = suffix,
            )
        }
        return results
    }

    private fun findHostEnd(rest: String): Int {
        var i = 0
        while (i < rest.length) {
            val ch = rest[i]
            if (ch.isWhitespace() || ch in "/／?#<>{}|\\\"“”，；、") break
            i++
        }
        return i
    }

    fun extractShareCode(text: String): String? =
        shareCodeRegex.find(text)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

    fun appendBaiduPanPwdIfNeeded(url: String, code: String?): String {
        val cleanCode = code?.trim().orEmpty()
        if (!validCodeRegex.matches(cleanCode)) return url
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        if (!uri.host.equals("pan.baidu.com", ignoreCase = true)) return url
        if (!uri.rawPath.orEmpty().startsWith("/s/")) return url
        if (uri.rawQuery.orEmpty().split('&').any { it.substringBefore('=').equals("pwd", ignoreCase = true) }) {
            return url
        }
        val separator = if (uri.rawQuery.isNullOrEmpty()) "?" else "&"
        val fragmentAt = url.indexOf('#')
        val target = if (fragmentAt < 0) url else url.substring(0, fragmentAt)
        val fragment = if (fragmentAt < 0) "" else url.substring(fragmentAt)
        return "$target${separator}pwd=$cleanCode$fragment"
    }
}
