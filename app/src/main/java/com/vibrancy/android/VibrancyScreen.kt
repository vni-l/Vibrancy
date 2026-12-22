package com.vibrancy.android

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val light = lightColorScheme(
    secondaryContainer = Color(0xFF52664D), onSecondaryContainer = Color(0xFFF8F8F5),
    primary = Color(0xFF52664D), background = Color(0xFFF8F8F5),
    surface = Color(0xFFF8F8F5), onSurface = Color(0xFF282923),
    surfaceContainer = Color(0xFFF1F2ED),
)
private val dark = darkColorScheme(
    secondaryContainer = Color(0xFFF6EFE4), onSecondaryContainer = Color(0xFF29251F),
    primary = Color(0xFFB2C2A8), background = Color(0xFF1C1E1B),
    surface = Color(0xFF1C1E1B), onSurface = Color(0xFFE8E9E2),
    surfaceContainer = Color(0xFF292D27),
)

enum class BackgroundTone(val label: String, val day: Color, val night: Color) {
    Original("Original", light.background, dark.background),
    Sage("Sálvia", Color(0xFFEDF3EA), Color(0xFF202720)),
    Sand("Areia", Color(0xFFF6EFE4), Color(0xFF29251F)),
    Mist("Névoa azul", Color(0xFFEBF1F5), Color(0xFF1D252B)),
    Lavender("Lavanda", Color(0xFFF2EDF5), Color(0xFF28222C));

    fun background(isDark: Boolean) = if (isDark) night else day

    fun scheme(isDark: Boolean): ColorScheme {
        val base = if (isDark) dark else light
        if (this == Original) return base
        val bg = background(isDark)
        val ink = if (isDark) Color.White else Color.Black
        fun layer(amount: Float) = androidx.compose.ui.graphics.lerp(bg, ink, amount)
        return base.copy(background = bg, surface = bg, surfaceContainerLowest = bg,
            surfaceContainerLow = layer(0.025f), surfaceContainer = layer(0.045f),
            surfaceContainerHigh = layer(0.065f), surfaceContainerHighest = layer(0.085f))
    }
}

private enum class HomeTip(val title: String, val message: String) {
    NoteActions("Ações da nota", "Segure uma nota para apagar ou fixar no topo."),
    Library(
        "Organize suas notas na Biblioteca",
        "Deslize abaixo da busca ou toque na bolinha da direita. Use Nova pasta e segure uma nota para movê-la.",
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VibrancyScreen(model: NotesViewModel, choosePhoto: () -> Unit, importPage: () -> Unit, export: (NoteHeader?, CollectionFormat) -> Unit) {
    val state by model.ui.collectAsStateWithLifecycle()
    val draft = state.draft
    val duplicateTitle = remember(draft?.title, draft?.directory, draft?.id, draft?.revision, state.notes, model.physical) {
        if (!model.physical || draft == null || draft.revision != null || draft.title.isBlank()) false
        else {
            val key = draft.title.trim().pathKey()
            state.notes.any { it.id != draft.id && it.directory == draft.directory && it.title.trim().pathKey() == key }
        }
    }
    val editorError = state.error?.takeUnless { draft != null && it == nameWarning }
    val noteUiState = rememberSaveableStateHolder()
    val homePager = rememberPagerState { 2 }
    val onLibrary = homePager.settledPage == 1
    var creatingFolder by rememberSaveable { mutableStateOf(false) }
    val retainedNotes = remember(draft?.id, state.noteHistory) { (state.noteHistory + listOfNotNull(draft?.id)).toSet() }
    val previousNotes = remember { mutableSetOf<java.util.UUID>() }
    LaunchedEffect(retainedNotes) {
        (previousNotes - retainedNotes).forEach { noteUiState.removeState(it.toString()) }
        previousNotes.clear()
        previousNotes.addAll(retainedNotes)
    }
    var newPageFocusId by remember { mutableStateOf<java.util.UUID?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var editingWorkspace by rememberSaveable { mutableStateOf(false) }
    var reviewing by remember { mutableStateOf(false) }
    var selectingExport by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf(NoteSearch.All) }
    var discard by remember { mutableStateOf(false) }
    var homeTip by rememberSaveable { mutableStateOf<HomeTip?>(null) }
    val focus = LocalFocusManager.current
    val screenKeyboard = LocalSoftwareKeyboardController.current

    if (!state.workspaceReady || editingWorkspace) {
        var selected by rememberSaveable { mutableStateOf(state.backgroundTone) }
        MaterialTheme(colorScheme = remember(selected, state.dark) { selected.scheme(state.dark) }) {
            WorkspaceSetup(
                state, choosePhoto, selected, { selected = it },
                finish = { model.saveWorkspace(it, selected); editingWorkspace = false },
                cancel = if (state.workspaceReady) ({ editingWorkspace = false }) else null,
            )
        }
        return
    }

    if (draft == null && (state.storageSetup || state.storageFailure || state.location == null)) {
        MaterialTheme(colorScheme = state.backgroundTone.scheme(state.dark)) {
            if (state.storageSetup || state.storageFailure) StorageSetup(state, model)
            else Surface(Modifier.fillMaxSize()) {
                Box(contentAlignment = Alignment.Center) {
                    if (state.error == null) CircularProgressIndicator()
                    else TextButton({ model.reload(restore = true) }) { Text("Tentar abrir novamente") }
                }
            }
        }
        return
    }

    val zipPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) model.importCollection(uri) }
    fun chooseZip() = zipPicker.launch(arrayOf("*/*"))
    val pendingTip = when {
        state.homeTipPending -> HomeTip.NoteActions
        state.libraryTipPending -> HomeTip.Library
        else -> null
    }
    val canShowTip = homeTip == null && draft == null && !state.busy && !settings
    LaunchedEffect(pendingTip, canShowTip) {
        if (canShowTip && pendingTip != null) {
            homeTip = pendingTip
            when (pendingTip) {
                HomeTip.NoteActions -> model.markHomeTipShown()
                HomeTip.Library -> model.markLibraryTipShown()
            }
        }
    }

