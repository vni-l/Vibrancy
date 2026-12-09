package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Test

class ManualMarkupTest {
    private fun visible(text: String, spans: List<MarkdownSpan>): String {
        val view = MarkdownDisplay(spans)
        return buildString {
            var start = 0
            for (marker in view.markers) {
                append(text, start, marker.start)
                append(marker.replacement)
                start = marker.end
            }
            append(text, start, text.length)
        }
    }

    @Test fun unfinishedManualPairsRemainLiteralAndDeleteOneCharacterAtATime() {
        for (format in MarkdownFormat.entries.filterNot { it.isBlock }) {
            val text = format.opening + "ação🌿" + format.closing
            for (length in 1 until text.length) {
                val partial = text.take(length)
                val spans = markdownSpans(partial)
                assertTrue("$format [$partial]", spans.isEmpty())
                assertEquals(partial, visible(partial, spans))
                for (i in partial.indices) {
                    assertNull(removeDeletedMarkup(partial, spans, i + 1, i + 1,
                        partial.removeRange(i, i + 1), i))
                }
            }
        }
        for (text in listOf("**", "****", "~~~~", "<u></u>", "``")) {
            assertEquals(text, visible(text, markdownSpans(text)))
        }
    }

    @Test fun openingInlineMarkersBeforeExistingPlainTextRemainLiteral() {
        for (format in MarkdownFormat.entries.filterNot { it.isBlock }) {
            for (offset in listOf(0, 4)) {
                val base = if (offset == 0) "palavra" else "uma palavra"
                for (length in 1..format.opening.length) {
                    val input = base.replaceRange(offset, offset, format.opening.take(length))
                    val spans = EditorMarkdownParser().parse(input)
                    assertTrue("[$input]", spans.isEmpty())
                    assertEquals(input, visible(input, spans))
                    assertNull(removeDeletedMarkup(input, spans, offset + length, offset + length,
                        input.removeRange(offset + length - 1, offset + length), offset + length - 1))
                }
            }
        }
    }

    @Test fun boldTypedInFrontOfExistingWordStaysLiteralUntilClosing() {
        val parser = EditorMarkdownParser()
        assertEquals("abcde", visible("abcde", parser.parse("abcde")))
        for (input in listOf("*abcde", "**abcde", "**abcde*")) {
            assertEquals(input, visible(input, parser.parse(input)))
        }
        assertEquals("abcde", visible("**abcde**", parser.parse("**abcde**")))
    }

    @Test fun blockPrefixesCanFormatExistingTextButRequireContentOnAnEmptyLine() {
        for (format in MarkdownFormat.entries.filter { it.isBlock }) {
            val input = format.opening + "palavra"
            assertTrue(markdownSpans(format.opening).isEmpty())
            val span = markdownSpans(input).single()
            assertEquals(format, span.format)
            assertEquals("palavra", input.substring(span.contentStart, span.contentEnd))
        }
    }

    @Test fun completedManualPairsHideAndUnwrapFromEitherEnd() {
        for (format in MarkdownFormat.entries.filterNot { it.isBlock }) {
            val text = format.opening + "ação🌿" + format.closing
            val spans = markdownSpans(text)
            assertEquals(listOf(format), spans.map { it.format })
            assertEquals("ação🌿", visible(text, spans))
            for (i in text.indices) {
                if (i in format.opening.length until text.length - format.closing.length) continue
                val next = text.removeRange(i, i + 1)
                for ((start, end) in listOf(i to i, i + 1 to i + 1, i to i + 1)) {
                    assertEquals("ação🌿", removeDeletedMarkup(text, spans, start, end, next, i)?.text)
                }
            }
        }
    }

    @Test fun emptyMenuStylesAreAssistedAndBecomeOrdinaryCompletedMarkupAfterTyping() {
        for (format in MarkdownFormat.entries) {
            val insertion = requireNotNull(insertMarkdown("/", 0, format))
            val menu = MenuMarkup.inserted(insertion, format)
            val spans = editingMarkdownSpans(insertion.text, markdownSpans(insertion.text), menu)
            assertEquals(format, spans.single().format)
            assertEquals("", visible(insertion.text, spans).removePrefix("• ").removePrefix("│ "))
            val text = insertion.text.replaceRange(insertion.cursor, insertion.cursor, "teste")
            val completed = editingMarkdownSpans(text, markdownSpans(text), menu)
            assertEquals(listOf(format), completed.map { it.format })
            assertTrue(visible(text, completed).endsWith("teste"))
            // Reopening the same raw empty template has no menu-session provenance.
            assertTrue(editingMarkdownSpans(insertion.text, markdownSpans(insertion.text), null).isEmpty())
        }
    }

    @Test fun prefixesWaitForContentAndCheckboxConstructionRemainsEditable() {
        for (text in listOf("#", "# ", "## ", ">", "> ", "-", "- ", "1.", "1. ", "- [", "- [ ", "- [ ]", "- [x", "- [x]")) {
            assertTrue("[$text]", markdownSpans(text).isEmpty())
        }
        for (format in MarkdownFormat.entries.filter { it.isBlock }) {
            val text = format.opening + "teste"
            val spans = markdownSpans(text)
            assertEquals(format, spans.single().format)
            assertEquals("teste", removeDeletedMarkup(text, spans, 1, 1, text.removeRange(0, 1), 0)?.text)
        }
        assertEquals(1, editorSections("- [ ] ").count { it.task != null })
        assertEquals(1, editorSections("- [x] tarefa").count { it.task != null })
    }

    @Test fun manualConstructionAndMenuParsingAgreeInLargePages() {
        val prefix = "Uma linha sem formatação.\n".repeat(5000)
        assertTrue(prefix.length > 100_000)
        val parser = EditorMarkdownParser()
        for (format in MarkdownFormat.entries.filterNot { it.isBlock }) {
            val ending = format.opening + "conteúdo" + format.closing
            for (i in 1..ending.length) {
                val raw = prefix + ending.take(i)
                assertEquals(markdownSpans(raw), parser.parse(raw))
            }
        }
    }
}
