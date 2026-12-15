package com.vibrancy.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
internal fun LibraryScreen(
    state: NotesState,
    notes: List<NoteHeader>,
    searching: Boolean,
    awaitingResults: Boolean,
    listState: LazyListState,
    expandedFolder: String?,
    onFolderExpanded: (String?) -> Unit,
    creatingFolder: Boolean,
    closeCreate: () -> Unit,
    model: NotesViewModel,
    open: (NoteHeader) -> Unit,
    onActionsRequested: () -> Unit,
) {
    val library = state.library
    val groups = remember(notes, library) { notes.groupBy { library.folderFor(it.id) } }
    val sortedFolders = remember(library.folders) {
        library.folders.entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.value })
    }
    val colors = MaterialTheme.colorScheme
    var movingId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var folderActionsId by rememberSaveable { mutableStateOf<String?>(null) }
    var removingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    var openingFolder by remember { mutableStateOf<String?>(null) }
    val folderReveal = remember(expandedFolder) {
        Animatable(if (expandedFolder != null && expandedFolder == openingFolder) 0f else 1f)
    }
    LaunchedEffect(folderReveal) {
        if (folderReveal.value < 1f) folderReveal.animateTo(1f, tween(durationMillis = 240))
    }
    val unfiled = groups[null].orEmpty()
    val folders = remember(sortedFolders, groups, searching) {
        if (searching) sortedFolders.filter { !groups[it.key].isNullOrEmpty() } else sortedFolders
    }

    fun showNoteActions(note: NoteHeader) {
        onActionsRequested()
        movingId = note.id.toString()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(top = 6.dp, bottom = 88.dp),
    ) {
        if (!state.libraryReadable) item {
            Column(Modifier.padding(vertical = 8.dp)) {
                Text("Não foi possível ler as pastas.", color = colors.error)
                TextButton(onClick = { model.reload() }, enabled = !state.busy) { Text("Tentar novamente") }
            }
        }
        if (!state.busy && !state.indexing && !awaitingResults && notes.isEmpty() && folders.isEmpty()) item {
            Text(
                if (searching) "Nenhuma página encontrada." else "As notas aparecerão aqui.",
                Modifier.padding(vertical = 16.dp),
                color = colors.onSurfaceVariant,
            )
        }
        folders.forEach { (id, name) ->
            val key = id.toString()
            val expanded = expandedFolder == key
            item(key = "folder:$key", contentType = "folder") {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                        .clip(RoundedCornerShape(15.dp))
                        .semantics { stateDescription = if (expanded) "Expandida" else "Recolhida" }
                        .combinedClickable(
                            enabled = !state.busy,
                            role = Role.Button,
                            onClickLabel = if (expanded) "Recolher pasta" else "Expandir pasta",
                            onClick = {
                                openingFolder = if (expanded) null else key
                                onFolderExpanded(openingFolder)
                            },
                            onLongClickLabel = "Ações da pasta",
                            onLongClick = { folderActionsId = key; onActionsRequested() },
                        ),
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(15.dp),
                ) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painterResource(
                                if (expanded) R.drawable.ic_library_folder_open else R.drawable.ic_library_folder,
                            ),
                            contentDescription = null,
                            modifier = Modifier.size(19.dp),
                            tint = colors.primary,
                        )
                        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Icon(
                            painterResource(R.drawable.ic_slash_chevron), contentDescription = null,
                            modifier = Modifier.size(16.dp).rotate(if (expanded) 90f else 0f),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            if (expanded) {
                val contents = groups[id].orEmpty()
                if (contents.isEmpty()) item(key = "empty:$key") {
                    Text("Nenhuma nota nesta pasta.", Modifier.revealFolderRow { folderReveal.value }
                        .padding(start = 24.dp, top = 6.dp, bottom = 10.dp),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                }
                items(contents, key = { it.id.toString() }, contentType = { "note" }) { note ->
                    LibraryNoteRow(note, indented = true, state.busy, state.libraryReadable, open, ::showNoteActions,
                        modifier = Modifier.revealFolderRow { folderReveal.value })
                }
            }
        }
        if (unfiled.isNotEmpty()) {
            if (folders.isNotEmpty()) item(key = "unfiled") {
                Text("Sem pasta", Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
                    style = MaterialTheme.typography.labelMedium, color = colors.primary)
            }
            items(unfiled, key = { it.id.toString() }, contentType = { "note" }) { note ->
                LibraryNoteRow(note, indented = false, state.busy, state.libraryReadable, open, ::showNoteActions)
            }
        }
    }

    if (creatingFolder) {
        var name by rememberSaveable { mutableStateOf("") }
        val duplicate = name.isNotBlank() && library.folders.values.any { it.equals(name.trim(), ignoreCase = true) }
        AlertDialog(
            onDismissRequest = { if (!state.busy) closeCreate() },
            title = { Text("Nova pasta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        name, { if (it.length <= 60) name = it },
                        label = { Text("Nome da pasta") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        isError = duplicate,
                        supportingText = if (duplicate) ({ Text("Esse nome já está em uso.") }) else null,
                    )
                    state.error?.let { Text(it, color = colors.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !state.busy && name.isNotBlank() && !duplicate, onClick = {
                    model.createFolder(name) { id -> onFolderExpanded(id.toString()); closeCreate() }
                }) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = closeCreate, enabled = !state.busy) { Text("Cancelar") } },
        )
    }

    val moving = remember(state.notes, movingId) { state.notes.firstOrNull { it.id.toString() == movingId } }
    if (moving != null) {
        val current = library.folderFor(moving.id)
        val preview = rememberIndexedExcerpt(moving, model)
        AlertDialog(
            onDismissRequest = { if (!state.busy) movingId = null },
            title = { Text("Mover para pasta") },
            text = {
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    item(key = "preview") {
                        Surface(Modifier.fillMaxWidth().padding(bottom = 8.dp),
                            color = colors.surface, shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(moving.displayTitle, style = MaterialTheme.typography.titleSmall,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (preview.isNotBlank()) {
                                    Text(preview, style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                    item(key = "unfiled") {
                        MoveDestination("Sem pasta", R.drawable.ic_slash_note, current == null, !state.busy) {
                            model.moveNote(moving.id, null) { movingId = null }
                        }
                    }
                    items(sortedFolders, key = { it.key.toString() }) { (id, name) ->
                        MoveDestination(name, R.drawable.ic_library_folder, current == id, !state.busy) {
                            model.moveNote(moving.id, id) { movingId = null; onFolderExpanded(id.toString()) }
                        }
                    }
                    state.error?.let { error -> item(key = "error") { Text(error, color = colors.error) } }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    onClick = { deletingId = movingId; movingId = null },
                ) { Text("Apagar nota") }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { movingId = null }) { Text("Cancelar") }
            },
        )
    }

    val noteToDelete = deletingId?.let { id -> state.notes.firstOrNull { it.id.toString() == id } }
    if (noteToDelete != null) {
        DeleteNoteDialog(
            note = noteToDelete,
            busy = state.busy,
            onDismiss = { deletingId = null },
            onConfirm = { model.deleteNote(noteToDelete); deletingId = null },
        )
    }

    val folderWithActions = sortedFolders.firstOrNull { it.key.toString() == folderActionsId }
    if (folderWithActions != null) {
        AlertDialog(
            onDismissRequest = { folderActionsId = null },
            title = { Text(folderWithActions.value) },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    onClick = { removingFolder = folderActionsId; folderActionsId = null },
                ) { Text("Excluir pasta") }
            },
            dismissButton = { TextButton(onClick = { folderActionsId = null }) { Text("Cancelar") } },
        )
    }

    val folderToRemove = remember(sortedFolders, removingFolder) {
        sortedFolders.firstOrNull { it.key.toString() == removingFolder }
    }
    if (folderToRemove != null) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) removingFolder = null },
            title = { Text("Excluir pasta?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("As notas de “${folderToRemove.value}” ficarão em Sem pasta.")
                    state.error?.let { Text(it, color = colors.error) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    onClick = {
                        model.removeFolder(folderToRemove.key) {
                            if (expandedFolder == removingFolder) onFolderExpanded(null)
                            removingFolder = null
                        }
                    },
                ) { Text("Excluir pasta") }
            },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { removingFolder = null }) { Text("Cancelar") }
            },
        )
    }
}

