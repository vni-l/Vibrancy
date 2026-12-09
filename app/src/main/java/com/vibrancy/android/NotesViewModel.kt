package com.vibrancy.android

import android.app.Application
import android.net.Uri
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.provider.OpenableColumns
import android.util.LruCache
import java.nio.file.Files
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.nio.file.NoSuchFileException
import java.io.IOException
import java.util.UUID

data class NotesState(
    val indexing: Boolean = true,
    val notes: List<NoteHeader> = emptyList(),
    val draft: Note? = null,
    val noteHistory: List<UUID> = emptyList(),
    val busy: Boolean = true,
    val dirty: Boolean = false,
    val saving: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val redoCaret: EditCaret? = null,
    val dark: Boolean = false,
    val backgroundTone: BackgroundTone = BackgroundTone.Original,
    val unreadable: Int = 0,
    val error: String? = null,
    val workspaceName: String = "",
    val workspaceReady: Boolean = false,
    val homeTipPending: Boolean = false,
    val libraryTipPending: Boolean = false,
    val workspacePhoto: Bitmap? = null,
    val loadingPhoto: Boolean = false,
    val pinnedNoteId: UUID? = null,
    val library: NoteLibrary = NoteLibrary(),
    val libraryReadable: Boolean = true,
)

class NotesViewModel(private val app: Application) : AndroidViewModel(app) {
    private val store = NoteStore(app.filesDir.resolve("notes").toPath())
    private val libraryStore = LibraryStore(app.filesDir.resolve("library.properties").toPath())
    private val drafts = DraftStore(app.filesDir.resolve("pending-note").toPath())
    private val exportFile = app.filesDir.resolve("pending-export").toPath()
    private val preferences = app.getSharedPreferences("appearance", 0)
    private val notePreferences = app.getSharedPreferences("notes", 0)
    private val attachments = app.filesDir.resolve("attachments")
    private val photoPath = app.filesDir.resolve("workspace-photo.jpg").toPath()
    private val state = MutableStateFlow(
        NotesState(
            dark = preferences.getBoolean("dark", false),
            backgroundTone = preferences.getString("backgroundTone", null).let { key ->
                BackgroundTone.entries.firstOrNull { it.name == key } ?: BackgroundTone.Original
            },
            workspaceName = preferences.getString("workspaceName", "").orEmpty(),
            workspaceReady = preferences.getBoolean("workspaceReady", false),
            homeTipPending = preferences.getBoolean("homeTipPending", false),
            libraryTipPending = preferences.getBoolean("libraryTipPending", false),
            pinnedNoteId = notePreferences.getString("pinnedNoteId", null)?.let {
                runCatching { UUID.fromString(it) }.getOrNull()
            },
        ),
    )
    val ui = state.asStateFlow()
    private val index = NoteIndex(app)
    internal val recentPreviews = RecentPreviewCache(load = ::loadPreview)
    // Main-thread overlay of confirmed edits during this scan, including deletion tombstones.
    private var scanEdits: MutableMap<UUID, NoteHeader?>? = null
    private var scanJob: Job? = null
    private var pageJob: Job? = null
    private var warmCursor: NoteHeader? = null
    private val pendingPreviews = mutableMapOf<UUID, Job>()
    private val imageLocks = Array(8) { Mutex() }
    private val decodeSlots = kotlinx.coroutines.sync.Semaphore(2)
    private data class ThumbnailKey(val id: UUID, val modifiedAt: Long, val length: Long)
    private val featuredThumbnails = object : LruCache<ThumbnailKey, Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: ThumbnailKey, value: Bitmap): Int = value.allocationByteCount
    }
    val location get() = store.directory.toString()
    // Serializa alterações de notas, checkpoints, biblioteca, importação e manutenção de fotos.
    private val writes = Mutex()
    private val editHistory = EditHistory()
    private var historyPage: UUID? = null
    private var timer: Job? = null
    private var checkpoint: Job? = null
    private var exporting = false
    private var photoMaintenance: Job? = null
    private var emptiedInEditor: UUID? = null
    private var lastPhotoScan: Long? = null

    private fun schedulePhotoMaintenance() {
        if (photoMaintenance?.isActive == true || lastPhotoScan?.let { android.os.SystemClock.elapsedRealtime() - it < 60_000 } == true) return
        photoMaintenance = viewModelScope.launch {
            delay(10_000)
            writes.withLock {
                if (state.value.draft != null || state.value.busy || state.value.unreadable != 0) return@withLock
                try {
                    withContext(Dispatchers.IO) {
                        maintainAttachments(attachments.toPath(), store, drafts) { ensureActive() }
                    }
                    lastPhotoScan = android.os.SystemClock.elapsedRealtime()
                } catch (error: IOException) {
                    // Maintenance is optional. Retry on the next visit to the list.
                    android.util.Log.w("Vibrancy", "Limpeza de anexos adiada.", error)
                }
            }
        }
    }

    init {
        viewModelScope.coroutineContext[Job]?.invokeOnCompletion { index.close() }
        reload(restore = true)
        viewModelScope.launch {
            val photo = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(photoPath.toString()) }
            state.update { if (it.workspacePhoto == null) it.copy(workspacePhoto = photo) else it }
        }
    }

    fun pinNote(id: UUID?) {
        if (id != null && state.value.notes.none { it.id == id }) return
        notePreferences.edit().putString("pinnedNoteId", id?.toString()).apply()
        state.update { it.copy(pinnedNoteId = id) }
    }

    fun createFolder(name: String, saved: (UUID) -> Unit) {
        val id = UUID.randomUUID()
        updateLibrary({ it.addFolder(name, id) }) { saved(id) }
    }

    fun moveNote(note: UUID, folder: UUID?, saved: () -> Unit) {
        if (state.value.notes.none { it.id == note }) return
        updateLibrary({ it.move(note, folder) }, saved)
    }

    fun removeFolder(folder: UUID, saved: () -> Unit) {
        updateLibrary({ it.removeFolder(folder) }, saved)
    }

    private fun updateLibrary(change: (NoteLibrary) -> NoteLibrary, saved: () -> Unit) {
        val current = state.value
        if (current.busy || current.draft != null || !current.libraryReadable) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                writes.withLock {
                    val next = change(state.value.library)
                    withContext(Dispatchers.IO) { libraryStore.save(next) }
                    state.update { it.copy(library = next, error = null) }
                }
                saved()
            } catch (error: IOException) {
                state.update { it.copy(error = "Não foi possível salvar a biblioteca. ${error.message.orEmpty()}") }
            } catch (error: IllegalArgumentException) {
                state.update { it.copy(error = error.message ?: "Alteração inválida na biblioteca.") }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    fun deleteNote(note: NoteHeader) {
        if (state.value.busy || state.value.draft != null) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                writes.withLock {
                    withContext(Dispatchers.IO) {
                        // A leftover checkpoint for this page must not resurrect it on launch.
                        val source = store.read(note.id)
                        if (source.revision != note.revision || source.title != note.title) throw NoteConflict()
                        if (drafts.read()?.id == note.id) drafts.clear()
                        store.delete(source)
                    }
                    forgetStoredNote(note.id)
                    schedulePhotoMaintenance()
                }
            } catch (conflict: NoteConflict) {
                try { writes.withLock { refreshOriginal(note.id) } } catch (_: IOException) { /* Nova leitura indisponível. */ }
                state.update { it.copy(error = "A nota mudou desde a confirmação de exclusão.") }
            } catch (error: IOException) {
                state.update { it.copy(error = "Não foi possível apagar a nota. ${error.message.orEmpty()}") }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    // Called under writes after the Markdown file has been removed.
    private suspend fun forgetStoredNote(id: UUID) {
        removeFromIndex(id)
        val before = state.value
        val cleaned = before.library.move(id, null)
        if (before.libraryReadable && cleaned != before.library) {
            try {
                withContext(Dispatchers.IO) { libraryStore.save(cleaned) }
            } catch (_: IOException) {
                // A stale assignment is ignored when the note no longer exists.
            }
        }
        if (state.value.pinnedNoteId == id) pinNote(null)
        state.update { current ->
            current.copy(notes = current.notes.filterNot { it.id == id }, library = cleaned, error = null)
        }
    }

    internal fun importAttachment(uri: Uri, completed: (NoteEmbed?) -> Unit) {
        viewModelScope.launch {
            val id = java.util.UUID.randomUUID()
            val saved = try {
                writes.withLock {
                    withContext(Dispatchers.IO) {
                        storeWorkspacePhoto(app.contentResolver, uri, attachments.resolve("$id.jpg").toPath(), maxSize = 1200)
                    }
                }
                NoteEmbed(EmbedKind.Image, id)
            } catch (_: IOException) {
                null
            } catch (_: SecurityException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
            completed(saved)
        }
    }

    suspend fun attachmentPreview(id: UUID, sampleSize: Int): Bitmap? = withContext(Dispatchers.IO) {
        imageLocks[Math.floorMod(id.hashCode(), imageLocks.size)].withLock {
            val file = attachments.resolve("$id.jpg")
            val length = file.length()
            if (length == 0L) return@withLock null
            val key = ThumbnailKey(id, file.lastModified(), length)
            if (sampleSize == 8) featuredThumbnails.get(key)?.let { return@withLock it }
            val bitmap = decodeSlots.withPermit {
                BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
            }
            if (sampleSize == 8 && bitmap != null) featuredThumbnails.put(key, bitmap)
            bitmap
        }
    }

    internal suspend fun featuredThumbnail(id: UUID): Bitmap? = attachmentPreview(id, 8)

    fun saveWorkspace(name: String, tone: BackgroundTone) {
        val label = name.trim().ifEmpty { "Meu perfil" }
        val completingSetup = !state.value.workspaceReady
        preferences.edit().putString("backgroundTone", tone.name).putString("workspaceName", label).putBoolean("workspaceReady", true).apply {
            if (completingSetup) {
                putBoolean("homeTipPending", true)
                putBoolean("libraryTipPending", true)
                putBoolean("firstEditorTipPending", true)
            }
        }.apply()
        state.update {
            it.copy(
                workspaceName = label,
                backgroundTone = tone,
                workspaceReady = true,
                homeTipPending = completingSetup || it.homeTipPending,
                libraryTipPending = completingSetup || it.libraryTipPending,
            )
        }
    }

    fun markHomeTipShown() {
        preferences.edit().putBoolean("homeTipPending", false).apply()
        state.update { it.copy(homeTipPending = false) }
    }

    fun markLibraryTipShown() {
        preferences.edit().putBoolean("libraryTipPending", false).apply()
        state.update { it.copy(libraryTipPending = false) }
    }

    fun newPage(): UUID? {
        val current = state.value
        if (current.busy || current.draft != null) return null
        val page = Note(createdAt = System.currentTimeMillis())
        if (preferences.getBoolean("firstEditorTipPending", false)) {
            val trackedId = preferences.getString("firstEditorTipPage", null)
            // An empty page abandoned before its first edit has no file to reopen.
            if (current.notes.none { it.id.toString() == trackedId }) {
                preferences.edit().putString("firstEditorTipPage", page.id.toString()).apply()
            }
        }
        navigate(page.id, emptyList(), page)
        return page.id
    }

    fun takeFirstEditorTip(id: UUID): Boolean {
        if (state.value.draft?.id != id ||
            !preferences.getBoolean("firstEditorTipPending", false) ||
            preferences.getString("firstEditorTipPage", null) != id.toString()
        ) return false
        preferences.edit().putBoolean("firstEditorTipPending", false).remove("firstEditorTipPage").apply()
        return true
    }

    fun chooseWorkspacePhoto(uri: Uri, failed: () -> Unit) {
        if (state.value.loadingPhoto) return
        state.update { it.copy(loadingPhoto = true) }
        viewModelScope.launch {
            try {
                val photo = withContext(Dispatchers.IO) { storeWorkspacePhoto(app.contentResolver, uri, photoPath) }
                state.update { it.copy(workspacePhoto = photo) }
            } catch (_: IOException) {
                failed()
            } catch (_: SecurityException) {
                failed()
            } catch (_: IllegalArgumentException) {
                failed()
            } finally {
                state.update { it.copy(loadingPhoto = false) }
            }
        }
    }

    internal suspend fun readNote(id: UUID): Note? = withContext(Dispatchers.IO) {
        try { store.read(id) } catch (_: IOException) { null }
    }

    internal suspend fun search(notes: List<NoteHeader>, scope: NoteSearch, term: String) =
        store.search(notes, scope, term)

    internal suspend fun loadPreview(header: NoteHeader): IndexedPreview? {
        pendingPreviews[header.id]?.join()
        withContext(Dispatchers.IO) { index.preview(header) }?.let { return it }
        // Recupera também uma linha isolada cujo payload foi danificado.
        val entry = try {
            val stamp = withContext(Dispatchers.IO) { store.stamp(header.id) }
            store.prepare(header.id, stamp)
        } catch (_: IOException) { null } ?: return null
        if (entry.row.header.revision != header.revision) return null
        writes.withLock {
            withContext(Dispatchers.IO) {
                if (matchesSource(entry.row)) index.put(listOf(entry))
            }
        }
        return entry.preview
    }

    private fun matchesSource(row: IndexRow): Boolean = try {
        store.stamp(row.header.id) == row.stamp
    } catch (_: IOException) { false }

    fun reload(restore: Boolean = false) {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            val edits = mutableMapOf<UUID, NoteHeader?>()
            scanEdits = edits
            state.update { it.copy(busy = true, indexing = true, error = null) }
            var initializing = true
            try {
                val pin = state.value.pinnedNoteId
                val (first, cursor) = withContext(Dispatchers.IO) {
                    val rows = index.firstPage(pin)
                    rows.filter(::matchesSource).map { it.header }.sortedWith(recentOrder) to
                        rows.getOrNull(homePageSize - 1)?.header
                }
                warmCursor = cursor
                val pinned = if (pin != null && first.none { it.id == pin }) {
                    try {
                        val stamp = withContext(Dispatchers.IO) { store.stamp(pin) }
                        store.prepare(pin, stamp)?.also { withContext(Dispatchers.IO) { index.put(listOf(it)) } }
                    } catch (_: IOException) { null }
                } else null
                state.update { it.copy(notes = pinned?.let { first.withHeader(it.row.header) } ?: first) }
                val library = withContext(Dispatchers.IO) {
                    try { libraryStore.load() } catch (_: IOException) { null }
                }
                if (restore) restoreCheckpoint()
                state.update { it.copy(library = library ?: NoteLibrary(), libraryReadable = library != null, busy = false) }
                initializing = false
                val unreadable = store.reconcile(index, pin, writes, edits) { notes, failures ->
                    warmCursor = null
                    state.update { it.copy(notes = notes, unreadable = failures) }
                }
                if (restore && unreadable == 0) writes.withLock { cleanupMissingOrganization() }
                schedulePhotoMaintenance()
            } catch (error: java.nio.file.DirectoryIteratorException) {
                state.update { it.copy(error = "Não foi possível listar as páginas.") }
            } catch (error: IOException) {
                state.update { it.copy(error = "Não foi possível abrir as páginas. ${error.message.orEmpty()}") }
            } finally {
                if (scanEdits === edits) {
                    warmCursor = null
                    scanEdits = null
                    state.update { it.copy(indexing = false, busy = if (initializing) false else it.busy) }
                }
            }
        }
    }

    // Enquanto a enumeração roda, a rolagem pode avançar diretamente pelo índice de ordenação.
    internal fun requestCachedPage() {
        val last = warmCursor ?: return
        if (pageJob?.isActive == true) return
        pageJob = viewModelScope.launch {
            val (headers, next) = withContext(Dispatchers.IO) {
                val rows = index.pageAfter(last)
                rows.filter(::matchesSource).map { it.header } to rows.getOrNull(homePageSize - 1)?.header
            }
            if (last != warmCursor) return@launch
            warmCursor = next
            val fresh = headers.filterNot { scanEdits?.containsKey(it.id) == true }
            state.update { current ->
                current.copy(notes = (current.notes + fresh).distinctBy { it.id }.sortedWith(recentOrder))
            }
        }
    }

    private suspend fun refreshOriginal(id: UUID) {
        val source = try { withContext(Dispatchers.IO) { store.read(id) } }
            catch (_: NoSuchFileException) { null }
        if (source == null) forgetStoredNote(id) else {
            val header = indexSaved(source)
            state.update { it.copy(notes = it.notes.withHeader(header)) }
        }
    }

    private suspend fun restoreCheckpoint() {
        val pending = withContext(Dispatchers.IO) { drafts.read() } ?: return
        val saved = readNote(pending.id)
        if (!pending.hasContent || (saved?.title == pending.title && saved.body == pending.body)) {
            withContext(Dispatchers.IO) { drafts.clear() }
        } else state.update { it.copy(draft = pending, dirty = true) }
    }

    private suspend fun cleanupMissingOrganization() {
        val current = state.value
        val candidates = current.library.assignments.keys + listOfNotNull(current.pinnedNoteId)
        if (candidates.isEmpty()) return
        val known = current.notes.mapTo(mutableSetOf()) { it.id }
        current.draft?.let { known += it.id }
        val absent = withContext(Dispatchers.IO) {
            candidates.filter { it !in known && Files.notExists(store.directory.resolve("$it.md")) }.toSet()
        }
        if (state.value.pinnedNoteId in absent) pinNote(null)
        if (current.libraryReadable && current.library.assignments.keys.any { it in absent }) {
            val cleaned = current.library.copy(assignments = current.library.assignments.filterKeys { it !in absent })
            withContext(Dispatchers.IO) { libraryStore.save(cleaned) }
            state.update { it.copy(library = cleaned) }
        }
    }

    // Chamado sob writes, depois do commit Markdown. A preparação nunca bloqueia o checkpoint seguinte.
    private suspend fun indexSaved(note: Note): NoteHeader {
        val stamp = withContext(Dispatchers.IO) {
            try { store.stamp(note.id) } catch (_: IOException) { null }
        }
        val header = note.header().copy(updatedAt = stamp?.updatedAt ?: note.updatedAt)
        scanEdits?.put(note.id, header)
        pendingPreviews.remove(note.id)?.cancel()
        if (stamp != null) {
            pendingPreviews[note.id] = viewModelScope.launch {
                try {
                    val preview = preparePreview(note.body)
                    val row = IndexRow(header, stamp)
                    writes.withLock {
                        withContext(Dispatchers.IO) { if (matchesSource(row)) index.put(listOf(PreparedRow(row, preview))) }
                    }
                } finally {
                    if (pendingPreviews[note.id] === coroutineContext[Job]) pendingPreviews.remove(note.id)
                }
            }
        }
        return header
    }

    private suspend fun removeFromIndex(id: UUID) {
        scanEdits?.put(id, null)
        pendingPreviews.remove(id)?.cancel()
        withContext(Dispatchers.IO) { index.remove(id) }
    }

    fun theme(dark: Boolean) {
        preferences.edit().putBoolean("dark", dark).apply()
        state.update { it.copy(dark = dark) }
    }

    private fun prepareHistory(note: Note) {
        if (historyPage != note.id) {
            editHistory.clear()
            historyPage = note.id
        }
    }

    fun edit(title: String? = null, body: String? = null, caretOffset: Int? = null) {
        val current = state.value
        val draft = current.draft ?: return
        if (current.busy) return
        val changed = draft.copy(title = title ?: draft.title, body = body ?: draft.body)
        if (changed.title == draft.title && changed.body == draft.body) return
        prepareHistory(draft)
        val caret = caretOffset?.let { EditCaret(inTitle = title != null, offset = it) }
        editHistory.record(NoteEdit.of(draft), NoteEdit.of(changed), android.os.SystemClock.elapsedRealtime(), caret)
        applyEditorText(changed)
    }

    fun undoEdit() = restoreEdit(redo = false)

    fun redoEdit() = restoreEdit(redo = true)

    private fun restoreEdit(redo: Boolean) {
        val current = state.value
        val draft = current.draft ?: return
        if (current.busy) return
        prepareHistory(draft)
        val restored = if (redo) editHistory.redo(NoteEdit.of(draft))
        else editHistory.undo(NoteEdit.of(draft))?.let { NoteRedo(it, null) }
        if (restored != null) {
            applyEditorText(draft.copy(title = restored.text.title, body = restored.text.body), restored.caret)
        }
    }

    private fun applyEditorText(changed: Note, redoCaret: EditCaret? = null) {
        state.update { it.copy(draft = changed, dirty = true, error = null,
            canUndo = editHistory.canUndo, canRedo = editHistory.canRedo, redoCaret = redoCaret) }
        scheduleCheckpoint()
        timer?.cancel()
        timer = viewModelScope.launch {
            delay(500)
            flush()
        }
    }

    // Protege o rascunho durante a digitação, antes da pausa de 500 ms que salva o Markdown.
    private fun scheduleCheckpoint() {
        if (checkpoint?.isActive == true) return
        checkpoint = viewModelScope.launch {
            delay(150)
            var captured: Note? = null
            try {
                writes.withLock {
                    val current = state.value
                    if (current.dirty) {
                        val note = current.draft ?: return@withLock
                        captured = note
                        withContext(Dispatchers.IO) { drafts.write(note) }
                    }
                }
            } catch (error: IOException) {
                state.update { it.copy(error = "Falha ao proteger o rascunho. ${error.message.orEmpty()}") }
            } finally {
                checkpoint = null
                if (captured != null && state.value.dirty && state.value.draft != captured) scheduleCheckpoint()
            }
        }
    }

    fun flush() {
        timer?.cancel()
        viewModelScope.launch { writes.withLock { savePending() } }
    }

    fun open(note: NoteHeader) = navigate(note.id, emptyList())

    fun openLinked(note: NoteHeader) {
        val current = state.value
        val source = current.draft ?: return
        navigate(note.id, current.noteHistory + source.id)
    }

    fun backFromNote() {
        val current = state.value
        val index = current.noteHistory.indexOfLast { id -> current.notes.any { it.id == id } }
        navigate(current.noteHistory.getOrNull(index), if (index < 0) emptyList() else current.noteHistory.take(index))
    }

    private fun navigate(id: UUID?, history: List<UUID>, newPage: Note? = null) {
        if (state.value.busy) return
        if (id != null) photoMaintenance?.cancel()
        state.update { it.copy(busy = true) }
        timer?.cancel()
        viewModelScope.launch {
            try {
                writes.withLock {
                    if (savePending()) {
                        emptiedInEditor?.let { emptied ->
                            if (emptied != id) {
                                forgetStoredNote(emptied)
                                emptiedInEditor = null
                            }
                        }
                        if (id == null) schedulePhotoMaintenance()
                        val latest = newPage ?: id?.let { withContext(Dispatchers.IO) { store.read(it) } }
                        if (latest?.revision != null && state.value.notes.firstOrNull { it.id == latest.id }?.revision != latest.revision) {
                            val header = indexSaved(latest)
                            state.update { it.copy(notes = it.notes.withHeader(header)) }
                        }
                        editHistory.clear()
                        historyPage = latest?.id
                        state.update { it.copy(draft = latest, noteHistory = history, error = null,
                            canUndo = false, canRedo = false, redoCaret = null) }
                    }
                }
            } catch (error: IOException) {
                state.update { it.copy(error = "Não foi possível abrir a nota. ${error.message.orEmpty()}") }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    fun saveAsCopy() {
        val current = state.value
        val original = current.draft ?: return
        if (current.busy || !current.dirty || !original.hasContent) return
        state.update { it.copy(busy = true) }
        timer?.cancel()
        viewModelScope.launch {
            try {
                writes.withLock {
                    // Give the recovery journal the new identity before committing the copy.
                    val copy = withContext(Dispatchers.IO) { drafts.fork(original) }
                    editHistory.clear()
                    historyPage = copy.id
                    state.update { it.copy(draft = copy, dirty = true, error = null, canUndo = false, canRedo = false, redoCaret = null) }
                    if (savePending()) {
                        try { refreshOriginal(original.id) } catch (_: IOException) {
                            state.update { it.copy(error = "Cópia salva. Não foi possível reler a nota original.") }
                        }
                    }
                }
            } catch (error: IOException) {
                state.update { it.copy(error = "Falha ao proteger a cópia. ${error.message.orEmpty()}") }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    fun returnToListKeepingDiskVersion() {
        if (state.value.busy) return
        timer?.cancel()
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                writes.withLock {
                    val id = state.value.draft?.id
                    withContext(Dispatchers.IO) { drafts.clear() }
                    emptiedInEditor = null
                    state.update { it.copy(draft = null, noteHistory = emptyList(), dirty = false, error = null) }
                    if (id != null) {
                        try { refreshOriginal(id) } catch (_: IOException) {
                            state.update { it.copy(error = "Não foi possível reler a versão em disco.") }
                        }
                    }
                }
                state.update { it.copy(busy = false) }
            } catch (error: IOException) {
                state.update { it.copy(busy = false, error = "Falha ao descartar. ${error.message.orEmpty()}") }
            }
        }
    }

    // Executado com writes adquirido. Novas teclas durante o IO mantêm dirty e geram outra passagem.
    private suspend fun savePending(): Boolean {
        if (!state.value.dirty) return true
        while (state.value.dirty) {
            val draft = state.value.draft ?: return false
            state.update { it.copy(saving = true) }
            try {
                val saved = withContext(Dispatchers.IO) {
                    drafts.write(draft)
                    store.saveDraft(draft)
                }
                // Adia a limpeza da pasta/fixação até sair, caso a pessoa esvazie e reescreva a página.
                if (saved == null && draft.revision != null) emptiedInEditor = draft.id
                if (saved != null) emptiedInEditor = null
                val header = saved?.let { indexSaved(it) }
                if (saved == null) removeFromIndex(draft.id)
                state.update { latest ->
                    val edited = latest.draft ?: draft
                    val moreEdits = edited.title != draft.title || edited.body != draft.body
                    if (saved == null) {
                        latest.copy(
                            notes = latest.notes.filterNot { it.id == draft.id },
                            draft = edited.copy(revision = null, updatedAt = 0),
                            dirty = moreEdits,
                            error = null,
                        )
                    } else {
                        latest.copy(
                            notes = latest.notes.withHeader(requireNotNull(header)),
                            draft = edited.copy(
                                revision = saved.revision, updatedAt = saved.updatedAt, createdAt = saved.createdAt,
                            ),
                            dirty = moreEdits,
                            error = null,
                        )
                    }
                }
            } catch (error: IOException) {
                state.update { it.copy(error = "Falha ao salvar. ${error.message.orEmpty()}") }
                return false
            } finally {
                state.update { it.copy(saving = false) }
            }
        }
        try {
            withContext(Dispatchers.IO) {
                // A committed draft is safe to recover if cleanup was interrupted.
                drafts.clear()
            }
        } catch (_: IOException) {
            // Opening the app compares the checkpoint against the committed document.
        }
        return true
    }

    fun importPage(uri: Uri, completed: (String) -> Unit) {
        if (state.value.busy) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                val (imported, header) = writes.withLock {
                    withContext(Dispatchers.IO) {
                        val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Arquivo inacessível.")
                        store.save(input.use { readImportedNote(it, name) })
                    }.let { it to indexSaved(it) }
                }
                editHistory.clear()
                historyPage = imported.id
                state.update { it.copy(canUndo = false, canRedo = false, redoCaret = null, notes = it.notes.withHeader(header), draft = imported, noteHistory = emptyList(), error = null) }
                completed("Página importada")
            } catch (error: IOException) {
                completed("Não foi possível importar. ${error.message.orEmpty()}")
            } catch (_: SecurityException) {
                completed("Sem acesso ao arquivo selecionado.")
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    internal fun prepareExport(note: NoteHeader?, ready: (String, Boolean, ArchiveResult?) -> Unit, failed: () -> Unit) {
        if (exporting || state.value.busy) return
        exporting = true
        viewModelScope.launch {
            try {
                var pageName: String? = null
                val result = writes.withLock {
                    withContext(Dispatchers.IO) {
                        if (note != null) {
                            val source = store.read(note.id)
                            pageName = source.exportName
                            writeAtomically(exportFile, Markdown.encode(source).toByteArray(Charsets.UTF_8))
                            null
                        } else prepareArchive(exportFile, store, attachments.toPath())
                    }
                }
                val name = pageName ?: if (result?.partial == true) "Vibrancy-parcial.zip" else "Vibrancy.zip"
                ready(name, note == null, result)
            } catch (_: IOException) {
                exporting = false
                failed()
            }
        }
    }

    fun finishExport(uri: Uri?, completed: (Boolean) -> Unit) {
        viewModelScope.launch {
            val success = withContext(Dispatchers.IO) {
                try {
                    if (uri == null) {
                        Files.deleteIfExists(exportFile)
                        return@withContext false
                    }
                    Files.newInputStream(exportFile).use { input ->
                        val output = app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()
                        output.use { input.copyTo(it) }
                    }
                    Files.deleteIfExists(exportFile)
                    true
                } catch (_: IOException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            exporting = false
            if (uri != null) completed(success)
        }
    }
}
