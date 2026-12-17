/*
 * Copyright 2026 wchill.
 *
 * See the included NOTICE file for GPLv3 section 7 terms.
 */

package app.morphe.extension.boost.codeblock;

import org.junit.Test;

import static org.junit.Assert.*;

public class CodeBlockHtmlNormalizerTest {
    @Test
    public void feedPreviewPreservesTheRepairedFenceLinesWithoutChangingGenericNormalization() {
        String malformed = "<p>```java</p><p>int first = 1;<br>int second = 2;<br>"
                + "return first &lt; second;</p><p>```</p>";
        String code = "int first = 1;\nint second = 2;\nreturn first &lt; second;";
        String normalized = CodeBlockHtmlNormalizer.normalize(malformed);
        assertTrue(normalized.contains("<pre><code>" + code + "</code></pre>"));
        assertEquals(normalized.replace(code,
                "int first = 1;<br>int second = 2;<br>return first &lt; second;"),
                CodeBlockHtmlNormalizer.normalizeFeedPreview(malformed));
        assertEquals(normalized, CodeBlockHtmlNormalizer.normalize(malformed));
    }

    @Test
    public void feedPreviewConvertsEveryCodeBlockButNotProseInlineCodeOrTagFormatting() {
        String html = "<p>ordinary\nprose <code>inline\ncode</code></p>"
                + "<pre><code>first\r\n\r\n  second\rlast</code></pre>"
                + "<p>between\nblocks</p>"
                + "<PRE class=\"sample\">\n<CODE class=\"language-java\">a\nb</CODE>\n</PRE>";
        String expected = "<p>ordinary\nprose <code>inline\ncode</code></p>"
                + "<pre><code>first<br><br>  second<br>last</code></pre>"
                + "<p>between\nblocks</p>"
                + "<PRE class=\"sample\">\n<CODE class=\"language-java\">a<br>b</CODE>\n</PRE>";
        assertEquals(html, CodeBlockHtmlNormalizer.normalize(html));
        assertEquals(expected, CodeBlockHtmlNormalizer.normalizeFeedPreview(html));
    }

    @Test
    public void feedPreviewPreservesExistingBreaksAndEscapedCodeAndIsIdempotent() {
        String html = "<pre><code>first &lt; second;<br>value &amp; other;\nlast &gt; first;</code></pre>";
        String expected = "<pre><code>first &lt; second;<br>value &amp; other;<br>last &gt; first;</code></pre>";
        assertEquals(expected, CodeBlockHtmlNormalizer.normalizeFeedPreview(html));
        assertEquals(expected, CodeBlockHtmlNormalizer.normalizeFeedPreview(expected));
        assertEquals(html, CodeBlockHtmlNormalizer.normalize(html));
    }

    @Test
    public void feedPreviewLeavesEmptyAndUnrelatedPlainTextAlone() {
        assertNull(CodeBlockHtmlNormalizer.normalizeFeedPreview(null));
        assertEquals("", CodeBlockHtmlNormalizer.normalizeFeedPreview(""));
        String plain = "ordinary\ntext without fenced code";
        assertSame(plain, CodeBlockHtmlNormalizer.normalizeFeedPreview(plain));
    }
}
