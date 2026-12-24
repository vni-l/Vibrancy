package com.vibrancy.android

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.foundation.gestures.*
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

private const val folderCloseMillis = 140

private enum class FolderTint(val light: Color, val dark: Color) {
    Azul(Color(0xFF175EB1), Color(0xFF89BFFF)),
    Vermelho(Color(0xFFB72C32), Color(0xFFFF9390)),
    Amarelo(Color(0xFF937000), Color(0xFFFFD65C)),
    Verde(Color(0xFF197442), Color(0xFF82DBA1));

    fun color(isDark: Boolean) = if (isDark) dark else light
}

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
    val physical = state.location != null
    val library = remember(state.library, physical) {
        if (!physical) state.library else state.library.copy(
            folders = state.library.folders.mapValues { libraryPath(it.value) })
    }
    val groups = remember(notes, library) { notes.groupBy { library.folderFor(it.id) } }
    val sortedFolders = remember(library.folders) {
        library.folders.entries.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.value })
    }
    val colors = MaterialTheme.colorScheme
    var noteActionsId by rememberSaveable { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable { mutableStateOf<String?>(null) }
    var folderActionsId by rememberSaveable { mutableStateOf<String?>(null) }
    var removingFolder by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = state.selectedFolder.takeIf { physical }
    val path = library.folders[selected].orEmpty()
    val unfiled = groups[null].orEmpty()
    var renameId by rememberSaveable { mutableStateOf<String?>(null) }
    val paths = state.library.folders
    val activePath = paths[selected].orEmpty()
    val primary = activePath.removeSuffix(path) + path.substringBefore('/')
    var extra by rememberSaveable(primary) { mutableStateOf(arrayListOf<String>()) }
    val ancestors = remember(activePath, paths) { paths.values.filter { activePath.under(it) } }
    val opened = remember(extra, ancestors) { extra.toSet() + ancestors }
    var source by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var preview by remember { mutableStateOf(emptySet<String>()) }
    val visible = remember(opened, preview) { opened + preview }
    val density = LocalDensity.current
    val byKey = remember(paths) { paths.keys.associateBy { "folder:$it" } }
    val noteKeys = remember(notes) { notes.associateBy { it.id.toString() } }
    fun folderInset(folderPath: String) = if (physical && !searching) {
        // A segunda subpasta define o alinhamento dos níveis seguintes.
        // O mesmo recuo também delimita a área de arraste.
        (folderPath.count { it == '/' }.coerceAtMost(2) * 16).dp
    } else 0.dp
    fun rowAt(point: Offset): String? {
        val layout = listState.layoutInfo
        if (point.x !in 0f..layout.viewportSize.width.toFloat() || point.y !in 0f..layout.viewportSize.height.toFloat()) return null
        val y = point.y + layout.viewportStartOffset
        val row = layout.visibleItemsInfo.firstOrNull { y >= it.offset && y < it.offset + it.size } ?: return null
        val key = row.key as? String ?: return null
        val id = byKey[key] ?: return key.takeIf { it in noteKeys }
        val indent = folderInset(library.folders.getValue(id))
        val gap = with(density) { 3.dp.toPx() }
        return key.takeIf { point.x >= with(density) { indent.toPx() } && y >= row.offset + gap && y < row.offset + row.size - gap }
    }
    fun destination(point: Offset): UUID? {
        val target = byKey[rowAt(point)] ?: return null
        val from = paths[byKey[source]]
        val to = paths.getValue(target)
        if (from != null && (!physical || to.under(from) || from.parentDir() == to)) return null
        if (noteKeys[source]?.let { library.folderFor(it.id) == target } == true) return null
        return target
    }
    val canUnfile = noteKeys[source]?.let { library.folderFor(it.id) != null } == true
    fun overUnfiled(point: Offset): Boolean {
        if (!canUnfile) return false
        val layout = listState.layoutInfo
        if (point.x !in 0f..layout.viewportSize.width.toFloat() ||
            point.y !in 0f..layout.viewportSize.height.toFloat()) return false
        val y = point.y + layout.viewportStartOffset
        val rows = layout.visibleItemsInfo
        val header = rows.firstOrNull { it.key == "unfiled" }
        if (header != null) return y >= header.offset + header.size
        // The heading can scroll offscreen while dragging through a long list.
        val first = rows.firstOrNull()?.key as? String ?: return false
        return first == "unfiled-drop" || noteKeys[first]?.let { library.folderFor(it.id) == null } == true
    }
    val unfileHover = overUnfiled(finger)
    val hover = if (source != null) destination(finger) else null
    LaunchedEffect(source, hover) {
        val target = paths[hover] ?: return@LaunchedEffect
        if (physical && !searching && target !in visible) {
            delay(600)
            preview = preview + target
        }
    }
    LaunchedEffect(source) {
        if (source == null) return@LaunchedEffect
        val edge = with(density) { 48.dp.toPx() }
        while (true) {
            delay(16)
            val height = listState.layoutInfo.viewportSize.height
            val y = finger.y
            if (y in 0f..height.toFloat()) {
                val delta = (y - height + edge).coerceAtLeast(0f) + (y - edge).coerceAtMost(0f)
                if (delta != 0f) listState.scrollBy(delta * .18f)
            }
        }
    }
    fun drop(point: Offset) {
        val note = noteKeys[source]
        if (note != null && overUnfiled(point)) {
            model.moveNote(note.id, null) {}
            return
        }
        val target = destination(point) ?: return
        val folder = byKey[source]
        if (folder != null) {
            val to = paths.getValue(target).child(paths.getValue(folder).substringAfterLast('/'))
            model.relocateFolder(folder, to) {}
        } else if (note != null) {
            model.moveNote(note.id, target) {
                if (paths.getValue(target).under(primary)) extra = ArrayList(opened)
                onFolderExpanded(target.toString())
            }
        }
    }
    val folders = remember(sortedFolders, groups, searching, selected, physical, visible, paths) {
        when {
            searching -> sortedFolders.filter { !groups[it.key].isNullOrEmpty() || it.key == selected }
            !physical -> sortedFolders
            else -> visibleBranch(sortedFolders, paths, visible)
        }
    }

    fun showNoteActions(note: NoteHeader) {
        onActionsRequested()
        noteActionsId = note.id.toString()
    }

    val scope = rememberCoroutineScope()
    var closing by remember { mutableStateOf<UUID?>(null) }
    val collapseProgress = remember { Animatable(1f) }
    fun Modifier.collapseRow(id: UUID): Modifier {
        val parent = paths[closing] ?: return this
        return if (paths[id]?.under(parent) == true) revealFolderRow { collapseProgress.value } else this
    }
    var opening by remember { mutableStateOf<UUID?>(null) }
    val reveal = remember(opening) { Animatable(if (opening == null) 1f else 0f) }
    LaunchedEffect(reveal) {
        if (opening != null) {
            reveal.animateTo(1f, tween(240))
            opening = null
        }
    }

    fun androidx.compose.foundation.lazy.LazyListScope.noteRows(contents: List<NoteHeader>, key: String, inset: androidx.compose.ui.unit.Dp) {
        val row = if (key == opening?.toString()) Modifier.revealFolderRow { reveal.value } else Modifier.collapseRow(UUID.fromString(key))
        if (contents.isEmpty()) item(key = "empty:$key") {
            Text("Nenhuma nota nesta pasta.", row.padding(start = inset)
                .padding(start = 24.dp, top = 6.dp, bottom = 10.dp),
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        items(contents, key = { it.id.toString() }, contentType = { "note" }) { note ->
            LibraryNoteRow(note, indented = true, state.busy, state.libraryReadable, open, ::showNoteActions,
                modifier = row.padding(start = inset).alpha(if (source == note.id.toString()) .35f else 1f))
        }
    }

    val finish by rememberUpdatedState<(Offset) -> Unit> { drop(it) }
    Box(Modifier.fillMaxSize().pointerInput(state.busy, state.libraryReadable, notes, paths, searching) {
        if (state.busy || !state.libraryReadable) return@pointerInput
        try {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val key = rowAt(down.position) ?: return@awaitEachGesture
                if (!physical && key in byKey) return@awaitEachGesture
                val held = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                source = key
                finger = held.position
                try {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val change = event.changes.singleOrNull()?.takeIf { it.id == held.id && !it.isConsumed } ?: break
                        finger = change.position
                        change.consume()
                        if (!change.pressed) {
                            finish(finger)
                            break
                        }
                    }
                } finally {
                    source = null
                    preview = emptySet()
                }
            }
        } finally {
            source = null
            preview = emptySet()
        }
    }) {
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
                val openBranch = if (physical && !searching) paths[id] in visible else expanded
                val inset = folderInset(name)
                item(key = "folder:$key", contentType = "folder") {
                    val rotation by animateFloatAsState(if (openBranch && closing != id) 90f else 0f, tween(if (closing == id) folderCloseMillis else 200), label = "Seta da pasta")
                    val child = physical && !searching && paths[id]?.parentDir() == paths[opening] && opening != null
                    val row = when {
                        child -> Modifier.revealFolderRow { reveal.value }
                        id != closing -> Modifier.collapseRow(id)
                        else -> Modifier
                    }
                    Surface(
                        modifier = row.fillMaxWidth().alpha(if (source == "folder:$key") .35f else 1f).padding(start = inset, top = 3.dp, bottom = 3.dp)
                            .clip(RoundedCornerShape(15.dp))
                            .semantics { stateDescription = if (openBranch) "Expandida" else "Recolhida" }
                            .clickable(
                                enabled = !state.busy,
                                role = Role.Button,
                                onClickLabel = if (openBranch) "Recolher pasta" else "Expandir pasta",
                                onClick = {
                                    if (closing != null) return@clickable
                                    scope.launch {
                                        if (openBranch) {
                                            opening = null
                                            closing = id
                                            collapseProgress.snapTo(1f)
                                            collapseProgress.animateTo(0f, tween(folderCloseMillis))
                                            closing = null
                                        }
                                        opening = if (openBranch) null else id
                                        val current = paths.getValue(id)
                                        val collapse = openBranch && (expanded || activePath.under(current))
                                        val next = if (collapse) paths.entries.find { it.value == current.parentDir() }?.key else id
                                        extra = ArrayList(when {
                                            !physical || next == null || !current.under(primary) -> emptySet()
                                            openBranch -> opened.filterNot { it.under(current) }.toSet()
                                            else -> opened
                                        })
                                        onFolderExpanded(if (openBranch && !collapse) expandedFolder else next?.toString())
                                    }
                                },
                            ),
                        color = colors.primary.copy(alpha = when { hover == id -> .24f; expanded -> .15f; else -> 0f }).compositeOver(colors.surfaceContainer),
                        contentColor = colors.onSurface,
                        shape = RoundedCornerShape(15.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painterResource(
                                    if (openBranch) R.drawable.ic_library_folder_open else R.drawable.ic_library_folder,
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(19.dp),
                                tint = FolderTint.entries.find { it.name == state.folderColors[paths[id]] }?.color(state.dark)
                                        ?: colors.primary,
                            )
                            Text(if (searching || !physical) name else name.substringAfterLast('/'), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                            ActionDots("Ações da pasta") { folderActionsId = key; onActionsRequested() }
                            Icon(
                                painterResource(R.drawable.ic_slash_chevron), contentDescription = null,
                                modifier = Modifier.size(16.dp).rotate(rotation),
                                tint = colors.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (openBranch) noteRows(groups[id].orEmpty(), key, inset)
            }
            if (unfiled.isNotEmpty() || canUnfile) {
                item(key = "unfiled") {
                    Text("Sem pasta", Modifier.padding(start = 8.dp, top = 16.dp, bottom = 6.dp),
                        style = MaterialTheme.typography.labelMedium, color = colors.primary.copy(alpha = .88f))
                }
                if (canUnfile) item(key = "unfiled-drop") {
                    Surface(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        color = colors.primary.copy(alpha = if (unfileHover) .22f else .08f),
                        contentColor = colors.primary,
                    ) {
                        Text(if (unfileHover) "Solte para deixar sem pasta" else "Arraste aqui para retirar da pasta",
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.labelLarge)
                    }
                }
                items(unfiled, key = { it.id.toString() }, contentType = { "note" }) { note ->
                    Surface(color = if (unfileHover) colors.primary.copy(alpha = .16f) else Color.Transparent) {
                        LibraryNoteRow(note, indented = false, state.busy, state.libraryReadable, open, ::showNoteActions,
                            Modifier.alpha(if (source == note.id.toString()) .35f else 1f))
                    }
                }
            }
        }

        val label = noteKeys[source]?.displayTitle ?: library.folders[byKey[source]]?.substringAfterLast('/')
        if (label != null) {
            Surface(Modifier.offset { IntOffset((finger.x.roundToInt() - 90.dp.roundToPx()).coerceIn(0,
                (listState.layoutInfo.viewportSize.width - 180.dp.roundToPx()).coerceAtLeast(0)),
                finger.y.roundToInt() + (if (finger.y < 68.dp.toPx()) 28.dp else (-68).dp).roundToPx()) }.width(180.dp).alpha(.72f),
                shape = RoundedCornerShape(14.dp), color = colors.secondaryContainer) {
                Text(label, Modifier.padding(12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    if (creatingFolder) {
        var name by rememberSaveable { mutableStateOf("") }
        val destination by rememberSaveable { mutableStateOf(selected?.toString()) }
        val stale = destination != selected?.toString()
        val reserved = physical && !isLibraryFolder(path.child(name.trim())) && name.isNotBlank()
        val duplicate = name.isNotBlank() && library.folders.values.any { it.pathKey() == path.child(name.trim()).pathKey() }
        AlertDialog(
            onDismissRequest = { if (!state.busy) closeCreate() },
            title = { Text(if (destination == null) "Nova pasta" else "Nova subpasta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stale) Text("Destino indisponível. Reabra o diálogo.", color = colors.error)
                    else if (selected != null) Text(path)
                    OutlinedTextField(
                        name, { if (it.length <= 60) name = it },
                        label = { Text("Nome da pasta") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        isError = duplicate || reserved,
                        supportingText = if (reserved) ({ Text("Nome reservado pelo Vibrancy.") }) else if (duplicate) ({ Text("Esse nome já está em uso.") }) else null,
                    )
                    state.error?.let { Text(it, color = colors.error) }
                }
            },
            confirmButton = {
                TextButton(enabled = !state.busy && name.isNotBlank() && '/' !in name && !duplicate && !reserved && !stale, onClick = {
                    model.createFolder(name, selected) { id -> if (!physical) onFolderExpanded(id.toString()); closeCreate() }
                }) { Text("Criar") }
            },
            dismissButton = { TextButton(onClick = closeCreate, enabled = !state.busy) { Text("Cancelar") } },
        )
    }

    val moving = remember(state.notes, noteActionsId) { state.notes.firstOrNull { it.id.toString() == noteActionsId } }
    if (moving != null) {
        val current = library.folderFor(moving.id)
        NoteActionsDialog(moving, model, moving.id == state.pinnedNoteId,
            { if (!state.busy) noteActionsId = null }) {
            TextButton(
                enabled = !state.busy,
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                onClick = { deletingId = noteActionsId; noteActionsId = null },
            ) { Text("Apagar nota") }
            if (current != null) {
                Button({ model.moveNote(moving.id, null) { noteActionsId = null } },
                    enabled = !state.busy) { Text("Retirar da pasta") }
            } else {
                TextButton({ noteActionsId = null }, enabled = !state.busy) { Text("Cancelar") }
            }
        }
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
        val folderId = folderWithActions.key
        val folderPath = paths.getValue(folderId)
        val chosen = state.folderColors[folderPath]
        val summary = remember(folderId, state.notes, state.library, physical) {
            val descendants = if (physical) paths.filterValues { it != folderPath && it.under(folderPath) }.keys else emptySet()
            var direct = 0
            var nested = 0
            for (note in state.notes) {
                val parent = state.library.folderFor(note.id) ?: continue
                if (parent == folderId) direct++ else if (parent in descendants) nested++
            }
            fun count(n: Int, noun: String) = if (n == 1) "1 $noun" else "$n ${noun}s"
            buildList {
                add(count(direct, "nota") + " nesta pasta")
                if (descendants.isNotEmpty()) {
                    add(count(nested, "nota") + " em " + count(descendants.size, "subpasta"))
                }
            }.joinToString("\n")
        }
        AlertDialog(
            onDismissRequest = { folderActionsId = null },
            title = { Text(folderWithActions.value, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(summary, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    HorizontalDivider(Modifier.padding(vertical = 14.dp))
                    Text("Cor do ícone", style = MaterialTheme.typography.titleSmall)
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        (listOf(null) + FolderTint.entries).forEach { tint ->
                            val applied = chosen == tint?.name
                            IconToggleButton(
                                checked = applied,
                                modifier = Modifier.weight(1f),
                                onCheckedChange = {
                                    model.setFolderColor(folderId, tint?.name)
                                    folderActionsId = null
                                },
                                enabled = !state.busy,
                                colors = IconButtonDefaults.iconToggleButtonColors(
                                    checkedContainerColor = Color.Transparent),
                            ) {
                                val ring = if (applied) Modifier.border(2.dp, colors.secondaryContainer, CircleShape) else Modifier
                                Icon(painterResource(R.drawable.ic_library_folder), tint?.name ?: "Cor padrão",
                                    ring.size(40.dp).padding(6.dp), tint = tint?.color(state.dark) ?: colors.primary)
                            }
                        }
                    }
                    if (physical) TextButton(
                        onClick = { renameId = folderActionsId; folderActionsId = null },
                        enabled = !state.busy,
                        contentPadding = PaddingValues(top = 8.dp, bottom = 8.dp, end = 12.dp),
                    ) {
                        Text("Renomear")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    onClick = { removingFolder = folderActionsId; folderActionsId = null },
                ) { Text("Excluir pasta") }
            },
            dismissButton = { TextButton(onClick = { folderActionsId = null }) { Text("Fechar") } },
        )
    }

    sortedFolders.firstOrNull { it.key.toString() == renameId }?.let { folder ->
        var name by rememberSaveable(folder.key) { mutableStateOf(folder.value.substringAfterLast('/')) }
        AlertDialog(onDismissRequest = { renameId = null }, title = { Text("Renomear pasta") },
            text = { Column {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Nome da pasta") })
                state.error?.let { Text(it, color = colors.error) }
            } },
            confirmButton = { TextButton({
                model.relocateFolder(folder.key, state.library.folders.getValue(folder.key).parentDir().child(name.trim())) { renameId = null }
            }, enabled = !state.busy && name.isNotBlank() && '/' !in name) { Text("Renomear") } },
            dismissButton = { TextButton({ renameId = null }) { Text("Cancelar") } })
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
                    Text(if (physical) "Apenas pastas vazias podem ser excluídas. Mova o conteúdo antes de continuar." else "As notas de “${folderToRemove.value}” ficarão em Sem pasta.")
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

@Composable
private fun ActionDots(label: String, action: () -> Unit) {
    IconButton(action, Modifier.size(40.dp).semantics { contentDescription = label }) {
        Text("⋯", fontSize = 20.sp, color = LocalContentColor.current.copy(alpha = .65f))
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
            .clickable(
                enabled = !busy,
                role = Role.Button,
                onClickLabel = "Abrir nota",
                onClick = { open(note) },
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
        if (canShowActions && !busy) ActionDots("Ações da nota") { showActions(note) }
    }
}


private fun Modifier.revealFolderRow(progress: () -> Float): Modifier = clipToBounds().layout { measurable, constraints ->
    val row = measurable.measure(constraints)
    // Keep a positive height so the lazy list only measures nearby rows.
    val height = (row.height * (0.25f + 0.75f * progress())).roundToInt()
    layout(row.width, height) { row.placeRelative(0, height - row.height) }
}