    fun goBack() {
        focus.clearFocus()
        screenKeyboard?.hide()
        model.backFromNote()
    }

    BackHandler(onLibrary && draft == null && !settings && state.selectedFolder != null) {
        val parent = state.library.folders[state.selectedFolder]?.parentDir()
        model.selectFolder(state.library.folders.entries.firstOrNull { it.value == parent }?.key)
    }
    BackHandler(draft != null) { goBack() }
    MaterialTheme(colorScheme = remember(state.dark, state.backgroundTone) { state.backgroundTone.scheme(state.dark) }) {
        if (settings && draft == null) {
            MobileSettings(physical = model.physical,
                state = state, onStorage = { settings = false; model.storageScreen(true) },
                onBack = { settings = false },
                onProfile = { editingWorkspace = true },
                onTheme = model::theme,
                onImport = { settings = false; importPage() },
                onRestore = { settings = false; chooseZip() },
                onExportPage = { selectingExport = true },
                onExportAll = { export(null, it) },
            )
        } else Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        if (draft == null) VibrancyBrand()
                        else if (duplicateTitle || state.error == nameWarning) Text(
                            nameWarning, style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error.copy(alpha = 0.82f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    },
                    navigationIcon = {
                        if (draft != null) TextButton(onClick = { goBack() }) { Text("Voltar") }
                    },
                    actions = {
                        if (draft == null) {
                            IconButton(onClick = { focus.clearFocus(); settings = true }) {
                                Icon(painterResource(R.drawable.ic_settings_desktop), contentDescription = "Ajustes", modifier = Modifier.size(23.dp))
                            }
                        }
                    },
                )
            },
            floatingActionButton = {
                if (draft == null && !state.busy && (!onLibrary || state.libraryReadable)) {
                    ExtendedFloatingActionButton(
                        onClick = {
                            focus.clearFocus()
                            if (onLibrary) {
                                screenKeyboard?.hide()
                                creatingFolder = true
                            } else {
                                newPageFocusId = model.newPage()
                            }
                        },
                        containerColor = if (state.dark) Color(0xFFC2D2B4) else Color(0xFF40583D),
                        contentColor = if (state.dark) Color(0xFF22331E) else Color(0xFFF8FBF3),
                    ) { Text(when {
                        !onLibrary -> "Nova página"
                        state.location != null && state.selectedFolder != null -> "Nova subpasta"
                        else -> "Nova pasta"
                    }) }
                }
            },
        ) { insets ->
            Column(
                Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
                    .imePadding().padding(horizontal = 16.dp),
            ) {
                if (draft == null && state.reviewCount > 0) {
                    TextButton(enabled = !state.busy && !state.indexing, onClick = { reviewing = true }) {
                        Text("Revisar vínculos (${state.reviewCount})", style = MaterialTheme.typography.labelSmall)
                    }
                }
                state.spaceNotice?.let { notice ->
                    Text(notice, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (draft == null && !state.busy && !state.indexing && notice == rootWarning)
                        TextButton(onClick = { model.storageScreen(true) }) { Text("Escolher a raiz", style = MaterialTheme.typography.labelSmall) }
                }
                editorError?.let { error ->
                    Text(error, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (draft?.hasContent == true && state.dirty) {
                        TextButton(enabled = !state.busy, onClick = model::saveAsCopy) { Text("Salvar como nova nota", style = MaterialTheme.typography.labelSmall) }
                    }
                    Row {
                        TextButton(enabled = !state.busy, onClick = { if (draft == null) model.reload() else model.flush() }) {
                            Text("Tentar novamente", style = MaterialTheme.typography.labelSmall)
                        }
                        if (draft != null) TextButton(onClick = { discard = true }) { Text("Sair da edição", style = MaterialTheme.typography.labelSmall) }
                    }
                }
                if (draft == null) {
                    noteUiState.SaveableStateProvider("home") {
                        NoteHome(
                            state = state, query = query, onQueryChange = { query = it },
                            search = search, onSearchChange = { search = it }, model = model,
                            pager = homePager, creatingFolder = creatingFolder,
                            closeCreate = { creatingFolder = false },
                            open = { focus.clearFocus(); screenKeyboard?.hide(); model.open(it) },
                        )
                    }
                } else {
                    noteUiState.SaveableStateProvider(draft.id.toString()) {
                        NoteEditor(
                            draft, state.notes, state.busy, state.dirty, state.saving, editorError != null, model,
                            canUndo = state.canUndo, canRedo = state.canRedo, redoCaret = state.redoCaret,
                            focusNewTitle = newPageFocusId == draft.id,
                            onTitleFocusHandled = { newPageFocusId = null },
                        )
                    }
                }
            }
        }
        if (reviewing && draft == null) IdentityReviewDialog(model) { reviewing = false }
        val visibleTip = homeTip
        if (visibleTip != null && draft == null) {
            AlertDialog(
                onDismissRequest = { homeTip = null },
                title = { Text(visibleTip.title) },
                text = { Text(visibleTip.message) },
                confirmButton = { TextButton(onClick = { homeTip = null }) { Text("Entendi") } },
            )
        }
        if (selectingExport) {
            AlertDialog(
                onDismissRequest = { selectingExport = false },
                title = { Text("Exportar uma página") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 320.dp)) {
                        items(state.notes, key = { it.id.toString() }) { note ->
                            TextButton(onClick = { selectingExport = false; export(note, if (model.physical) CollectionFormat.Legacy else CollectionFormat.Space) }) {
                                Text(note.displayTitle, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { selectingExport = false }) { Text("Cancelar") } },
            )
        }
        if (discard) {
            AlertDialog(
                onDismissRequest = { discard = false },
                title = { Text("Descartar mudanças não salvas?") },
                text = { Text("A versão em disco será preservada. O rascunho pendente será descartado.") },
                confirmButton = {
                    TextButton(onClick = { discard = false; model.returnToListKeepingDiskVersion() }) {
                        Text("Descartar mudanças")
                    }
                },
                dismissButton = { TextButton(onClick = { discard = false }) { Text("Cancelar") } },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.NoteHome(
    state: NotesState,
    query: String,
    onQueryChange: (String) -> Unit,
    search: NoteSearch,
    onSearchChange: (NoteSearch) -> Unit,
    model: NotesViewModel,
    pager: PagerState,
    creatingFolder: Boolean,
    closeCreate: () -> Unit,
    open: (NoteHeader) -> Unit,
) {
    val term = query.trim()
    val results = if (term.isEmpty()) state.notes else key(term, search) {
        val matches by produceState<List<NoteHeader>?>(null, state.notes) {
            delay(160)
            value = model.search(state.notes, search, term)
        }
        matches
    }
    val recentList = rememberLazyListState()
    var previousPin by rememberSaveable { mutableStateOf(state.pinnedNoteId?.toString()) }
    LaunchedEffect(state.pinnedNoteId) {
        val pin = state.pinnedNoteId?.toString()
        if (pin != null && pin != previousPin) recentList.requestScrollToItem(0)
        previousPin = pin
    }
    val libraryList = rememberLazyListState()
    val expandedFolder = state.selectedFolder?.toString()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WorkspaceAvatar(state.workspacePhoto, state.workspaceName, Modifier.size(48.dp))
        Text(state.workspaceName, style = MaterialTheme.typography.headlineMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
    Spacer(Modifier.height(12.dp))
    var searchFocused by remember { mutableStateOf(false) }
    val keyboardVisible = rememberKeyboardVisible()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(painterResource(R.drawable.ic_search), null, Modifier.size(18.dp),
                tint = colors.onSurfaceVariant.copy(alpha = .72f))
            PageField(
                value = query, onChange = { text, _ -> onQueryChange(text) }, hint = "Buscar nas páginas", label = "Busca",
                readOnly = false, singleLine = true, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f).onFocusChanged { searchFocused = it.isFocused },
            )
        }
    }
    if (searchFocused && keyboardVisible) FlowRow(
        Modifier.fillMaxWidth().padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (scope in NoteSearch.entries) {
            FilterChip(
                selected = search == scope,
                onClick = { onSearchChange(scope) },
                label = { Text(scope.label) },
            )
        }
    }
    if (state.busy || (state.indexing && state.notes.isEmpty())) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (state.unreadable > 0) Text("Arquivos que não puderam ser lidos: ${state.unreadable}.", style = MaterialTheme.typography.bodySmall)
    Row(
        Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf("Recentes", "Biblioteca").forEachIndexed { index, tab ->
            val selected = pager.currentPage == index
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.size(48.dp, 30.dp)
                    .semantics { contentDescription = tab }
                    .selectable(
                        selected = selected,
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Tab,
                        onClick = { scope.launch { pager.animateScrollToPage(index) } },
                    ),
                contentAlignment = if (index == 0) Alignment.CenterEnd else Alignment.CenterStart,
            ) {
                Box(
                    Modifier.padding(horizontal = 7.dp).size(8.dp)
                        .indication(interaction, ripple(bounded = false, radius = 12.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(if (selected) 7.dp else 4.dp).background(
                        colors.primary.copy(alpha = if (selected) 1f else 0.36f), CircleShape,
                    ))
                }
            }
        }
    }
    HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth().weight(1f)) { page ->
        if (page == 0) {
            Column(Modifier.fillMaxSize()) {
                RecentNotes(state, results.orEmpty(), query, results == null, recentList, model, open)
            }
        } else {
            LibraryScreen(
                state, results.orEmpty(), query.isNotBlank(), results == null, libraryList, expandedFolder,
                onFolderExpanded = { model.selectFolder(it?.let(java.util.UUID::fromString)) }, creatingFolder = creatingFolder,
                closeCreate = closeCreate, model = model, open = open,
                onActionsRequested = { focus.clearFocus(); keyboard?.hide() },
            )
        }
    }
}

@Composable
private fun RecentNotes(
    state: NotesState,
    results: List<NoteHeader>,
    query: String,
    searching: Boolean,
    list: LazyListState,
    model: NotesViewModel,
    open: (NoteHeader) -> Unit,
) {
    var pageLimit by rememberSaveable(query) { mutableIntStateOf(homePageSize) }
    val home = remember(state.notes, results, state.pinnedNoteId, query.isBlank(), pageLimit) {
        homeNotes(state.notes, results, state.pinnedNoteId, searching = query.isNotBlank(), limit = pageLimit)
    }
    // A âncora por UUID do LazyColumn pode seguir o antigo primeiro card quando
    // o destaque chega em um lote posterior. Preserve o topo se ele ainda estiver visível.
    val firstId = home.pages.firstOrNull()?.id
    var previousFirstId by remember { mutableStateOf(firstId) }
    SideEffect {
        if (previousFirstId != firstId && list.firstVisibleItemIndex == 0 && !list.isScrollInProgress) {
            list.requestScrollToItem(0)
        }
        previousFirstId = firstId
    }
    var spotlightId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = spotlightId?.let { id -> state.notes.firstOrNull { it.id.toString() == id } }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    val toDelete = deleteId?.let { id -> state.notes.firstOrNull { it.id.toString() == id } }
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    if (!state.busy && !state.indexing && !searching && home.pages.isEmpty() && state.error == null) {
        Text(
            if (query.isBlank()) "Crie sua primeira página ou importe um arquivo Markdown."
            else "Nenhuma página encontrada.",
            Modifier.padding(vertical = 20.dp),
            color = colors.onSurfaceVariant,
        )
    }
    LaunchedEffect(list, home.pages.size, results.size, query) {
        snapshotFlow { list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1 }
            .collect { last ->
                if (last >= 0 && last >= home.pages.size - prefetchDistance) {
                    if (query.isBlank() && pageLimit >= results.size - prefetchDistance) model.requestCachedPage()
                    if (pageLimit < results.size) pageLimit += homePageSize
                }
            }
    }
    // Prepare as próximas prévias na direção da rolagem e cancele o trabalho anterior ao mudar de posição.
    LaunchedEffect(list, home.pages, home.featuredId, colors) {
        var previousFirst = 0
        var forward = true
        snapshotFlow {
            val first = list.firstVisibleItemIndex
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: first
            first to last
        }.collectLatest { (first, last) ->
            if (first != previousFirst) forward = first > previousFirst
            previousFirst = first
            val upcoming = if (forward) (last + 1)..(last + prefetchDistance) else (first - 1) downTo (first - prefetchDistance)
            for (index in upcoming) {
                val note = home.pages.getOrNull(index) ?: continue
                val featured = note.id == home.featuredId
                model.recentPreviews.prepare(note, featured, featured, colors)
            }
        }
    }
    LazyColumn(state = list, contentPadding = PaddingValues(top = 12.dp, bottom = 88.dp)) {
        items(home.pages, key = { it.id.toString() }, contentType = { it.id == home.featuredId }) { note ->
            val featured = note.id == home.featuredId
            val pinned = featured && home.pinnedIsFeatured
            val shape = RoundedCornerShape(if (featured) 24.dp else 12.dp)
            Surface(
                modifier = Modifier.fillMaxWidth().padding(bottom = if (featured) 10.dp else 0.dp),
                shape = shape,
                color = if (featured) colors.surfaceContainer else colors.surface,
            ) {
                NoteCardContent(
                    note, model, expanded = featured, generation = state.imageGeneration,
                    label = if (pinned) "Fixado" else if (featured) "Continue de onde parou" else null,
                    modifier = Modifier.fillMaxWidth().combinedClickable(
                        enabled = !state.busy,
                        role = Role.Button,
                        onClickLabel = "Abrir nota",
                        onClick = { open(note) },
                        onLongClickLabel = "Ações da nota",
                        onLongClick = {
                            focus.clearFocus()
                            keyboard?.hide()
                            spotlightId = note.id.toString()
                        },
                    ),
                )
            }
            if (!featured) HorizontalDivider(color = colors.onSurface.copy(alpha = 0.08f))
        }
    }
    if (selected != null) {
        val isPinned = selected.id == state.pinnedNoteId
        NoteActionsDialog(selected, model, isPinned, { spotlightId = null }) {
            TextButton(
                enabled = !state.busy,
                onClick = { deleteId = selected.id.toString(); spotlightId = null },
                colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
            ) { Text("Apagar nota") }
            Button(onClick = {
                model.pinNote(if (isPinned) null else selected.id)
                spotlightId = null
            }) {
                Text(if (isPinned) "Desafixar" else "Fixar")
            }
        }
    }
    if (toDelete != null) {
        DeleteNoteDialog(
            note = toDelete,
            busy = state.busy,
            onDismiss = { deleteId = null },
            onConfirm = { model.deleteNote(toDelete); deleteId = null },
        )
    }
}

@Composable
internal fun DeleteNoteDialog(note: NoteHeader, busy: Boolean, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Apagar nota?") },
        text = { Text("“${note.displayTitle}” será apagada deste dispositivo. Essa ação não pode ser desfeita.") },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Apagar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

@Composable
internal fun NoteActionsDialog(
    selected: NoteHeader,
    model: NotesViewModel,
    isPinned: Boolean,
    dismiss: () -> Unit,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Dialog(onDismissRequest = dismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = colors.surfaceContainer,
        ) {
            Column(Modifier.heightIn(max = 540.dp).verticalScroll(rememberScrollState())) {
                NoteCardContent(selected, model, expanded = true, label = if (isPinned) "Fixado" else null,
                    showDetails = false)
                Row(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    actions()
                }
            }
        }
    }
}

@Composable
private fun NoteCardContent(
    note: NoteHeader,
    model: NotesViewModel,
    expanded: Boolean,
    label: String?,
    modifier: Modifier = Modifier,
    showDetails: Boolean = true,
    generation: Int = 0,
) {
    val colors = MaterialTheme.colorScheme
    val date = rememberNoteDate(note)
    val preview = rememberRecentPreview(note, expanded, expanded && showDetails, model.recentPreviews)
    Column(
        modifier.padding(horizontal = if (expanded) 20.dp else 8.dp)
            .padding(vertical = if (expanded) 20.dp else 14.dp),
        verticalArrangement = Arrangement.spacedBy(if (expanded) 8.dp else 4.dp),
    ) {
        if (label != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (label == "Fixado") {
                    Icon(painterResource(R.drawable.ic_pin), null, Modifier.size(16.dp), tint = colors.primary)
                }
                Text(
                    label, Modifier.weight(1f),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (label == "Fixado") colors.primary else colors.onSurface.copy(alpha = 0.64f),
                )
                preview?.let { FeaturedPhotos(it.photos, model, note.id, generation) }
            }
        }
        Text(
            note.displayTitle,
            style = if (expanded) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.titleMedium,
            maxLines = if (expanded) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (preview != null && preview.text.isNotBlank()) {
            Text(
                preview.text, style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                maxLines = if (expanded && showDetails) 6 else if (expanded) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        preview?.let { FeaturedTasks(it.tasks) }
        if (showDetails && date != null) {
            Text(
                date, Modifier.align(Alignment.End),
                color = colors.onSurfaceVariant.copy(alpha = 0.44f),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            )
        }
    }
}

@Composable
internal fun rememberNoteDate(note: NoteHeader): String? = remember(note.createdAt, note.updatedAt) {
    (note.createdAt ?: note.updatedAt).takeIf { it > 0L }?.let {
        noteCardDate.format(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()))
    }
}

private val noteCardDate = DateTimeFormatter.ofPattern("dd/MM/yy", Locale.ROOT)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun rememberKeyboardVisible(): Boolean = WindowInsets.isImeVisible

@Composable
private fun NoteEditor(
    draft: Note,
    notes: List<NoteHeader>,
    busy: Boolean,
    dirty: Boolean,
    saving: Boolean,
    failed: Boolean,
    model: NotesViewModel,
    canUndo: Boolean,
    canRedo: Boolean,
    redoCaret: EditCaret?,
    focusNewTitle: Boolean,
    onTitleFocusHandled: () -> Unit,
) {
    var editingTitle by remember(draft.id) { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    var bodyTip by rememberSaveable { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(focusNewTitle, busy) {
        if (focusNewTitle && !busy && titleFocus.requestFocus()) {
            withFrameNanos { }
            keyboard?.show()
            onTitleFocusHandled()
        }
    }
    val otherNotes = remember(notes, draft.id) { notes.filterNot { it.id == draft.id } }
    val keyboardVisible = rememberKeyboardVisible()
    val editorFocus = LocalFocusManager.current
    val countCache = remember(draft.id) { mutableStateOf<NoteCountSnapshot?>(null) }
    var keyboardWasVisible by remember { mutableStateOf(false) }
    LaunchedEffect(keyboardVisible, editorFocus) {
        // Compose keeps the handle with the focused field even when its cursor brush is transparent.
        if (keyboardWasVisible && !keyboardVisible) editorFocus.clearFocus()
        keyboardWasVisible = keyboardVisible
    }
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(
            Modifier.widthIn(max = 680.dp).fillMaxWidth().fillMaxHeight()
                .padding(horizontal = 8.dp).padding(top = 12.dp),
        ) {
            EditorHeader(bodyTip = bodyTip, dismissTip = { bodyTip = false })
            Spacer(Modifier.height(12.dp))
            PageField(
                value = draft.title, onChange = { title, cursor -> model.edit(title = title, caretOffset = cursor) },
                redoOffset = redoCaret?.takeIf { it.inTitle }?.offset,
                hint = "Sem título",
                label = "Título", readOnly = busy, singleLine = true,
                modifier = Modifier.focusRequester(titleFocus).onFocusChanged {
                    if (editingTitle && !it.isFocused && model.physical) model.flush()
                    editingTitle = it.isFocused
                },
                placeholderAlpha = 0.48f,
                cursorVisible = keyboardVisible,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold,
                    letterSpacing = (-0.9).sp,
                ),
            )
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = colors.onSurface.copy(alpha = 0.10f))
            Spacer(Modifier.height(12.dp))
            // Clip the viewport itself so restored list positions cannot draw over either bar.
            Box(
                Modifier.weight(1f).fillMaxWidth().drawWithContent {
                    clipRect { this@drawWithContent.drawContent() }
                },
            ) {
                EmbeddedEditor(
                    draft = draft, redoOffset = redoCaret?.takeUnless { it.inTitle }?.offset,
                    notes = otherNotes, model = model, readOnly = busy,
                    cursorVisible = keyboardVisible, showPlaceholder = draft.body.isBlank(),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.SansSerif, lineHeight = 28.sp,
                    ),
                    onBodyFocused = {
                        if (model.takeFirstEditorTip(draft.id)) bodyTip = true
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
            val status = when {
                failed -> "Falha ao salvar"
                !draft.hasContent -> if (draft.revision == null) "Salvamento automático" else "Página vazia"
                saving -> "Salvando…"
                dirty -> "Alterações pendentes"
                draft.revision != null -> "Página salva"
                else -> "Salvamento automático"
            }
            val footerColor = colors.onSurfaceVariant.copy(alpha = EditorSecondaryAlpha)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 36.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (keyboardVisible) {
                    val actionSize = Modifier.size(36.dp).focusProperties { canFocus = false }
                    val actionColors = IconButtonDefaults.iconButtonColors(contentColor = footerColor)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = model::undoEdit, enabled = canUndo && !busy,
                            modifier = actionSize, colors = actionColors,
                        ) { Icon(painterResource(R.drawable.ic_editor_undo), contentDescription = "Desfazer", modifier = Modifier.size(18.dp)) }
                        IconButton(
                            onClick = model::redoEdit, enabled = canRedo && !busy,
                            modifier = actionSize, colors = actionColors,
                        ) { Icon(painterResource(R.drawable.ic_editor_redo), contentDescription = "Refazer", modifier = Modifier.size(18.dp)) }
                    }
                } else {
                    Box(Modifier.weight(1f)) { EditorCount(draft.body, countCache) }
                }
                Text(
                    status,
                    modifier = if (keyboardVisible) Modifier.weight(1f) else Modifier,
                    color = footerColor,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.End,
                )
            }
        }
    }
}

@Composable
private fun EditorCount(body: String, cache: MutableState<NoteCountSnapshot?>) {
    LaunchedEffect(body, cache) {
        val previous = cache.value
        if (previous?.body == body) return@LaunchedEffect
        delay(150)
        cache.value = withContext(Dispatchers.Default) {
            previous?.update(body) ?: NoteCountSnapshot.of(body)
        }
    }
    cache.value?.count?.let {
        Text(
            "${it.words} palavras · ${it.characters} caracteres",
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = EditorSecondaryAlpha),
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

private const val EditorSecondaryAlpha = 0.60f

@Composable
private fun EditorHeader(
    bodyTip: Boolean,
    dismissTip: () -> Unit,
    folderName: String? = null,
) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            folderName?.let { "$it › Página" } ?: "PÁGINA",
            color = colors.primary,
            style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.8.sp,
        )
        Box {
            Text(
                "Digite \"/\" para formatar",
                color = colors.onSurfaceVariant.copy(alpha = EditorSecondaryAlpha),
                style = MaterialTheme.typography.labelSmall,
            )
            if (bodyTip) EditorTipPopup(dismissTip)
        }
    }
}

