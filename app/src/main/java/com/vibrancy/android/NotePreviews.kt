package com.vibrancy.android

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import kotlinx.coroutines.flow.collectLatest
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalFoundationApi::class)
private object ReadingScrollSpec : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EmbeddedEditor(
    draft: Note,
    redoOffset: Int?,
    notes: List<NoteHeader>,
    model: NotesViewModel,
    readOnly: Boolean,
    cursorVisible: Boolean,
    showPlaceholder: Boolean,
    style: TextStyle,
    onBodyFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sectionIndex = remember(draft.id) { EditorSectionIndex() }
    val sections = remember(draft.body) { sectionIndex.parse(draft.body) }
    val list = rememberLazyListState()
    // One lazy item per section. Warm only nearby images, in scroll order.
    if (!cursorVisible) LaunchedEffect(draft.id, sections, list) {
        snapshotFlow {
            val visible = list.layoutInfo.visibleItemsInfo
            Triple(visible.firstOrNull()?.index, visible.lastOrNull()?.index, list.lastScrolledBackward)
        }.collectLatest { (first, last, backwards) ->
            if (first == null || last == null) return@collectLatest
            val range = if (backwards) first - 1 downTo first - 8 else last + 1..last + 8
            var loaded = 0
            for (index in range) {
                val embed = sections.getOrNull(index)?.attachment?.embed ?: continue
                if (embed.kind != EmbedKind.Image) continue
                val image = embed.copy(owner = draft.id)
                if (model.cachedPhoto(image) == null) model.attachmentPreview(image, 2)
                if (++loaded == 2) break
            }
        }
    }
    var viewportHeight by remember { mutableIntStateOf(0) }
    var focusAt by remember { mutableStateOf<Int?>(null) }
    var viewingImage by remember(draft.id) { mutableStateOf<NoteEmbed?>(null) }
    val showImage: (NoteEmbed) -> Unit = { viewingImage = it }
    // O gesto pode terminar após a recomposição. Consulte o estado atual antes de ir ao fim.
    val editingNow by rememberUpdatedState(cursorVisible)
    val focusEnd = remember(draft.id, model) {
        {
            val current = model.ui.value.draft
            if (!editingNow && current?.id == draft.id) focusAt = current.body.length
        }
    }
    val target = focusAt
    val atEnd = target == draft.body.length
    val focusIndex = when {
        target == null -> -1
        atEnd -> sections.lastIndex
        else -> sections.indexOfFirst { it.text.start == target || it.task?.textStart == target }
    }
    val focusItemVisible by remember(list, focusIndex) {
        derivedStateOf { focusIndex >= 0 && list.layoutInfo.visibleItemsInfo.any { it.index == focusIndex } }
    }
    val contextAboveCursor = with(LocalDensity.current) { 96.dp.roundToPx() }
    LaunchedEffect(focusIndex, focusAt) {
        if (focusIndex >= 0 && focusAt != null && list.layoutInfo.visibleItemsInfo.none { it.index == focusIndex }) {
            list.scrollToItem(focusIndex, scrollOffset = -contextAboveCursor)
        }
    }

    fun replace(start: Int, end: Int, expected: String, replacement: String, caret: Int? = null): Boolean {
        val current = model.ui.value.draft ?: return false
        if (current.id != draft.id || model.ui.value.busy || end > current.body.length) return false
        if (start == 0 && end == current.body.length && current.body == expected) {
            model.edit(body = replacement, caretOffset = caret)
        } else {
            if (!current.body.regionMatches(start, expected, 0, expected.length)) return false
            model.edit(body = current.body.replaceRange(start, end, replacement), caretOffset = caret)
        }
        return true
    }
    // A field may receive several IME events before Compose emits a new section.
    // Keep its latest text so those events continue editing the same range.
    val readingByTouch = !cursorVisible && focusAt == null &&
        LocalInputModeManager.current.inputMode == InputMode.Touch
    val scrollSpec = if (readingByTouch) ReadingScrollSpec else LocalBringIntoViewSpec.current
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
        LazyColumn(
            modifier.onSizeChanged { viewportHeight = it.height }
                .pointerInput(readOnly, cursorVisible, focusEnd) {
                    if (!readOnly && !cursorVisible) detectTapGestures(onTap = { focusEnd() })
                },
            state = list,
            contentPadding = PaddingValues(bottom = 18.dp),
        ) {
            sections.forEachIndexed { index, section ->
                val text = section.text
                item(key = text.key) {
                    val source = draft.body.substring(text.start, text.end)
                    var lastApplied by remember(source, text.start) { mutableStateOf(source) }
                    var fieldStart by remember(source, text.start) { mutableIntStateOf(text.start) }
                    val focusThisItem = focusItemVisible && index == focusIndex
                    MarkdownField(
                        text = source,
                        linkTo = model::linkTo,
                        redoOffset = redoOffset?.takeIf { it in text.start..text.end }?.minus(text.start),
                        onChange = { replacement, cursor ->
                            val end = fieldStart + lastApplied.length
                            val body = model.ui.value.draft?.body
                            val needsLeadingLine = index > 0 && fieldStart == body?.length && replacement.isNotEmpty() &&
                                body?.getOrNull(fieldStart - 1) != '\n'
                            val needsTrailingLine = section.hasBlock && replacement.isNotEmpty() &&
                                body?.getOrNull(end) != '\n' && body?.getOrNull(end) != '\r' &&
                                (end == 0 || body?.getOrNull(end - 1) == '\n')
                            val withLeading = if (needsLeadingLine) "\n$replacement" else replacement
                            val safeReplacement = if (needsTrailingLine) "$withLeading\n" else withLeading
                            val caret = fieldStart + cursor + if (needsLeadingLine) 1 else 0
                            if (replace(fieldStart, end, lastApplied, safeReplacement, caret)) {
                                if (needsLeadingLine) fieldStart++
                                lastApplied = replacement
                            }
                        },
                        readOnly = readOnly,
                        cursorVisible = cursorVisible,
                        style = style,
                        modifier = Modifier.fillMaxWidth(),
                        notes = notes,
                        showPlaceholder = showPlaceholder,
                        viewportHeight = viewportHeight,
                        focusOffset = when {
                            !focusThisItem -> null
                            atEnd -> source.length
                            target == text.start -> 0
                            else -> null
                        },
                        onFocusHandled = { focusAt = null },
                        onBlankTap = focusEnd,
                        onBodyFocused = onBodyFocused,
                        onEmbedInserted = { edit ->
                            if (replace(fieldStart, fieldStart + lastApplied.length, lastApplied, edit.text, fieldStart + edit.cursor)) {
                                focusAt = fieldStart + edit.cursor
                            }
                        },
                        importAttachment = { uri, done ->
                            val before = model.ui.value.draft
                            model.importAttachment(uri) { embed ->
                                val current = model.ui.value.draft
                                if (current?.id == before?.id && current?.body == before?.body) done(embed)
                                else done(null)
                            }
                        },
                    )
                    section.task?.let { task ->
                        val taskText = draft.body.substring(task.textStart, task.textEnd)
                        val fullTask = draft.body.substring(task.start, task.end)
                        var applied by remember(taskText, task.textStart) { mutableStateOf(taskText) }
                        TaskRow(
                            text = taskText, checked = task.checked, enabled = !readOnly, style = style,
                            redoOffset = redoOffset?.takeIf { it in task.textStart..task.textEnd }?.minus(task.textStart),
                            cursorVisible = cursorVisible,
                            viewportHeight = viewportHeight,
                            requestFocus = focusThisItem && !atEnd && target == task.textStart,
                            onFocusHandled = { focusAt = null },
                            onBlankTap = focusEnd,
                            onNext = { focusAt = task.end },
                            onChecked = { checked ->
                                replace(task.checkOffset, task.checkOffset + 1,
                                    draft.body.substring(task.checkOffset, task.checkOffset + 1),
                                    if (checked) "x" else " ")
                            },
                            onEdit = { value, cursor ->
                                val clean = value.replace('\n', ' ').replace('\r', ' ')
                                if (replace(task.textStart, task.textStart + applied.length, applied, clean,
                                        caret = task.textStart + cursor)) applied = clean
                            },
                            onRemove = { replace(task.start, task.end, fullTask, "") },
                        )
                    }
                    section.attachment?.let { block ->
                        val original = draft.body.substring(block.start, block.end)
                        val linked = if (block.embed.kind == EmbedKind.Note) {
                            val id = model.linkedId(draft, block.embed)
                            notes.firstOrNull { it.id == id }
                        } else null
                        AttachmentCard(
                            block.embed.copy(owner = draft.id), linked, model, !readOnly,
                            onViewImage = showImage,
                            remove = { replace(block.start, block.end, original, "") },
                        )
                    }
                }
            }
        }
    }
    viewingImage?.let { image ->
        ImagePreview(image, model, close = { viewingImage = null })
    }
}

