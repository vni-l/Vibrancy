package com.vibrancy.android

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun presentMarkdown(
    text: String,
    spans: List<MarkdownSpan>,
    display: MarkdownDisplay,
    colors: ColorScheme,
): AnnotatedString = presentMarkdown(text, display, markdownStyles(spans, display, colors))

internal fun presentMarkdown(
    text: String, display: MarkdownDisplay, styles: List<AnnotatedString.Range<SpanStyle>>,
): AnnotatedString {
    val visible = if (display.markers.isEmpty()) text else buildString(text.length) {
        var from = 0
        for (marker in display.markers) {
            append(text, from, marker.start)
            append(marker.replacement)
            from = marker.end
        }
        append(text, from, text.length)
    }
    return AnnotatedString(visible, styles)
}

/** Separar estilos do texto permite reutilizá-los ao digitar em uma linha sem marcação. */
internal fun markdownStyles(
    spans: List<MarkdownSpan>, display: MarkdownDisplay, colors: ColorScheme,
): List<AnnotatedString.Range<SpanStyle>> = buildList {
    fun style(style: SpanStyle, start: Int, end: Int) {
        val a = display.originalToVisible(start)
        val b = display.originalToVisible(end)
        if (a < b) add(AnnotatedString.Range(style, a, b))
    }
    val markerStyle = SpanStyle(color = colors.onSurfaceVariant.copy(alpha = 0.55f))
    val emphasisStyles = arrayOfNulls<SpanStyle>(MarkdownFormat.entries.size)
    for (span in spans) {
        val emphasis = emphasisStyles[span.format.ordinal] ?: when (span.format) {
            MarkdownFormat.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
            MarkdownFormat.Heading -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.17.em)
            MarkdownFormat.Italic, MarkdownFormat.Quote -> SpanStyle(fontStyle = FontStyle.Italic)
            MarkdownFormat.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
            MarkdownFormat.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
            MarkdownFormat.Code -> SpanStyle(fontFamily = FontFamily.Monospace, background = colors.surfaceContainer)
            MarkdownFormat.Bullet -> SpanStyle()
        }.also { emphasisStyles[span.format.ordinal] = it }
        style(emphasis, span.contentStart, span.contentEnd)
        if (span in display.active || span.format == MarkdownFormat.Quote || span.format == MarkdownFormat.Bullet) {
            style(markerStyle, span.start, span.contentStart)
            style(markerStyle, span.contentEnd, span.end)
        }
    }
}

internal fun renderMarkdownInReadingMode(text: String, colors: ColorScheme): AnnotatedString {
    val spans = markdownSpans(text)
    return presentMarkdown(text, spans, MarkdownDisplay(spans), colors)
}

internal fun renderMarkdownExcerpt(
    body: String,
    limit: Int,
    firstLineOnly: Boolean,
    colors: ColorScheme,
): AnnotatedString {
    val source = noteExcerpt(body, limit, completeLastLine = true)
    val preview = renderMarkdownInReadingMode(if (firstLineOnly) source.substringBefore('\n') else source, colors)
    if (preview.length <= limit) return preview
    val end = if (preview[limit].isLowSurrogate() && preview[limit - 1].isHighSurrogate()) limit - 1 else limit
    return preview.subSequence(0, end)
}

@Composable
internal fun rememberMarkdownExcerpt(body: String, limit: Int, firstLineOnly: Boolean = false): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    val preview by produceState(AnnotatedString(""), body, limit, firstLineOnly, colors) {
        value = withContext(Dispatchers.Default) { renderMarkdownExcerpt(body, limit, firstLineOnly, colors) }
    }
    return preview
}

@Composable
internal fun rememberMarkdownPreview(text: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(text, colors) { renderMarkdownInReadingMode(text, colors) }
}
