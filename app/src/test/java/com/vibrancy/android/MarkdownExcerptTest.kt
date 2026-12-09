package com.vibrancy.android

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import org.junit.Assert.*
import org.junit.Test

class MarkdownExcerptTest {
    private val colors = lightColorScheme()

    @Test fun usesTheSameStylesAsReadingMode() {
        val body = "**forte** e <u>sublinhado</u>\n> uma citação"
        val excerpt = renderMarkdownExcerpt(body, 160, firstLineOnly = false, colors)
        assertEquals(renderMarkdownInReadingMode(body, colors), excerpt)
        assertEquals("forte e sublinhado\n│ uma citação", excerpt.text)
        assertTrue(excerpt.spanStyles.any { it.item.fontWeight == FontWeight.Bold && it.start == 0 && it.end == 5 })
        assertTrue(excerpt.spanStyles.any { it.item.textDecoration == TextDecoration.Underline })
    }

    @Test fun rendersTheLineBeforeClippingSoNoPartialMarkersLeak() {
        val excerpt = renderMarkdownExcerpt("<u>0123456789abcdef</u>\nseguinte", 12, firstLineOnly = true, colors)
        assertEquals("0123456789ab", excerpt.text)
        assertEquals(TextDecoration.Underline, excerpt.spanStyles.single().item.textDecoration)
    }

    @Test fun clipsWithoutSplittingAnEmojiAndKeepsOnlyTheFirstLineWhenRequested() {
        val body = "a😀b\n**segunda**"
        assertEquals("a", renderMarkdownExcerpt(body, 2, firstLineOnly = true, colors).text)
        assertEquals("a😀b", renderMarkdownExcerpt(body, 100, firstLineOnly = true, colors).text)
    }
}
