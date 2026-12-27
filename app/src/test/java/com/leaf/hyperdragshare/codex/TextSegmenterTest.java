package com.leaf.hyperdragshare.codex;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.icu.text.BreakIterator;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Locale;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = android.app.Application.class)
public final class TextSegmenterTest {
    private final TextSegmenter segmenter = TextSegmenter.get(new android.app.Application());

    @Test
    public void atomicWordsKeepSourceOffsetsAndLeaveTrailingUrlPunctuationOutside() {
        String[] words = {"https://example.com/a.b?q=1", "a.b+tag@example.org", "[doge]",
                "[酷币]", "[滑稽]", "v2.4.8", "3-2-108", "foo_bar-baz", "A-12-34"};
        String text = String.join(" ", words).replace("?q=1", "?q=1.,!?]'");
        int[] result = segmenter.segment(text);
        assertEquals(words.length * 2, separatorIndex(result));
        for (int i = 0; i < words.length; i++) {
            assertEquals(words[i], text.substring(result[2 * i], result[2 * i + 1] + 1));
        }
        assertEquals(text.replace(" ", ""), appendRanges(text, result).toString());
    }

    @Test
    public void standaloneFormatCharactersProduceNoChipsAndKeepEmojiJoins() {
        String invisible = "\u200B\u200C\u200D\u200E\u200F\u202A\u202B\u202C\u202D\u202E\u2060\uFEFF";
        assertNull(segmenter.segment(invisible));
        assertNull(segmenter.segment("\u200D"));
        assertNull(segmenter.segment("\u200B\u200D\u200B"));
        String text = invisible + " 👨‍👩‍👧‍👦 v2.4.8e\u0301";
        int[] result = segmenter.segment(text);
        assertEquals(2, rangesBySourceOrder(result).size());
        assertEquals("👨‍👩‍👧‍👦v2.4.8e\u0301", appendRanges(text, result).toString());

        String urlWithFullWidthSpace = "https://example.com/a\u3000你好 https://example.com/b\u200B";
        int[] urlResult = segmenter.segment(urlWithFullWidthSpace);
        assertEquals("https://example.com/a",
                urlWithFullWidthSpace.substring(urlResult[0], urlResult[1] + 1));
        assertEquals("https://example.com/b",
                urlWithFullWidthSpace.substring(urlResult[4], urlResult[5] + 1));
    }

    @Test
    public void icuBoundariesKeepCombiningAndEmojiGraphemesWhole() {
        for (String glyph : new String[]{"e\u0301", "\uD83D\uDC4D\uD83C\uDFFD",
                "\uD83C\uDDE8\uD83C\uDDF3", "\u2764\uFE0F",
                "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67\u200D\uD83D\uDC66"}) {
            int[] result = segmenter.segment(glyph);
            BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
            characters.setText(glyph);
            int separator = separatorIndex(result);
            for (int i = 0; i < separator; i += 2) {
                assertTrue(characters.isBoundary(result[i]));
                assertTrue(characters.isBoundary(result[i + 1] + 1));
            }
            for (int i = separator + 1; i < result.length; i += 2) {
                assertTrue(characters.isBoundary(result[i]));
                assertTrue(characters.isBoundary(result[i + 1] + 1));
            }
            StringBuilder joined = appendRanges(glyph, result);
            assertEquals(glyph, joined.toString());
        }
    }

    @Test
    public void mixedScriptsKeepSelectableSourceTextAndWhitespaceOffsets() {
        String text = "你好 hello世界 مرحبا 日本語ไทย e\u0301👍🏽!\n";
        int[] result = segmenter.segment(text);
        ArrayList<int[]> ranges = rangesBySourceOrder(result);

        StringBuilder selected = new StringBuilder();
        int previousEnd = 0;
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        for (int[] range : ranges) {
            assertTrue(range[0] >= previousEnd);
            assertTrue(characters.isBoundary(range[0]));
            assertTrue(characters.isBoundary(range[1]));
            selected.append(text, range[0], range[1]);
            previousEnd = range[1];
        }
        assertEquals("你好hello世界مرحبا日本語ไทยe\u0301👍🏽!", selected.toString());
        for (int whitespace : new int[]{2, 10, 16, 23, 31}) {
            assertTrue(Character.isWhitespace(text.charAt(whitespace)));
            assertTrue(ranges.stream().noneMatch(range ->
                    range[0] <= whitespace && whitespace < range[1]));
        }
    }

    @Test
    public void icuFindsMultipleChineseAndThaiWordBoundaries() {
        assertTrue(wordCount("我喜欢苹果") > 1);
        assertTrue(wordCount("ฉันชอบภาษาไทย") > 1);
    }

    @Test
    public void emptyInputDoesNotProduceAnInvalidBigBangSegment() {
        assertNull(segmenter.segment(""));
        assertNull(segmenter.segment(null));
    }

    private int wordCount(String text) {
        return separatorIndex(segmenter.segment(text)) / 2;
    }

    private static int separatorIndex(int[] result) {
        for (int i = 0; i < result.length; i++) {
            if (result[i] == -1) return i;
        }
        throw new AssertionError("Missing word/punctuation separator");
    }

    private static ArrayList<int[]> rangesBySourceOrder(int[] result) {
        int separator = separatorIndex(result);
        ArrayList<int[]> ranges = new ArrayList<>();
        for (int i = 0; i < separator; i += 2) {
            ranges.add(new int[]{result[i], result[i + 1] + 1});
        }
        for (int i = separator + 1; i < result.length; i += 2) {
            ranges.add(new int[]{result[i], result[i + 1] + 1});
        }
        ranges.sort(Comparator.comparingInt(range -> range[0]));
        return ranges;
    }

    private static StringBuilder appendRanges(String text, int[] result) {
        StringBuilder joined = new StringBuilder();
        for (int[] range : rangesBySourceOrder(result)) {
            joined.append(text, range[0], range[1]);
        }
        return joined;
    }
}
