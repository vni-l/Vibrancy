package com.vibrancy.android

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.window.PopupProperties

private enum class SlashCategory(val label: String, val icon: Int) {
    Format("Formatação", R.drawable.ic_slash_format),
    Attach("Anexo", R.drawable.ic_slash_attach),
}

private val MarkdownFormat.icon: Int
    get() = when (this) {
        MarkdownFormat.Bold -> R.drawable.ic_slash_bold
        MarkdownFormat.Italic -> R.drawable.ic_slash_italic
        MarkdownFormat.Underline -> R.drawable.ic_slash_underline
        MarkdownFormat.Strike -> R.drawable.ic_slash_strike
        MarkdownFormat.Code -> R.drawable.ic_slash_code
        MarkdownFormat.Heading -> R.drawable.ic_slash_heading
        MarkdownFormat.Quote -> R.drawable.ic_slash_quote
        MarkdownFormat.Bullet -> R.drawable.ic_slash_list
    }

@Composable
private fun SlashIcon(icon: Int, modifier: Modifier = Modifier) {
    Icon(painterResource(icon), contentDescription = null, modifier = modifier.size(20.dp))
}

@Composable
internal fun MarkdownField(
    text: String,
    onChange: (String, Int) -> Unit,
    redoOffset: Int?,
    readOnly: Boolean,
    cursorVisible: Boolean,
    style: TextStyle,
    modifier: Modifier = Modifier,
    notes: List<NoteHeader>,
    showPlaceholder: Boolean,
    viewportHeight: Int,
    focusOffset: Int?,
    onFocusHandled: () -> Unit,
    onBlankTap: () -> Unit,
    onBodyFocused: () -> Unit,
    linkTo: (java.util.UUID) -> NoteEmbed,
    onEmbedInserted: (MarkdownInsertion) -> Unit,
    importAttachment: (android.net.Uri, (NoteEmbed?) -> Unit) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var editor by rememberEditorValue(text, redoOffset)
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var slash by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(cursorVisible) { if (!cursorVisible) slash = null }
    var category by remember(slash) { mutableStateOf<SlashCategory?>(null) }
    var focused by remember { mutableStateOf(false) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pendingImage by rememberSaveable { mutableIntStateOf(-1) }
    var pendingLink by rememberSaveable { mutableIntStateOf(-1) }
    var imageError by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }

    LaunchedEffect(focusOffset, readOnly, importing) {
        if (focusOffset != null && !readOnly && !importing) {
            editor = editor.copy(
                selection = TextRange(focusOffset.coerceIn(0, editor.text.length)),
                composition = null,
            )
            if (focusRequester.requestFocus()) keyboard?.show()
            onFocusHandled()
        }
    }

    fun insertReference(index: Int, embed: NoteEmbed) {
        val edit = insertEmbed(editor.text, index, embed) ?: return
        onEmbedInserted(edit)
    }

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val index = pendingImage
        pendingImage = -1
        if (uri != null && index >= 0) {
            importing = true
            importAttachment(uri) { embed ->
                importing = false
                if (embed == null) imageError = true
                else insertReference(index, embed)
            }
        }
    }
    if (pendingLink >= 0) {
        AlertDialog(
            onDismissRequest = { pendingLink = -1 },
            title = { Text("Vincular uma nota") },
            text = {
                LazyColumn(Modifier.heightIn(max = 300.dp)) {
                    items(notes, key = { it.id.toString() }) { note ->
                        TextButton(onClick = {
                            insertReference(pendingLink, linkTo(note.id))
                            pendingLink = -1
                        }) { Text(note.displayTitle) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pendingLink = -1 }) { Text("Cancelar") } },
        )
    }
    if (imageError) {
        AlertDialog(
            onDismissRequest = { imageError = false },
            title = { Text("Não foi possível importar a imagem") },
            confirmButton = { TextButton(onClick = { imageError = false }) { Text("Fechar") } },
        )
    }
    val raw = editor.text
    val parser = remember { EditorMarkdownParser() }
    var menuMarkup by remember { mutableStateOf<MenuMarkup?>(null) }
    val parsed = remember(raw) { parser.parse(raw) }
    val spans = remember(raw, parsed, menuMarkup) { editingMarkdownSpans(raw, parsed, menuMarkup) }
    val range = if (focused && cursorVisible) editor.composition ?: editor.selection else null
    val active = remember(spans, range) { activeMarkdownSpans(spans, range?.min ?: -1, range?.max ?: -1) }
    val display = remember(spans, active) { MarkdownDisplay(spans, active) }
    val styles = remember(spans, display, colors) { markdownStyles(spans, display, colors) }
    val presented = remember(raw, display, styles) { presentMarkdown(raw, display, styles) }
    val transformation = remember(raw, display, presented) {
        VisualTransformation { original ->
            if (original.text != raw) {
                return@VisualTransformation TransformedText(original, OffsetMapping.Identity)
            }
            TransformedText(
                presented,
                object : OffsetMapping {
                    override fun originalToTransformed(offset: Int) = display.originalToVisible(offset)
                    override fun transformedToOriginal(offset: Int) = display.visibleToOriginal(offset)
                },
            )
        }
    }
    val revealCursor = remember { BringIntoViewRequester() }
    val cursorClearance = with(LocalDensity.current) { 8.dp.toPx() }
    val textLayout = layout
    val cursorLine = if (
        focused && cursorVisible && !readOnly && !importing &&
        textLayout != null && textLayout.lineCount > 0 && textLayout.layoutInput.text.text == presented.text
    ) {
        val offset = display.originalToVisible(editor.selection.end).coerceIn(0, presented.length)
        val caret = textLayout.getCursorRect(offset)
        Rect(0f, caret.top, 1f, caret.bottom + cursorClearance)
    } else null
    // Follow the line through wrapping and Enter. Horizontal cursor movement needs no list scroll.
    LaunchedEffect(cursorLine, viewportHeight) {
        if (cursorLine != null && viewportHeight > 0) {
            withFrameNanos { }
            revealCursor.bringIntoView(cursorLine)
        }
    }

    Box(modifier.fillMaxWidth().redirectBlankEditorTaps(!readOnly && !importing, layout, onBlankTap, cursorVisible) { visible ->
        val offset = display.visibleToOriginal(visible).coerceIn(0, editor.text.length)
        if (focusRequester.requestFocus()) {
            editor = editor.copy(selection = TextRange(offset), composition = null)
            keyboard?.show()
        }
    }) {
        MarkdownInput(
            value = { editor },
            spans = { if (editor.text == raw) spans else parser.parse(editor.text) },
        ) {
            BasicTextField(
                value = editor,
                onValueChange = { next ->
                    val previous = editor
                    val cursor = next.selection.end
                    if (next.selection.collapsed &&
                        previous.composition == null && next.composition == null &&
                        next.text.length == previous.text.length - 1
                    ) {
                        val previousSpans = if (previous.text == raw) spans else parser.parse(previous.text)
                        val deletion = removeDeletedMarkup(
                            previous.text, previousSpans, previous.selection.min, previous.selection.max, next.text, cursor,
                        )
                        if (deletion != null) {
                            slash = null
                            menuMarkup = null
                            editor = TextFieldValue(deletion.text, selection = TextRange(deletion.cursor))
                            onChange(deletion.text, deletion.cursor)
                            return@BasicTextField
                        }
                    }
                    val insertedSlash = next.composition == null && next.selection.collapsed &&
                        next.text.length == previous.text.length + 1 && next.text.getOrNull(cursor - 1) == '/' &&
                        next.text.getOrNull(cursor - 2) != '\\'
                    slash = if (insertedSlash) cursor - 1 else null
                    editor = next
                    if (next.text != previous.text) {
                        menuMarkup = null
                        onChange(next.text, cursor)
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp)
                    .bringIntoViewRequester(revealCursor)
                    .focusRequester(focusRequester).onFocusChanged {
                        focused = it.isFocused
                        if (focused && !readOnly) onBodyFocused()
                        if (!focused) slash = null
                    }.semantics { contentDescription = "Corpo da nota" },
                textStyle = style.copy(color = colors.onSurface),
                cursorBrush = SolidColor(if (cursorVisible) colors.primary else Color.Transparent),
                readOnly = readOnly || importing,
                visualTransformation = transformation,
                onTextLayout = { layout = it },
                decorationBox = { field ->
                    Box(Modifier.fillMaxWidth()) {
                        if (showPlaceholder && editor.text.isBlank()) {
                            Text("Comece a escrever…", color = colors.onSurfaceVariant.copy(alpha = 0.48f), style = style)
                        }
                        field()
                    }
                },
            )
        }
        // The menu does not take input focus from the editor or close the IME.
        Box(Modifier.align(Alignment.TopStart).offset {
            val result = layout
            val cursor = slash
            if (result == null || cursor == null) IntOffset.Zero else {
                val index = display.originalToVisible(cursor).coerceIn(0, result.layoutInput.text.length)
                val rect = result.getCursorRect(index)
                IntOffset(rect.left.toInt(), rect.bottom.toInt())
            }
        }) {
            DropdownMenu(
                expanded = slash != null && !readOnly && cursorVisible,
                onDismissRequest = { slash = null },
                properties = PopupProperties(focusable = false),
            ) {
                val selected = category
                if (selected == null) {
                    for (entry in SlashCategory.entries) {
                        DropdownMenuItem(
                            text = { Text(entry.label) },
                            leadingIcon = { SlashIcon(entry.icon) },
                            trailingIcon = { SlashIcon(R.drawable.ic_slash_chevron) },
                            onClick = { category = entry },
                        )
                    }
                } else {
                    DropdownMenuItem(
                        text = { Text(selected.label, color = colors.primary) },
                        leadingIcon = { SlashIcon(R.drawable.ic_slash_chevron, Modifier.rotate(180f)) },
                        onClick = { category = null },
                    )
                    when (selected) {
                        SlashCategory.Attach -> {
                            DropdownMenuItem(
                                text = { Text("Adicionar imagem") },
                                leadingIcon = { SlashIcon(R.drawable.ic_slash_image) },
                                enabled = !importing,
                                onClick = {
                                    pendingImage = slash ?: -1
                                    slash = null
                                    photoPicker.launch("image/*")
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Prévia de outra nota") },
                                leadingIcon = { SlashIcon(R.drawable.ic_slash_note) },
                                enabled = notes.isNotEmpty(),
                                onClick = {
                                    pendingLink = slash ?: -1
                                    slash = null
                                },
                            )
                        }
                        SlashCategory.Format -> {
                            for (format in MarkdownFormat.entries) {
                                DropdownMenuItem(
                                    text = { Text(format.label) },
                                    leadingIcon = { SlashIcon(format.icon) },
                                    onClick = {
                                        val index = slash
                                        slash = null
                                        val edit = index?.let { insertMarkdown(editor.text, it, format) }
                                        if (edit != null) {
                                            menuMarkup = MenuMarkup.inserted(edit, format)
                                            editor = TextFieldValue(edit.text, selection = TextRange(edit.cursor))
                                            onChange(edit.text, edit.cursor)
                                        }
                                    },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text("Tarefa") },
                                leadingIcon = { SlashIcon(R.drawable.ic_slash_task) },
                                onClick = {
                                    val index = slash
                                    slash = null
                                    if (index != null) insertTask(editor.text, index)?.let(onEmbedInserted)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}
