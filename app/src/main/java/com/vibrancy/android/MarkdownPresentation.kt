package com.vibrancy.android

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.em

internal fun presentMarkdown(
    text: String,
    spans: List<MarkdownSpan>,
    display: MarkdownDisplay,
    colors: ColorScheme,
): AnnotatedString = presentMarkdown(text, display, markdownStyles(spans, display, colors))

internal fun presentMarkdown(
    text: String, display: MarkdownDisplay, styles: List<AnnotatedString.Range<SpanStyle>>,
): AnnotatedString {
    return AnnotatedString(visibleMarkdown(text, display), styles)
}

internal fun visibleMarkdown(text: String, display: MarkdownDisplay): String =
    if (display.markers.isEmpty()) text else buildString(text.length) {
        var from = 0
        for (marker in display.markers) {
            append(text, from, marker.start)
            append(marker.replacement)
            from = marker.end
        }
        append(text, from, text.length)
    }

/** Separar estilos do texto permite reutilizá-los ao digitar em uma linha sem marcação. */
internal fun markdownStyles(
    spans: List<MarkdownSpan>, display: MarkdownDisplay, colors: ColorScheme,
): List<AnnotatedString.Range<SpanStyle>> = buildList {
    val emphasisStyles = arrayOfNulls<SpanStyle>(MarkdownFormat.entries.size)
    val markerStyle = markerStyle(colors)
    forEachVisibleStyle(spans, display) { format, start, end ->
        val style = format?.let {
            emphasisStyles[it.ordinal] ?: emphasisStyle(it, colors).also { style -> emphasisStyles[it.ordinal] = style }
        } ?: markerStyle
        add(AnnotatedString.Range(style, start, end))
    }
}

internal fun markerStyle(colors: ColorScheme) = SpanStyle(color = colors.onSurfaceVariant.copy(alpha = 0.55f))

internal fun emphasisStyle(format: MarkdownFormat, colors: ColorScheme): SpanStyle = when (format) {
    MarkdownFormat.Bold -> SpanStyle(fontWeight = FontWeight.Bold)
    MarkdownFormat.Heading -> SpanStyle(fontWeight = FontWeight.Bold, fontSize = 1.17.em)
    MarkdownFormat.Italic, MarkdownFormat.Quote -> SpanStyle(fontStyle = FontStyle.Italic)
    MarkdownFormat.Underline -> SpanStyle(textDecoration = TextDecoration.Underline)
    MarkdownFormat.Strike -> SpanStyle(textDecoration = TextDecoration.LineThrough)
    MarkdownFormat.Code -> SpanStyle(fontFamily = FontFamily.Monospace, background = colors.surfaceContainer)
    MarkdownFormat.Bullet -> SpanStyle()
}

internal inline fun forEachVisibleStyle(
    spans: List<MarkdownSpan>, display: MarkdownDisplay, emit: (MarkdownFormat?, Int, Int) -> Unit,
) {
    for (span in spans) {
        val start = display.originalToVisible(span.contentStart)
        val end = display.originalToVisible(span.contentEnd)
        if (start < end) emit(span.format, start, end)
        if (span in display.active || span.format == MarkdownFormat.Quote || span.format == MarkdownFormat.Bullet) {
            val left = display.originalToVisible(span.start)
            val right = display.originalToVisible(span.end)
            if (left < start) emit(null, left, start)
            if (end < right) emit(null, end, right)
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
internal fun rememberMarkdownPreview(text: String): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(text, colors) { renderMarkdownInReadingMode(text, colors) }
}
