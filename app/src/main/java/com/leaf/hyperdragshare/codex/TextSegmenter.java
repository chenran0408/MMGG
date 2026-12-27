// Atomic tokens and zero-width filtering inspired by BigBangTokenizer.kt (GPL-3.0),
// https://github.com/SednaMi/HyperHalo, adapted for MMGG on 2026-12-27.
package com.leaf.hyperdragshare.codex;

import android.content.Context;
import android.icu.text.BreakIterator;

import java.util.ArrayList;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Uses Android ICU word boundaries for the text-segmentation screen. */
final class TextSegmenter {
    private static final TextSegmenter INSTANCE = new TextSegmenter();
    // find() returns non-overlapping matches in source order. Earlier alternatives win ties.
    private static final Pattern ATOMIC_WORD = Pattern.compile(
            "((?i:https?)://[^\\s\\p{Z}\\u200B\\u200C\\u200E\\u200F\\u2060\\uFEFF。！？；”’」』》)]+)"
            + "|(?<![A-Za-z0-9._%+-])[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,63}"
            + "|\\[[^\\s\\p{Z}\\u200B\\u200C\\u200E\\u200F\\u2060\\uFEFF\\[\\]]{1,12}\\]"
            + "|(?<![A-Za-z0-9])[A-Za-z0-9]+(?:[._+-][A-Za-z0-9]+)+");
    private static final String URL_TRAILING = ".,;:!?)]}'\"";
    private static final String INVISIBLE = "\u200B\u200C\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2060\uFEFF";

    private TextSegmenter() {}

    static TextSegmenter get(Context context) {
        return INSTANCE;
    }

    int[] segment(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        BreakIterator wordBreaks = BreakIterator.getWordInstance(Locale.ROOT);
        wordBreaks.setText(text);
        ArrayList<Integer> wordRanges = new ArrayList<>();
        ArrayList<Integer> punctuations = new ArrayList<>();
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        Matcher atoms = ATOMIC_WORD.matcher(text);
        int cursor = 0;
        while (atoms.find()) {
            int start = atoms.start();
            int end = atoms.end();
            if (atoms.start(1) >= 0) {
                while (end > start && URL_TRAILING.indexOf(text.charAt(end - 1)) >= 0) end--;
                if (end <= start) continue;
            }
            if (!characters.isBoundary(start)) start = characters.preceding(start);
            if (!characters.isBoundary(end)) end = characters.following(end);
            appendIcuRanges(text, cursor, start, wordBreaks, characters, wordRanges, punctuations);
            wordRanges.add(start);
            wordRanges.add(end - 1);
            cursor = end;
        }
        appendIcuRanges(text, cursor, text.length(), wordBreaks, characters, wordRanges, punctuations);
        if (wordRanges.isEmpty() && punctuations.isEmpty()) {
            return null;
        }
        int[] result = new int[wordRanges.size() + punctuations.size() + 1];
        int outputIndex = 0;
        for (Integer value : wordRanges) result[outputIndex++] = value;
        result[outputIndex++] = -1;
        for (Integer value : punctuations) result[outputIndex++] = value;
        return result;
    }

    private static void appendIcuRanges(String text, int start, int limit,
            BreakIterator wordBreaks, BreakIterator characters,
            ArrayList<Integer> wordRanges, ArrayList<Integer> punctuations) {
        while (start < limit) {
            int end = Math.min(wordBreaks.following(start), limit);
            if (!characters.isBoundary(end)) end = characters.following(end);
            if (hasWordCodePoint(text, start, end)) {
                wordRanges.add(start);
                wordRanges.add(end - 1);
            } else {
                appendPunctuation(text, start, end, punctuations, characters);
            }
            start = end;
        }
    }

    private static void appendPunctuation(
            String text, int start, int endExclusive, ArrayList<Integer> out, BreakIterator characters) {
        for (int index = start; index < endExclusive;) {
            int next = characters.following(index);
            if (hasVisibleCodePoint(text, index, next)) {
                out.add(index);
                out.add(next - 1);
            }
            index = next;
        }
    }

    private static boolean hasVisibleCodePoint(String text, int start, int endExclusive) {
        for (int offset = start; offset < endExclusive;) {
            int codePoint = text.codePointAt(offset);
            if (codePoint != '\u200D'
                    && (codePoint > 0xFFFF || INVISIBLE.indexOf((char) codePoint) < 0)
                    && !Character.isWhitespace(codePoint)
                    && !Character.isSpaceChar(codePoint)) {
                return true;
            }
            offset += Character.charCount(codePoint);
        }
        return false;
    }

    private static boolean hasWordCodePoint(String text, int start, int endExclusive) {
        for (int index = start; index < endExclusive;) {
            int codePoint = text.codePointAt(index);
            if (Character.isLetterOrDigit(codePoint) || codePoint == '_') {
                return true;
            }
            index += Character.charCount(codePoint);
        }
        return false;
    }
}