@Composable
private fun TaskRow(
    text: String,
    redoOffset: Int?,
    checked: Boolean,
    enabled: Boolean,
    cursorVisible: Boolean,
    viewportHeight: Int,
    style: TextStyle,
    requestFocus: Boolean,
    onFocusHandled: () -> Unit,
    onBlankTap: () -> Unit,
    onNext: () -> Unit,
    onChecked: (Boolean) -> Unit,
    onEdit: (String, Int) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val revealTask = remember { BringIntoViewRequester() }
    var editor by rememberEditorValue(text, redoOffset)
    var focused by remember { mutableStateOf(false) }
    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focused, enabled, cursorVisible, viewportHeight) {
        if (focused && enabled && cursorVisible && viewportHeight > 0) {
            withFrameNanos { }
            revealTask.bringIntoView()
        }
    }
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            if (focus.requestFocus()) keyboard?.show()
            onFocusHandled()
        }
    }
    Row(Modifier.fillMaxWidth().bringIntoViewRequester(revealTask), verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = checked, onCheckedChange = onChecked, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "Concluir tarefa" })
        BasicTextField(
            value = editor,
            onValueChange = { next ->
                val changed = next.text != editor.text
                editor = next
                if (changed) onEdit(next.text, next.selection.end)
            },
            singleLine = true, readOnly = !enabled,
            modifier = Modifier.weight(1f).redirectBlankEditorTaps(enabled && !cursorVisible, textLayout, onBlankTap)
                .focusRequester(focus)
                .onFocusChanged { focused = it.isFocused }
                .semantics { contentDescription = "Texto da tarefa" },
            textStyle = style.copy(
                color = if (checked) colors.onSurfaceVariant else colors.onSurface,
                textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None,
            ),
            cursorBrush = SolidColor(if (cursorVisible) colors.primary else Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            onTextLayout = { textLayout = it },
            decorationBox = { field ->
                Box {
                    if (text.isEmpty()) Text("Nova tarefa", color = colors.onSurfaceVariant, style = style)
                    field()
                }
            },
        )
        IconButton(onClick = onRemove, enabled = enabled,
            modifier = Modifier.semantics { contentDescription = "Remover tarefa" }) {
            Text("×", color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun FeaturedTasks(tasks: List<String>) {
    if (tasks.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        HorizontalDivider(color = colors.onSurface.copy(alpha = 0.12f))
        for (task in tasks) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("□", color = colors.primary, style = MaterialTheme.typography.labelLarge)
                Text(task, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun AttachmentCard(
    embed: NoteEmbed,
    linked: NoteHeader?,
    model: NotesViewModel,
    enabled: Boolean,
    onViewImage: (NoteEmbed) -> Unit,
    remove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isImage = embed.kind == EmbedKind.Image
    var menu by remember(embed) { mutableStateOf(false) }
    var preview by remember(embed) { mutableStateOf(false) }

    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(18.dp)
        val actions = Modifier.clip(shape).combinedClickable(
            enabled = enabled,
            role = Role.Button,
            onClickLabel = if (isImage) "Ver imagem" else linked?.let { "Ver prévia da nota" },
            onClick = {
                if (isImage || linked != null) {
                    focus.clearFocus()
                    keyboard?.hide()
                    if (isImage) onViewImage(embed) else preview = true
                }
            },
            onLongClickLabel = "Mostrar opção Remover",
            onLongClick = { menu = true },
        )
        if (isImage) {
            EmbeddedPhoto(embed, model, actions, enabled)
        } else {
            val excerpt = rememberIndexedExcerpt(linked, model)
            Surface(actions.fillMaxWidth(), shape = shape, color = colors.surfaceContainer) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("NOTA VINCULADA", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                    Text(linked?.displayTitle ?: "Nota indisponível",
                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (excerpt.isNotBlank()) {
                        Text(excerpt,
                            maxLines = 3, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                    }
                }
            }
        }
        DropdownMenu(expanded = menu && enabled, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Remover", color = colors.error) },
                onClick = { menu = false; remove() },
            )
        }
    }
    if (preview && linked != null) {
        val full by produceState<Note?>(null, linked) { value = model.readNote(linked.id) }
        full?.let { source ->
            LinkedNotePreview(
                source, model,
                close = { preview = false },
                open = { preview = false; model.openLinked(linked) },
                onViewImage = onViewImage,
            )
        }
    }
}

internal data class PhotoLoad(val bitmap: Bitmap?, val loading: Boolean, val message: String = "")

@Composable
internal fun rememberPhoto(embed: NoteEmbed, model: NotesViewModel, thumbnail: Boolean, generation: Int): PhotoLoad =
    key(embed, model, thumbnail, generation) {
        val cached = remember { model.cachedPhoto(embed, thumbnail) }
        if (cached != null) PhotoLoad(cached, false)
        else produceState(PhotoLoad(null, true)) {
            var reason = "Não foi possível abrir a imagem."
            val loaded = model.attachmentPreview(embed, if (thumbnail) 8 else 2) { reason = it }
            value = PhotoLoad(loaded, false, reason)
        }.value
    }

@Composable
private fun EmbeddedPhoto(embed: NoteEmbed, model: NotesViewModel, modifier: Modifier = Modifier, editable: Boolean = false) {
    val ui by model.ui.collectAsState()
    var attempt by remember(embed) { mutableIntStateOf(0) }
    val photo = key(attempt) { rememberPhoto(embed, model, false, ui.imageGeneration) }
    val bitmap = photo.bitmap
    var knownRatio by androidx.compose.runtime.saveable.rememberSaveable(embed.id.toString()) { mutableFloatStateOf(0f) }
    val ratio = bitmap?.let { it.width.toFloat() / it.height } ?: knownRatio
    SideEffect { if (ratio > 0f && knownRatio != ratio) knownRatio = ratio }
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        if (bitmap == null) {
            if (!photo.loading) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(photo.message, modifier.padding(6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (imagePaths(ui.draft?.directory.orEmpty().child("note.md"), embed.reference) != null)
                    TextButton(onClick = { attempt++ }) { Text("Tentar novamente") }
                val draft = ui.draft
                if (editable && model.supportsRepair && draft != null && draft.id == embed.owner && !ui.dirty &&
                    photo.message == "Imagem não encontrada." && ui.spaceNotice != rootWarning) {
                    RecoverPhoto(model, draft, embed.reference)
                }
            }
            else if (ratio > 0f) Spacer(Modifier.width(minOf(maxWidth, 320.dp * ratio)).aspectRatio(ratio))
            else Text("Carregando imagem…", modifier.padding(6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@BoxWithConstraints
        }
        val width = minOf(maxWidth, 320.dp * ratio)
        Image(
            remember(bitmap) { bitmap.asImageBitmap() },
            contentDescription = "Foto anexada",
            modifier = Modifier.width(width).aspectRatio(ratio).then(modifier)
                .clip(RoundedCornerShape(16.dp)),
            contentScale = ContentScale.Fit,
        )
    }
}

@Composable
internal fun ImagePreview(embed: NoteEmbed, model: NotesViewModel, close: () -> Unit) {
    val ui by model.ui.collectAsState()
    val generation = ui.imageGeneration
    var bitmap by remember(embed, generation) { mutableStateOf(model.cachedPhoto(embed)) }
    var loading by remember(embed, generation) { mutableStateOf(true) }
    var reason by remember(embed, generation) { mutableStateOf("Não foi possível abrir a imagem.") }
    LaunchedEffect(embed, generation) {
        var failure = "Não foi possível abrir a imagem."
        bitmap = model.attachmentPreview(embed, 1) { failure = it }
        reason = failure
        loading = false
    }
    Dialog(onDismissRequest = close) {
        BoxWithConstraints(Modifier.widthIn(max = 500.dp), contentAlignment = Alignment.Center) {
            val image = bitmap
            if (image != null) {
                val ratio = image.width.toFloat() / image.height
                val width = minOf(maxWidth, minOf(520.dp, maxHeight * 0.85f) * ratio)
                Surface(shape = RoundedCornerShape(24.dp)) {
                    Image(
                        bitmap = remember(image) { image.asImageBitmap() },
                        contentDescription = "Imagem anexada ampliada",
                        modifier = Modifier.width(width).aspectRatio(ratio),
                        contentScale = ContentScale.Fit,
                    )
                }
            } else {
                Surface(shape = RoundedCornerShape(24.dp)) {
                    Box(Modifier.sizeIn(minWidth = 110.dp, minHeight = 96.dp).padding(20.dp),
                        contentAlignment = Alignment.Center) {
                        if (loading) CircularProgressIndicator(Modifier.size(28.dp))
                        else Text(reason, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkedNotePreview(
    note: Note,
    model: NotesViewModel,
    close: () -> Unit,
    open: () -> Unit,
    onViewImage: (NoteEmbed) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val latestOpen by rememberUpdatedState(open)
    val sections by produceState(emptyList<EditorSection>(), note.body) {
        value = withContext(Dispatchers.Default) { editorSections(note.body) }
    }
    Dialog(onDismissRequest = close) {
        Surface(
            Modifier.widthIn(max = 500.dp).fillMaxWidth()
                .pointerInput(note.id) { detectTapGestures(onDoubleTap = { latestOpen() }) }
                .semantics { onClick(label = "Abrir nota completa") { latestOpen(); true } },
            shape = RoundedCornerShape(24.dp),
        ) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                Text("PRÉVIA", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                Spacer(Modifier.height(4.dp))
                Text(note.displayTitle, style = MaterialTheme.typography.titleLarge,
                    maxLines = 3, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(12.dp))
                HorizontalDivider()
                LazyColumn(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp, max = 350.dp),
                    contentPadding = PaddingValues(vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(sections.size, key = { sections[it].text.key }) { index ->
                        val section = sections[index]
                        val part = section.text
                        if (part.start < part.end) {
                            val text = remember(note.body, part) { note.body.substring(part.start, part.end) }
                            Text(rememberMarkdownPreview(text),
                                style = MaterialTheme.typography.bodyMedium)
                        }
                        section.task?.let { task ->
                            val marker = if (task.checked) "☑" else "☐"
                            Text("$marker ${note.body.substring(task.textStart, task.textEnd)}",
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (task.checked) TextDecoration.LineThrough else null)
                        }
                        section.attachment?.embed?.let { embed ->
                            if (embed.kind == EmbedKind.Image) {
                                EmbeddedPhoto(
                                    embed.copy(owner = note.id), model, Modifier.clip(RoundedCornerShape(16.dp))
                                        .clickable(role = Role.Button, onClickLabel = "Ver imagem") { onViewImage(embed.copy(owner = note.id)) },
                                )
                            } else {
                                Text("Nota vinculada", color = colors.primary, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                    if (note.body.isBlank()) item { Text("Nota vazia", color = colors.onSurfaceVariant) }
                }
                HorizontalDivider()
                Text("Toque duas vezes para abrir", Modifier.padding(top = 10.dp),
                    style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun FeaturedPhotos(photos: PhotoSummary, model: NotesViewModel, owner: java.util.UUID, generation: Int) {
    if (photos.thumbnails.isEmpty()) return
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        for (image in photos.thumbnails) key(image, owner, generation) {
            val source = remember { image.copy(owner = owner) }
            val photo = rememberPhoto(source, model, true, generation)
            if (photo.loading || photo.bitmap != null) Surface(Modifier.size(32.dp), shape = RoundedCornerShape(8.dp)) {
                photo.bitmap?.let { thumbnail ->
                    Image(remember(thumbnail) { thumbnail.asImageBitmap() }, contentDescription = null,
                        modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
            }
        }
        if (photos.remaining > 0) {
            Text(
                "+${photos.remaining}",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun RecoverPhoto(model: NotesViewModel, draft: Note, ref: String) {
    var repair by remember(draft, ref) { mutableStateOf<NotesViewModel.Repair?>(null) }
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) model.recoverImage(draft, ref, uri, null) { repair = it }
    }
    TextButton(onClick = { picker.launch("image/*") }) { Text("Localizar imagem original") }
    repair?.let { plan ->
        AlertDialog(onDismissRequest = { repair = null }, title = { Text("Recuperar imagem?") },
            text = { Text("Confirme que escolheu o original de $ref. A cópia idêntica em ${plan.target} será usada nesta nota. Ocorrências: ${plan.count}.") },
            confirmButton = { TextButton(onClick = {
                repair = null
                model.recoverImage(plan.note, plan.ref, plan.original, plan) {}
            }) { Text("Recuperar") } },
            dismissButton = { TextButton(onClick = { repair = null }) { Text("Cancelar") } })
    }
}
