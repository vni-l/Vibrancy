package com.vibrancy.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.EditProcessor
import androidx.compose.ui.text.input.SetSelectionCommand
import androidx.compose.ui.text.input.CommitTextCommand
import androidx.compose.ui.text.input.DeleteSurroundingTextCommand
import org.junit.Assert.*
import org.junit.Test

class MarkdownInputTest {
    // Run the exact IME command sequence through Compose's real editing buffer.
    private fun apply(value: TextFieldValue, plan: MarkupDeletion): TextFieldValue {
        val span = plan.span
        val processor = EditProcessor()
        processor.reset(value, null)
        return processor.apply(listOf(
            SetSelectionCommand(span.contentEnd, span.end), CommitTextCommand("", 1),
            SetSelectionCommand(span.start, span.contentStart), CommitTextCommand("", 1),
            SetSelectionCommand(plan.cursor, plan.cursor),
        ))
    }

    @Test fun moreDeletesInTheSameImeBatchFollowTheUnwrappedCursor() {
        val raw = "antes **texto**"
        val value = TextFieldValue(raw, TextRange(raw.length))
        val plan = requireNotNull(markupDeletion(value, markdownSpans(raw), true))
        val processor = EditProcessor()
        processor.reset(value, null)
        val span = plan.span
        val result = processor.apply(listOf(
            SetSelectionCommand(span.contentEnd, span.end), CommitTextCommand("", 1),
            SetSelectionCommand(span.start, span.contentStart), CommitTextCommand("", 1),
            SetSelectionCommand(plan.cursor, plan.cursor),
            DeleteSurroundingTextCommand(1, 0), DeleteSurroundingTextCommand(1, 0),
        ))
        assertEquals("antes tex", result.text)
        assertEquals(result.text.length, result.selection.end)
    }

    @Test fun markerDeletionInEitherDirectionPreservesContentForEveryStyle() {
        for (format in MarkdownFormat.entries) {
            val raw = format.opening + "ação🌿" + format.closing
            val spans = markdownSpans(raw)
            for (at in raw.indices) {
                val marker = at < format.opening.length || at >= raw.length - format.closing.length
                for (backward in listOf(true, false)) {
                    val value = TextFieldValue(raw, TextRange(at + if (backward) 1 else 0))
                    val plan = markupDeletion(value, spans, backward)
                    if (marker) assertEquals("ação🌿", apply(value, requireNotNull(plan)).text)
                    else assertNull(plan)
                }
            }
        }
    }

    @Test fun repeatingBackspaceCrossesFormattedTextWithoutStoppingOrSkippingLetters() {
        val raw = "Antes **forte** e ~~riscado~~ depois"
        var value = TextFieldValue(raw, TextRange(raw.length))
        var count = 0
        while (value.selection.end > 0) {
            val previous = value
            val plan = markupDeletion(value, markdownSpans(value.text), backward = true)
            value = if (plan != null) apply(value, plan) else {
                val at = value.text.offsetByCodePoints(value.selection.end, -1)
                TextFieldValue(value.text.removeRange(at, value.selection.end), TextRange(at))
            }
            assertTrue(value.text.length < previous.text.length)
            assertTrue(value.selection.end < previous.selection.end)
            count++
            assertTrue(count < 100)
        }
        assertEquals("", value.text)
    }

    @Test fun incompleteManualMarkupAndActiveCompositionKeepNormalDeletion() {
        for (raw in listOf("**", "**ab", "~~ab", "<u>ab", "# ", "- [")) {
            assertNull(markupDeletion(TextFieldValue(raw, TextRange(raw.length)), markdownSpans(raw), true))
        }
        val raw = "**ab**"
        assertNull(markupDeletion(TextFieldValue(raw, TextRange(raw.length), TextRange(2, 4)), markdownSpans(raw), true))
        assertNull(markupDeletion(TextFieldValue(raw, TextRange(0, 2)), markdownSpans(raw), false))
    }
}
