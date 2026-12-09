package com.vibrancy.android

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

@Composable
internal fun rememberEditorValue(text: String, redoOffset: Int?): MutableState<TextFieldValue> {
    val editor = remember {
        mutableStateOf(TextFieldValue(text, selection = TextRange(redoOffset?.coerceIn(0, text.length) ?: 0)))
    }
    var acknowledgedText by remember { mutableStateOf(text) }
    // A normal IME edit already updated this value. Only external changes replace it.
    if (acknowledgedText != text) {
        acknowledgedText = text
        editor.value = reconcileEditorValue(editor.value, text, redoOffset)
    }
    return editor
}

internal fun reconcileEditorValue(current: TextFieldValue, text: String, redoOffset: Int?): TextFieldValue {
    if (current.text == text) return current
    val offset = (redoOffset ?: current.selection.end).coerceIn(0, text.length)
    return TextFieldValue(text, selection = TextRange(offset))
}