@Composable
private fun EditorTipPopup(dismiss: () -> Unit) {
    val offset = with(LocalDensity.current) { IntOffset(0, 26.dp.roundToPx()) }
    val accessibility = LocalAccessibilityManager.current
    val dismissNow by rememberUpdatedState(dismiss)
    LaunchedEffect(accessibility) {
        delay(accessibility?.calculateRecommendedTimeoutMillis(
            originalTimeoutMillis = 9_000, containsText = true, containsControls = true,
        ) ?: 9_000L)
        dismissNow()
    }
    Popup(
        alignment = Alignment.TopEnd,
        offset = offset,
        onDismissRequest = dismiss,
        properties = PopupProperties(focusable = false),
    ) {
        Surface(
            modifier = Modifier.widthIn(max = 270.dp).semantics { liveRegion = LiveRegionMode.Polite },
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            shadowElevation = 6.dp,
        ) {
            Column(Modifier.padding(start = 16.dp, top = 14.dp, end = 12.dp, bottom = 4.dp)) {
                Text("Escreva \"/\" para abrir o menu de ferramentas.", style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = dismiss, modifier = Modifier.align(Alignment.End)) { Text("Entendi") }
            }
        }
    }
}

@Composable
private fun PageField(
    value: String,
    onChange: (String, Int) -> Unit,
    hint: String?,
    label: String,
    readOnly: Boolean,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
    singleLine: Boolean = false,
    placeholderAlpha: Float = 1f,
    cursorVisible: Boolean = true,
    redoOffset: Int? = null,
) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    var editor by rememberEditorValue(value, redoOffset)
    BasicTextField(
        value = editor,
        onValueChange = { next ->
            val changed = next.text != editor.text
            editor = next
            if (changed) onChange(next.text, next.selection.end)
        },
        modifier = modifier.fillMaxWidth().heightIn(min = 48.dp)
            .semantics { contentDescription = label },
        textStyle = style.copy(color = colors.onSurface),
        cursorBrush = SolidColor(if (cursorVisible) colors.primary else Color.Transparent),
        readOnly = readOnly,
        singleLine = singleLine,
        keyboardOptions = KeyboardOptions(imeAction = if (singleLine) ImeAction.Next else ImeAction.Default),
        keyboardActions = androidx.compose.foundation.text.KeyboardActions(onNext = {
            focus.moveFocus(androidx.compose.ui.focus.FocusDirection.Next)
        }),
        decorationBox = { innerField ->
            Box(if (singleLine) Modifier.fillMaxWidth() else Modifier.fillMaxSize(), contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart) {
                if (hint != null && value.isBlank()) Text(hint, color = colors.onSurfaceVariant.copy(alpha = placeholderAlpha), style = style)
                innerField()
            }
        },
    )
}

