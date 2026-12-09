package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Test

class MarkdownDisplayTest {
    @Test fun hidesOnlyMarkersOutsideTheActiveRangeAndPreservesCursorOffsets() {
        val raw = "a **forte** e <u>ação</u>."
        val spans = markdownSpans(raw)
        val closed = MarkdownDisplay(spans)
        assertEquals("a forte e ação.", visible(raw, closed))
        assertEquals(4, closed.visibleToOriginal(2))
        assertEquals(11, closed.visibleToOriginal(7))
        for (offset in 0.."a forte e ação.".length) {
            assertEquals(offset, closed.originalToVisible(closed.visibleToOriginal(offset)))
        }
        assertEquals("a **forte** e ação.", visible(raw, MarkdownDisplay(spans, 5, 5)))
        assertEquals("a forte e <u>ação</u>.", visible(raw, MarkdownDisplay(spans, 15, 17)))
    }

    @Test fun blockFormattingAndEmptyInlineInsertionMapWithoutLosingText() {
        val raw = "# Título\n- lista\n> frase"
        assertEquals("Título\n• lista\n│ frase", visible(raw, MarkdownDisplay(markdownSpans(raw))))

        val italic = requireNotNull(insertMarkdown("/", 0, MarkdownFormat.Italic))
        val spans = editingMarkdownSpans(italic.text, markdownSpans(italic.text), MenuMarkup.inserted(italic, MarkdownFormat.Italic))
        assertEquals("**", visible(italic.text, MarkdownDisplay(spans, italic.cursor, italic.cursor)))
        assertEquals("", visible(italic.text, MarkdownDisplay(spans)))
    }

    @Test fun deletingAnyDelimiterUnwrapsTheStyleAndPreservesItsContent() {
        for (format in MarkdownFormat.entries) {
            val raw = format.opening + "ação😀" + format.closing
            val spans = markdownSpans(raw)
            for (i in raw.indices) {
                val next = raw.removeRange(i, i + 1)
                for ((start, end) in listOf(i to i, i + 1 to i + 1, i to i + 1)) {
                    val edit = removeDeletedMarkup(raw, spans, start, end, next, i)
                    if (i < format.opening.length || i >= raw.length - format.closing.length) {
                        assertEquals(MarkdownInsertion("ação😀", if (i < format.opening.length) 0 else "ação😀".length), edit)
                    } else assertNull(edit)
                }
            }
        }
    }

    private fun visible(text: String, display: MarkdownDisplay) = buildString {
        var from = 0
        for (marker in display.markers) {
            append(text, from, marker.start)
            append(marker.replacement)
            from = marker.end
        }
        append(text, from, text.length)
    }
}
