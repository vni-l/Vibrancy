package com.vibrancy.android

internal data class MarkdownMarker(
    val start: Int,
    val end: Int,
    val visibleStart: Int,
    val replacement: String,
) {
    val visibleEnd get() = visibleStart + replacement.length
}

internal fun activeMarkdownSpans(spans: List<MarkdownSpan>, start: Int, end: Int): Set<MarkdownSpan> {
    if (start < 0) return emptySet()
    return spans.filterTo(mutableSetOf()) {
        if (start == end) start in it.contentStart..it.contentEnd || (start > it.start && start < it.end)
        else start < it.end && end > it.start
    }
}

/**
 * Mapeia posições entre o Markdown original e o texto com delimitadores ocultos.
 * O teclado edita os índices originais, enquanto o layout e os toques usam os visíveis.
 */
internal class MarkdownDisplay(spans: List<MarkdownSpan>, val active: Set<MarkdownSpan>) {
    constructor(spans: List<MarkdownSpan>, selectionStart: Int = -1, selectionEnd: Int = -1) :
        this(spans, activeMarkdownSpans(spans, selectionStart, selectionEnd))

    val markers = buildList<MarkdownMarker> {
        var hidden = 0
        fun replace(start: Int, end: Int, replacement: String = "") {
            if (start == end || (lastOrNull()?.end ?: 0) > start) return
            add(MarkdownMarker(start, end, start - hidden, replacement))
            hidden += end - start - replacement.length
        }
        val replacements = spans.filterNot { it in active }.flatMap { span ->
            val prefix = when (span.format) {
                MarkdownFormat.Bullet -> "• "
                MarkdownFormat.Quote -> "│ "
                else -> ""
            }
            listOf(Triple(span.start, span.contentStart, prefix), Triple(span.contentEnd, span.end, ""))
        }.sortedBy { it.first }
        for ((start, end, replacement) in replacements) replace(start, end, replacement)
    }

    fun originalToVisible(offset: Int): Int {
        val marker = markerAt(offset) { it.start } ?: return offset
        return if (offset < marker.end) marker.visibleStart + minOf(offset - marker.start, marker.replacement.length)
        else marker.visibleEnd + offset - marker.end
    }

    fun visibleToOriginal(offset: Int): Int {
        val marker = markerAt(offset) { it.visibleStart } ?: return offset
        return if (offset < marker.visibleEnd) marker.start + offset - marker.visibleStart
        else marker.end + offset - marker.visibleEnd
    }

    private inline fun markerAt(offset: Int, position: (MarkdownMarker) -> Int): MarkdownMarker? {
        var first = 0
        var last = markers.size
        while (first < last) {
            val middle = (first + last) ushr 1
            if (position(markers[middle]) <= offset) first = middle + 1 else last = middle
        }
        return markers.getOrNull(first - 1)
    }
}

// A exclusão de um caractere do delimitador remove as duas pontas do estilo e preserva o conteúdo.
// O texto resultante é conferido para distinguir essa operação de outras edições do teclado.
internal fun removeDeletedMarkup(
    text: String, spans: List<MarkdownSpan>, selectionStart: Int, selectionEnd: Int,
    nextText: String, deletedAt: Int,
): MarkdownInsertion? {
    if (nextText.length != text.length - 1 || deletedAt !in text.indices) return null
    if (selectionStart == selectionEnd) {
        if (selectionStart != deletedAt && selectionStart != deletedAt + 1) return null
    } else if (selectionStart != deletedAt || selectionEnd != deletedAt + 1) return null
    val span = spans.firstOrNull {
        deletedAt in it.start until it.contentStart || deletedAt in it.contentEnd until it.end
    } ?: return null
    if (!nextText.regionMatches(0, text, 0, deletedAt) ||
        !nextText.regionMatches(deletedAt, text, deletedAt + 1, nextText.length - deletedAt)) return null
    val plain = buildString {
        append(text, 0, span.start)
        append(text, span.contentStart, span.contentEnd)
        append(text, span.end, text.length)
    }
    val cursor = if (deletedAt < span.contentStart) span.start else span.start + span.contentEnd - span.contentStart
    return MarkdownInsertion(plain, cursor)
}
