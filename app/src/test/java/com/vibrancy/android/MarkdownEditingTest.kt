package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Test

class MarkdownEditingTest {
    @Test fun wrapsSlashAndPlacesCursorBetweenMarkers() {
        val edit = requireNotNull(insertMarkdown("antes / depois", 6, MarkdownFormat.Bold))
        assertEquals("antes **** depois", edit.text)
        assertEquals(8, edit.cursor)
        val typed = edit.text.replaceRange(edit.cursor, edit.cursor, "forte")
        assertEquals(MarkdownSpan(MarkdownFormat.Bold, 6, 8, 13, 15), markdownSpans(typed).single())
    }

    @Test fun underlineKeepsHtmlInSourceAndFindsContent() {
        val edit = requireNotNull(insertMarkdown("/", 0, MarkdownFormat.Underline))
        assertEquals("<u></u>", edit.text)
        assertEquals(3, edit.cursor)
        val span = markdownSpans("<u>ação</u>").single()
        assertEquals(MarkdownFormat.Underline, span.format)
        assertEquals("ação", "<u>ação</u>".substring(span.contentStart, span.contentEnd))
    }

    @Test fun blockStartsOnItsOwnLineAndInlineCodeKeepsLiteralMarkers() {
        val edit = requireNotNull(insertMarkdown("texto /", 6, MarkdownFormat.Heading))
        assertEquals("texto \n# ", edit.text)
        assertEquals(edit.text.length, edit.cursor)
        assertEquals(listOf(MarkdownFormat.Code), markdownSpans("`**literal**`").map { it.format })
        assertNull(insertMarkdown("texto", 0, MarkdownFormat.Bold))
    }
}
