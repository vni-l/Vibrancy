package com.vibrancy.android

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputInterceptor
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.compose.ui.text.input.TextFieldValue

internal data class MarkupDeletion(val span: MarkdownSpan, val cursor: Int)

internal fun markupDeletion(
    value: TextFieldValue, spans: List<MarkdownSpan>, backward: Boolean,
): MarkupDeletion? {
    if (value.composition != null || !value.selection.collapsed) return null
    val at = value.selection.start - if (backward) 1 else 0
    if (at !in value.text.indices) return null
    val span = spans.firstOrNull {
        at in it.start until it.contentStart || at in it.contentEnd until it.end
    } ?: return null
    val cursor = if (at < span.contentStart) span.start else span.start + span.contentEnd - span.contentStart
    return MarkupDeletion(span, cursor)
}

/**
 * Send both delimiter removals in one IME batch. CoreTextField then receives exactly the
 * text produced by its input connection, so unwrapping does not restart a held Backspace.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun MarkdownInput(
    value: () -> TextFieldValue,
    spans: () -> List<MarkdownSpan>,
    content: @Composable () -> Unit,
) {
    val currentValue = rememberUpdatedState(value)
    val currentSpans = rememberUpdatedState(spans)
    val interceptor = remember {
        PlatformTextInputInterceptor { request, handler ->
            handler.startInputMethod(object : PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: EditorInfo): InputConnection {
                    val connection = request.createInputConnection(outAttributes)
                    return object : InputConnectionWrapper(connection, false) {
                        private var awaitingAcknowledgement: TextFieldValue? = null

                        private fun unwrap(backward: Boolean): Boolean {
                            val valueNow = currentValue.value()
                            // Several delete commands can share one outer IME batch.
                            // Unwrap at most once against an unacknowledged text snapshot.
                            if (awaitingAcknowledgement == valueNow) return false
                            awaitingAcknowledgement = null
                            val at = valueNow.selection.start - if (backward) 1 else 0
                            val character = valueNow.text.getOrNull(at) ?: return false
                            // Ordinary letters need no span lookup during repeated deletion.
                            if (character !in "*~`<u>/#-+. 0123456789") return false
                            val plan = markupDeletion(valueNow, currentSpans.value(), backward) ?: return false
                            // A keyboard can queue commands before Compose acknowledges the previous batch.
                            // In that case the normal delete path remains authoritative.
                            val extracted = connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                                ?: return false
                            if (extracted.startOffset != 0 || extracted.text.toString() != valueNow.text ||
                                extracted.selectionStart != valueNow.selection.start ||
                                extracted.selectionEnd != valueNow.selection.end) return false
                            val span = plan.span
                            awaitingAcknowledgement = valueNow
                            connection.beginBatchEdit()
                            try {
                                connection.setSelection(span.contentEnd, span.end)
                                connection.commitText("", 1)
                                connection.setSelection(span.start, span.contentStart)
                                connection.commitText("", 1)
                                connection.setSelection(plan.cursor, plan.cursor)
                            } finally {
                                connection.endBatchEdit()
                            }
                            return true
                        }

                        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                            if (beforeLength == 1 && afterLength == 0 && unwrap(true)) return true
                            if (beforeLength == 0 && afterLength == 1 && unwrap(false)) return true
                            return super.deleteSurroundingText(beforeLength, afterLength)
                        }

                        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean {
                            if (beforeLength == 1 && afterLength == 0 && unwrap(true)) return true
                            if (beforeLength == 0 && afterLength == 1 && unwrap(false)) return true
                            return super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)
                        }

                        override fun sendKeyEvent(event: KeyEvent): Boolean {
                            if (event.action == KeyEvent.ACTION_DOWN) {
                                if (event.keyCode == KeyEvent.KEYCODE_DEL && unwrap(true)) return true
                                if (event.keyCode == KeyEvent.KEYCODE_FORWARD_DEL && unwrap(false)) return true
                            }
                            return super.sendKeyEvent(event)
                        }
                    }
                }
            })
        }
    }
    InterceptPlatformTextInput(interceptor, content)
}