@Composable
private fun IdentityReviewDialog(model: NotesViewModel, dismiss: () -> Unit) {
    var targets by remember { mutableStateOf<List<ReviewTarget>?>(null) }
    var selected by remember { mutableStateOf<ReviewTarget?>(null) }
    var copyTitle by remember(selected) { mutableStateOf("") }
    var note by remember { mutableStateOf<ReviewedNote?>(null) }
    var failure by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { targets = model.reviewList() }
    LaunchedEffect(selected) {
        val target = selected ?: return@LaunchedEffect
        try {
            note = model.inspectReview(target)
        } catch (e: java.io.IOException) {
            failure = e.message ?: "Não foi possível ler o arquivo."
        }
    }
    fun back() {
        if (selected == null) dismiss()
        else { selected = null; note = null; failure = null }
    }
    AlertDialog(
        onDismissRequest = { back() },
        title = { Text(if (selected == null) "Revisar vínculos" else "Conferir página") },
        text = {
            if (selected == null) {
                LazyColumn(Modifier.heightIn(max = 320.dp)) {
                    items(targets.orEmpty(), key = { it.path }) { target ->
                        TextButton(onClick = { selected = target }) {
                            Text(target.path, Modifier.fillMaxWidth())
                        }
                    }
                }
            } else {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(selected!!.path, fontWeight = FontWeight.Bold)
                    failure?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    val current = note
                    if (current == null && failure == null) CircularProgressIndicator()
                    if (current != null) {
                        Text(current.preview.ifBlank { "Página vazia" })
                        val old = current.target.previous
                        Text(when {
                            old == null -> "Identidade incerta. Salvar uma cópia cria outra página nesta pasta. Os originais continuam em conflito até você separá-los no gerenciador de arquivos."
                            !current.canReconnect -> "O conteúdo difere do registrado em $old. A reconexão foi bloqueada."
                            old != current.target.path -> "O conteúdo coincide com $old. Reconecte apenas se você moveu essa página. Links antigos não serão reescritos."
                            else -> "Reconecte apenas se esta for a mesma página após uma edição externa. Ela voltará a usar a identidade anterior."
                        })
                        if (model.physical) OutlinedTextField(copyTitle, { copyTitle = it },
                            singleLine = true, label = { Text("Título da cópia") })
                        if (current.canReconnect) {
                            TextButton(onClick = { dismiss(); model.resolveIdentity(current, true) }) {
                                Text("Reconectar página")
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            note?.let { current ->
                TextButton(enabled = !model.physical || copyTitle.isNotBlank(), onClick = { dismiss(); model.resolveIdentity(current, false, copyTitle) }) {
                    Text("Salvar cópia")
                }
            }
        },
        dismissButton = { TextButton(onClick = { back() }) { Text(if (selected == null) "Fechar" else "Voltar") } },
    )
}
