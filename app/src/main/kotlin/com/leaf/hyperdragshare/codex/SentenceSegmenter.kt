package com.leaf.hyperdragshare.codex

/**
 * Adapted for MMGG on 2026-12-27 from https://github.com/SednaMi/HyperHalo
 * (BigBangTokenizer.kt, GPL-3.0).
 */
enum class BigBangSegmentationMode { Word, Sentence }

object SentenceSegmenter {
    private val protected = Regex("(?i)https?://[^\\s\\p{Z}\\u200B\\u200C\\u200E\\u200F\\u2060\\uFEFF。！？；”’」』》)]+|v?\\d+(?:\\.\\d+)+|\\b(?:Mr|Mrs|Ms|Dr|Prof|St|Jr|Sr|vs|etc|e\\.g|i\\.e|U\\.S|U\\.K|No)\\.")
    private val listMarker = Regex("\\s*\\d{1,3}\\.\\s+")
    private val closing = "”’」』》)]\"'"
    private val invisible = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")

    // Each sentence contributes one start/end pair before the final -1.
    fun hasMultipleSentences(text: String?): Boolean = (segment(text)?.size ?: 0) >= 5

    fun segment(text: String?): IntArray? {
        if (text.isNullOrEmpty()) return null
        val spans = mutableListOf<Int>()
        var lineStart = 0
        text.splitToSequence('\n').forEach { line ->
            val lineEnd = lineStart + line.length
            val protectedRanges = protected.findAll(line).map { it.range }.toList()
            var start = lineStart
            var index = 0
            while (index < line.length) {
                val protectedRange = protectedRanges.firstOrNull { index in it }
                if (protectedRange != null) { index = protectedRange.last + 1; continue }
                val segOffset = start - lineStart
                if (index == segOffset) {
                    val marker = listMarker.matchAt(line, segOffset)
                    if (marker != null) {
                        index = marker.range.last + 1
                        continue
                    }
                }
                val character = line[index]
                val englishBoundary = index + 1 == line.length || line[index + 1].isWhitespace() ||
                    line[index + 1] in closing || line[index + 1] in '\u3400'..'\u9fff'
                val endPunctuation = character in "。！？；" || (character in ".!?;" && englishBoundary)
                val ellipsis = line.startsWith("……", index)
                if (endPunctuation || ellipsis) {
                    var end = index + if (ellipsis) 2 else 1
                    while (end < line.length && line[end] in closing) end++
                    addSpan(text, start, lineStart + end, spans)
                    start = lineStart + end
                    index = end
                } else index++
            }
            addSpan(text, start, lineEnd, spans)
            lineStart = lineEnd + 1
        }
        if (spans.isEmpty()) return null
        return spans.toIntArray() + -1
    }

    private fun addSpan(text: String, rawStart: Int, rawEnd: Int, out: MutableList<Int>) {
        var start = rawStart
        var end = rawEnd
        while (start < end && (text[start].isWhitespace() || invisible.matches(text[start].toString()))) start++
        while (end > start && (text[end - 1].isWhitespace() || invisible.matches(text[end - 1].toString()))) end--
        if (start < end) { out += start; out += end - 1 }
    }
}