private fun Modifier.revealFolderRow(progress: () -> Float): Modifier = clipToBounds().layout { measurable, constraints ->
    val row = measurable.measure(constraints)
    // A positive initial height keeps the lazy list from measuring every note on the first frame.
    val height = (row.height * (0.25f + 0.75f * progress())).roundToInt()
    layout(row.width, height) { row.placeRelative(0, height - row.height) }
}

@Composable
private fun MoveDestination(label: String, icon: Int, current: Boolean, enabled: Boolean, move: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        onClick = move, enabled = enabled && !current, shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        color = if (current) colors.surface else colors.surfaceContainerHigh,
    ) {
        Row(
            Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(painterResource(icon), null, Modifier.size(20.dp), tint = colors.primary)
            Text(label, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (current) Text("Atual", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            else Icon(painterResource(R.drawable.ic_slash_chevron), "Mover para $label", Modifier.size(18.dp))
        }
    }
}

@Composable
private fun LibraryNoteRow(
    note: NoteHeader,
    indented: Boolean,
    busy: Boolean,
    canShowActions: Boolean,
    open: (NoteHeader) -> Unit,
    showActions: (NoteHeader) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val date = rememberNoteDate(note)
    Row(
        modifier.fillMaxWidth().padding(start = if (indented) 20.dp else 0.dp)
            .clip(RoundedCornerShape(12.dp))
            .combinedClickable(
                enabled = !busy,
                role = Role.Button,
                onClickLabel = "Abrir nota",
                onClick = { open(note) },
                onLongClickLabel = if (canShowActions) "Ações da nota" else null,
                onLongClick = if (canShowActions) ({ showActions(note) }) else null,
            )
            .heightIn(min = 46.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(note.displayTitle, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
        date?.let {
            Text(it, style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = colors.onSurfaceVariant.copy(alpha = 0.50f), maxLines = 1)
        }
    }
}
