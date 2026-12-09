package com.vibrancy.android

/** The supported markup cannot cross LF. Retain spans on complete unchanged lines. */
internal class EditorMarkdownParser {
    private var previous = ""
    private var spans = emptyList<MarkdownSpan>()

    fun parse(text: String): List<MarkdownSpan> {
        if (previous == text) return spans
        val old = previous
        val next = if (old.length < 2048 || text.length < 2048) markdownSpans(text) else {
            val common = minOf(old.length, text.length)
            var prefix = 0
            while (prefix < common && old[prefix] == text[prefix]) prefix++
            val start = text.lastIndexOf('\n', prefix - 1) + 1
            var suffix = 0
            while (suffix < common - prefix && old[old.lastIndex - suffix] == text[text.lastIndex - suffix]) suffix++
            val suffixLine = if (suffix == 0) -1 else text.indexOf('\n', text.length - suffix)
            val end = if (suffixLine < 0) text.length else suffixLine + 1
            val shift = text.length - old.length
            val oldEnd = end - shift
            val changed = markdownSpans(text.substring(start, end))
            // Typing on a plain trailing line leaves every prior style and offset valid.
            if (end == text.length && changed.isEmpty() && spans.none { it.end > start }) spans
            else buildList {
                for (span in spans) if (span.end <= start) add(span)
                for (span in changed) add(span.shiftBy(start))
                for (span in spans) if (span.start >= oldEnd) add(span.shiftBy(shift))
            }
        }
        previous = text
        spans = next
        return next
    }

    private fun MarkdownSpan.shiftBy(delta: Int) = if (delta == 0) this else
        copy(start = start + delta, contentStart = contentStart + delta, contentEnd = contentEnd + delta, end = end + delta)
}
