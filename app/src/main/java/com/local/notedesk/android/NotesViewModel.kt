package com.local.notedesk.android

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

data class NotesState(
    val notes: List<Note> = emptyList(),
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
    internal val recentPreviews = RecentPreviewCache()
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
                    withContext(Dispatchers.IO) { maintainAttachments(attachments.toPath(), store, drafts) }
                    lastPhotoScan = android.os.SystemClock.elapsedRealtime()
                } catch (error: IOException) {
                    // Maintenance is optional. Retry on the next visit to the list.
                    android.util.Log.w("NoteMe", "Limpeza de anexos adiada.", error)
                }
            }
        }
    }

    init {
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

    fun deleteNote(note: Note) {
        if (state.value.busy || state.value.draft != null) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                writes.withLock {
                    withContext(Dispatchers.IO) {
                        // A leftover checkpoint for this page must not resurrect it on launch.
                        if (drafts.read()?.id == note.id) drafts.clear()
                        store.delete(note)
                    }
                    forgetStoredNote(note.id)
                    schedulePhotoMaintenance()
                }
            } catch (error: IOException) {
                state.update { it.copy(error = "Não foi possível apagar a nota. ${error.message.orEmpty()}") }
            } finally {
                state.update { it.copy(busy = false) }
            }
        }
    }

    // Called under writes after the Markdown file has been removed.
    private suspend fun forgetStoredNote(id: UUID) {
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

    suspend fun attachmentPreview(id: java.util.UUID, sampleSize: Int): Bitmap? = withContext(Dispatchers.IO) {
        BitmapFactory.decodeFile(attachments.resolve("$id.jpg").path, BitmapFactory.Options().apply { inSampleSize = sampleSize })
    }

    internal suspend fun featuredThumbnail(id: UUID): Bitmap? = withContext(Dispatchers.IO) {
        val file = attachments.resolve("$id.jpg")
        val length = file.length()
        if (length == 0L) return@withContext null
        val key = ThumbnailKey(id, file.lastModified(), length)
        featuredThumbnails.get(key)
            ?: BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = 8 })
                ?.also { featuredThumbnails.put(key, it) }
    }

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
        open(page)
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

    fun reload(restore: Boolean = false) = viewModelScope.launch {
        state.update { it.copy(busy = true, error = null) }
        try {
            val (listing, library) = withContext(Dispatchers.IO) {
                val listing = store.list()
                val library = try { libraryStore.load() } catch (_: IOException) { null }
                listing to library
            }
            state.update {
                it.copy(
                    notes = listing.notes, unreadable = listing.unreadable,
                    library = library ?: NoteLibrary(), libraryReadable = library != null,
                )
            }
            if (restore) {
                val pending = withContext(Dispatchers.IO) { drafts.read() }
                if (pending != null) {
                    val saved = listing.notes.find { it.id == pending.id }
                    if (!pending.hasContent || (saved != null && saved.title == pending.title && saved.body == pending.body)) {
                        withContext(Dispatchers.IO) { drafts.clear() }
                    } else {
                        state.update { it.copy(draft = pending, dirty = true) }
                    }
                }
            }
            if (restore && listing.unreadable == 0 && (state.value.pinnedNoteId != null || library?.assignments?.isNotEmpty() == true)) {
                val known = listing.notes.mapTo(mutableSetOf()) { it.id }
                state.value.draft?.let { known += it.id }
                if (state.value.pinnedNoteId?.let { it !in known } == true) pinNote(null)
                if (library != null && library.assignments.keys.any { it !in known }) {
                    val cleaned = library.copy(assignments = library.assignments.filterKeys { it in known })
                    withContext(Dispatchers.IO) { libraryStore.save(cleaned) }
                    state.update { it.copy(library = cleaned) }
                }
            }
            schedulePhotoMaintenance()
        } catch (error: IOException) {
            state.update { it.copy(error = "Não foi possível abrir as páginas. ${error.message.orEmpty()}") }
        } finally {
            state.update { it.copy(busy = false) }
        }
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

    fun open(note: Note) = navigate(note, emptyList())

    fun openLinked(note: Note) {
        val current = state.value
        val source = current.draft ?: return
        navigate(note, current.noteHistory + source.id)
    }

    fun backFromNote() {
        val current = state.value
        val available = current.notes.associateBy { it.id }
        val index = current.noteHistory.indexOfLast { it in available }
        if (index < 0) {
            navigate(null, emptyList())
        } else {
            navigate(available.getValue(current.noteHistory[index]), current.noteHistory.take(index))
        }
    }

    private fun navigate(note: Note?, history: List<UUID>) {
        if (state.value.busy) return
        state.update { it.copy(busy = true) }
        timer?.cancel()
        viewModelScope.launch {
            try {
                writes.withLock {
                    if (savePending()) {
                        emptiedInEditor?.let { id ->
                            if (id != note?.id) {
                                forgetStoredNote(id)
                                emptiedInEditor = null
                            }
                        }
                        if (note == null) schedulePhotoMaintenance()
                        val latest = state.value.notes.firstOrNull { it.id == note?.id } ?: note
                        editHistory.clear()
                        historyPage = latest?.id
                        state.update { it.copy(draft = latest, noteHistory = history, error = null,
                            canUndo = false, canRedo = false, redoCaret = null) }
                    }
                }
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
                        val listing = withContext(Dispatchers.IO) { store.list() }
                        state.update { it.copy(notes = listing.notes, unreadable = listing.unreadable) }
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
                    withContext(Dispatchers.IO) { drafts.clear() }
                    emptiedInEditor?.let { forgetStoredNote(it) }
                    emptiedInEditor = null
                    state.update { it.copy(draft = null, noteHistory = emptyList(), dirty = false, error = null) }
                }
                reload()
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
                            notes = listOf(saved) + latest.notes.filterNot { it.id == saved.id },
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
                val imported = writes.withLock {
                    withContext(Dispatchers.IO) {
                        val name = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }
                        val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Arquivo inacessível.")
                        store.save(input.use { readImportedNote(it, name) })
                    }
                }
                editHistory.clear()
                historyPage = imported.id
                state.update { it.copy(canUndo = false, canRedo = false, redoCaret = null, notes = listOf(imported) + it.notes, draft = imported, noteHistory = emptyList(), error = null) }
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

    internal fun prepareExport(note: Note?, ready: (String, Boolean, ArchiveResult?) -> Unit, failed: () -> Unit) {
        if (exporting || state.value.busy) return
        exporting = true
        viewModelScope.launch {
            try {
                val result = writes.withLock {
                    withContext(Dispatchers.IO) {
                        if (note != null) {
                            writeAtomically(exportFile, Markdown.encode(note).toByteArray(Charsets.UTF_8))
                            null
                        } else prepareArchive(exportFile, store, attachments.toPath())
                    }
                }
                val name = note?.exportName ?: if (result?.partial == true) "NoteMe-parcial.zip" else "NoteMe-Mobile.zip"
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
