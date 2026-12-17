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
    val folderColors: Map<String, String> = emptyMap(),
    val location: String? = null,
    val storageSetup: Boolean = false,
    val storageFailure: Boolean = false,
    val storageBusy: Boolean = false,
    val storageMessage: String? = null,
    val legacy: Boolean = false,
    val restart: Boolean = false,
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
    val reviewCount: Int = 0,
    val workspaceName: String = "",
    val workspaceReady: Boolean = false,
    val homeTipPending: Boolean = false,
    val libraryTipPending: Boolean = false,
    val workspacePhoto: Bitmap? = null,
    val loadingPhoto: Boolean = false,
    val pinnedNoteId: UUID? = null,
    val library: NoteLibrary = NoteLibrary(),
    val libraryReadable: Boolean = true,
    val selectedFolder: UUID? = null,
    val restoreOffer: Boolean = false,
    val transfer: String? = null,
    val confirmingZip: Boolean = false,
    val transferRunning: Boolean = false,
    val imageGeneration: Int = 0,
)

class NotesViewModel(private val app: Application) : AndroidViewModel(app) {
    private val storage = app.getSharedPreferences("storage", 0)
    private val active = storage.getString("tree", null)?.let {
        TreeStorage(app, Uri.parse(it)).apply { baseId = storage.getString("base", null) }
    }
    private val suffix = active?.let { "-${it.scope}" }.orEmpty()
    private val store = NoteStore(app.filesDir.resolve("notes").toPath()).apply { tree = active }
    private val libraryStore = LibraryStore(app.filesDir.resolve("library$suffix.properties").toPath())
    private val drafts = DraftStore(app.filesDir.resolve("pending-note$suffix").toPath())
    private val exportFile = app.filesDir.resolve("pending-export").toPath()
    private val iconPreferences = app.getSharedPreferences("folder-icons$suffix", 0)
    private val preferences = app.getSharedPreferences("appearance", 0)
    private val notePreferences = app.getSharedPreferences("notes", 0)
    private val attachments = app.filesDir.resolve("attachments")
    private val photoPath = app.filesDir.resolve("workspace-photo.jpg").toPath()
    private val state = MutableStateFlow(
        NotesState(
            folderColors = iconPreferences.all.mapValues { it.value.toString() },
            dark = preferences.getBoolean("dark", false),
            backgroundTone = preferences.getString("backgroundTone", null).let { key ->
                BackgroundTone.entries.firstOrNull { it.name == key } ?: BackgroundTone.Original
            },
            workspaceName = preferences.getString("workspaceName", "").orEmpty(),
            workspaceReady = preferences.getBoolean("workspaceReady", false),
            homeTipPending = preferences.getBoolean("homeTipPending", false),
            libraryTipPending = preferences.getBoolean("libraryTipPending", false),
            pinnedNoteId = notePreferences.getString("pinnedNoteId$suffix", null)?.let {
                runCatching { UUID.fromString(it) }.getOrNull()
            },
        ),
    )
    val ui = state.asStateFlow()
    private val index = NoteIndex(app, suffix)
    internal val recentPreviews = RecentPreviewCache(load = ::loadPreview)
    // Main-thread overlay of confirmed edits during this scan, including deletion tombstones.
    private var scanEdits: MutableMap<UUID, NoteHeader?>? = null
    private var scanJob: Job? = null
    private var pageJob: Job? = null
    private var warmCursor: NoteHeader? = null
    private val pendingPreviews = mutableMapOf<UUID, Job>()
    private val imageLocks = Array(8) { Mutex() }
    private val decodeSlots = kotlinx.coroutines.sync.Semaphore(2)
    private val diskPhotos = AttachmentPreviews(app.cacheDir.resolve("photo-previews"))
    private val photoWriter = Dispatchers.IO.limitedParallelism(1)
    private val pendingPhotoWrites = kotlinx.coroutines.sync.Semaphore(2)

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
        if (active != null) return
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

    private var reconcileOnClose = false

    fun resumeStorage() {
        val current = state.value
        if (active != null && current.draft != null) {
            reconcileOnClose = true
            val draft = current.draft
            if (draft.revision != null && !current.busy && !current.dirty) viewModelScope.launch {
                writes.withLock {
                    val disk = readNote(draft.id)
                    if (state.value.draft == draft && disk?.revision != draft.revision) {
                        state.update { it.copy(error = "O arquivo mudou ou ficou indisponível. Volte à lista para reler a pasta.") }
                    }
                }
            }
        }
        if (active != null && !current.storageSetup && !current.storageBusy && !current.busy &&
            !current.storageFailure && current.transfer == null && current.draft == null && !current.restart) reload()
    }

    fun storageScreen(show: Boolean) {
        if (state.value.storageBusy) return
        if (!show && active == null && state.value.legacy) storage.edit().putBoolean("later", true).apply()
        state.update { it.copy(storageSetup = show, storageMessage = null) }
    }

    fun selectTree(uri: Uri?, flags: Int, name: String?, migrate: Boolean) {
        if (uri == null) {
            state.update { it.copy(storageMessage = "Seleção cancelada. Nenhum arquivo foi movido.") }
            return
        }
        if (state.value.storageBusy || state.value.draft != null) return
        state.update { it.copy(storageBusy = true, storageMessage = if (migrate) "Copiando e conferindo arquivos…" else "Verificando pasta…") }
        viewModelScope.launch {
            try {
                scanJob?.join()
                val result = writes.withLock {
                    withContext(Dispatchers.IO) {
                        documentIO {
                            val candidate = TreeStorage(app, uri)
                            try {
                                val chosen = candidate.authorize(flags, name)
                                chosen.refresh()
                                val count = if (migrate && active == null) {
                                    val library = libraryStore.load()
                                    val total = chosen.migrate(store.directory, attachments.toPath(), library)
                                    val pin = state.value.pinnedNoteId
                                    notePreferences.edit().putString("pinnedNoteId-${chosen.scope}", pin?.toString()).commit()
                                    total
                                } else null
                                if (!storage.edit().putString("tree", uri.toString()).putString("base", chosen.baseId)
                                    .putBoolean("offer", active == null && count == null).commit())
                                    throw IOException("Não foi possível registrar a pasta.")
                                if (active != null && active.tree != uri) active.release()
                                if (count == null) "Pasta ${chosen.label} · ${chosen.inventory().size} nota(s)"
                                else "$count arquivo(s) conferido(s). Originais privados preservados."
                            } catch (error: Exception) {
                                if (active?.tree != uri) candidate.release()
                                throw error
                            }
                        }
                    }
                }
                state.update { it.copy(restart = true, storageMessage = result) }
            } catch (error: IOException) {
                state.update { it.copy(storageBusy = false, storageMessage = error.message ?: "Falha ao validar a pasta.") }
            }
        }
    }

    fun pinNote(id: UUID?) {
        if (id != null && state.value.notes.none { it.id == id }) return
        notePreferences.edit().putString("pinnedNoteId$suffix", id?.toString()).apply()
        state.update { it.copy(pinnedNoteId = id) }
    }

    fun selectFolder(id: UUID?) {
        state.update { it.copy(selectedFolder = id?.takeIf(it.library.folders::containsKey)) }
    }

    private fun physicalChange(saved: () -> Unit, reconcile: Boolean = false, action: TreeStorage.() -> Unit) {
        val tree = active ?: return
        if (state.value.busy || state.value.draft != null) return
        state.update { it.copy(busy = true) }
        viewModelScope.launch {
            try {
                scanJob?.join()
                val library = writes.withLock {
                    withContext(Dispatchers.IO) { tree.action(); tree.initialLibrary() }
                }
                state.update { it.copy(library = library, selectedFolder = it.selectedFolder?.takeIf(library.folders::containsKey), error = null) }
                saved()
                if (reconcile) reload(refreshTree = false)
            } catch (e: IOException) {
                state.update { it.copy(error = e.message ?: "Não foi possível alterar a pasta.") }
            } finally {
                if (scanJob?.isActive != true) state.update { it.copy(busy = false) }
            }
        }
    }

    internal suspend fun reviewList() = withContext(Dispatchers.IO) { active?.reviews().orEmpty() }

    internal suspend fun inspectReview(target: ReviewTarget) = withContext(Dispatchers.IO) {
        active?.inspectReview(target)
    }

    internal fun resolveIdentity(note: ReviewedNote, reconnect: Boolean) {
        physicalChange({
            val message = if (reconnect) "Página reconectada" else "Cópia salva na mesma pasta"
            android.widget.Toast.makeText(app, message, android.widget.Toast.LENGTH_SHORT).show()
        }, true) { resolveReview(note, reconnect) }
    }

    fun createFolder(name: String, parent: UUID?, saved: (UUID) -> Unit) {
        if (active != null) {
            val prefix = if (parent == null) "" else state.value.library.folders[parent] ?: return
            if ('/' in name) return
            val path = prefix.child(name.trim())
            physicalChange({ saved(UUID.nameUUIDFromBytes(path.toByteArray())) }) { newFolder(path) }
        } else {
            val id = UUID.randomUUID()
            updateLibrary({ it.addFolder(name, id) }, { saved(id) })
        }
    }

    fun moveNote(note: UUID, folder: UUID?, saved: () -> Unit) {
        if (active == null) return updateLibrary({ it.move(note, folder) }, saved)
        val header = state.value.notes.firstOrNull { it.id == note } ?: return
        val from = active.paths[note] ?: return
        val dest = if (folder == null) "" else state.value.library.folders[folder] ?: return
        physicalChange(saved, true) { relocate(from, dest.child(from.substringAfterLast('/')), header) }
    }

    fun setFolderColor(id: UUID, color: String?) {
        val path = state.value.library.folders[id] ?: return
        iconPreferences.edit().putString(path, color).apply()
        state.update { it.copy(folderColors = iconPreferences.all.mapValues { entry -> entry.value.toString() }) }
    }

    private fun relocateColors(from: String, to: String?) {
        val affected = state.value.folderColors.filterKeys { it.under(from) }
        if (affected.isEmpty()) return
        val edit = iconPreferences.edit()
        affected.forEach { (path, color) ->
            edit.remove(path)
            if (to != null) edit.putString(to + path.removePrefix(from), color)
        }
        edit.apply()
        state.update { it.copy(folderColors = iconPreferences.all.mapValues { entry -> entry.value.toString() }) }
    }

    fun relocateFolder(folder: UUID, to: String, saved: () -> Unit) {
        if (!isLibraryFolder(to)) {
            state.update { it.copy(error = "Nome reservado pelo Vibrancy.") }
            return
        }
        val from = state.value.library.folders[folder] ?: return
        physicalChange({
            relocateColors(from, to)
            selectFolder(UUID.nameUUIDFromBytes(to.toByteArray()))
            saved()
        }, true) { relocate(from, to) }
    }

    fun removeFolder(folder: UUID, saved: () -> Unit) {
        val path = state.value.library.folders[folder] ?: return
        val removed = { relocateColors(path, null); saved() }
        if (active == null) return updateLibrary({ it.removeFolder(folder) }, removed)
        physicalChange(removed) { removeEmpty(path) }
    }

    private fun updateLibrary(
        change: (NoteLibrary) -> NoteLibrary,
        saved: () -> Unit,
    ) {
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
        if (active == null && before.libraryReadable && cleaned != before.library) {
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

    internal fun linkTo(id: UUID): NoteEmbed {
        val draft = state.value.draft
        val target = active?.paths?.get(id)
        return NoteEmbed(EmbedKind.Note, id, if (draft == null || target == null) null else
            relativePath(draft.directory.child("note.md"), target))
    }

    internal fun linkedId(draft: Note, embed: NoteEmbed): UUID? {
        val tree = active ?: return embed.id
        return linkedNote(draft.directory.child("note.md"), embed, tree.ids, tree.paths)
    }

    internal fun importAttachment(uri: Uri, completed: (NoteEmbed?) -> Unit) {
        val draft = state.value.draft ?: return
        viewModelScope.launch {
            val saved = try {
                writes.withLock {
                    withContext(Dispatchers.IO) {
                        if (active == null) {
                            val id = UUID.randomUUID()
                            storeWorkspacePhoto(app.contentResolver, uri, attachments.resolve("$id.jpg").toPath(), maxSize = 1200)
                            NoteEmbed(EmbedKind.Image, id)
                        } else documentIO {
                            val raw = app.contentResolver.openInputStream(uri)?.use { it.boundedBytes(imageLimit) }
                                ?: throw IOException("Imagem indisponível.")
                            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                            BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
                            val ext = bounds.outMimeType?.substringAfter('/')?.replace("jpeg", "jpg")
                            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || ext == null || !("a.$ext").isImagePath())
                                throw IOException("Formato de imagem inválido.")
                            // O armazenamento pode devolver uma cópia idêntica já existente.
                            val name = active.addImage(ext, raw)
                            val id = UUID.fromString(name.substringBeforeLast('.'))
                            NoteEmbed(EmbedKind.Image, id, relativePath(draft.directory.child("note.md"), "attachments/$name"))
                        }
                    }
                }
            } catch (_: IOException) { null }
              catch (_: SecurityException) { null }
              catch (_: IllegalArgumentException) { null }
            if (saved != null && active != null) {
                launch { attachmentPreview(saved.copy(owner = draft.id), 2) }
            }
            completed(saved)
        }
    }

    private data class InlineKey(val paths: ImagePaths, val generation: Int)
    private fun photoCache(mib: Int) = object : LruCache<InlineKey, Bitmap>(mib * 1024 * 1024) {
        override fun sizeOf(key: InlineKey, value: Bitmap) = value.allocationByteCount
    }
    private val inlinePhotos = photoCache(16)
    private val featuredThumbnails = photoCache(2)

    private fun inlineKey(embed: NoteEmbed): InlineKey? {
        val current = state.value
        val draft = current.draft
        val source = active?.paths?.get(embed.owner ?: draft?.id)
            ?: draft?.directory.orEmpty().child("note.md")
        val ref = embed.reference
        val path = if (active == null) ImagePaths("${embed.id}.jpg") else imagePaths(source, ref) ?: return null
        return InlineKey(path, current.imageGeneration)
    }

    internal fun cachedPhoto(embed: NoteEmbed, thumbnail: Boolean = false): Bitmap? {
        val key = inlineKey(embed) ?: return null
        return if (thumbnail) featuredThumbnails.get(key) ?: inlinePhotos.get(key) else inlinePhotos.get(key)
    }

    internal suspend fun attachmentPreview(embed: NoteEmbed, sampleSize: Int): Bitmap? = withContext(Dispatchers.IO) {
        val key = inlineKey(embed) ?: return@withContext null
        val thumbnail = sampleSize == 8
        val full = sampleSize == 1
        imageLocks[Math.floorMod(embed.id.hashCode(), imageLocks.size)].withLock {
            if (!full) {
                if (thumbnail) featuredThumbnails.get(key)?.let { return@withLock it }
                inlinePhotos.get(key)?.let { return@withLock it }
            }
            val file = attachments.resolve("${embed.id}.jpg")
            // Uma outra instalação pode ter criado o anexo depois do último inventário.
            val entry = try { active?.image(key.paths) } catch (_: IOException) { return@withLock null }
            if (active != null && entry == null) return@withLock null
            val target = if (full || entry == null) null else
                diskPhotos.target("$suffix/${entry.uri}/${entry.path}", entry.stamp.modified, entry.stamp.size)
            val bitmap = decodeSlots.withPermit {
                if (active == null) return@withPermit BitmapFactory.decodeFile(file.path,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize })
                if (target != null) diskPhotos.read(target, thumbnail)?.let { return@withPermit it }
                val decoded = try {
                    documentIO {
                        diskPhotos.decode(full) { active.stream(requireNotNull(entry)) }
                    }
                } catch (_: IOException) { null } ?: return@withPermit null
                if (full) return@withPermit decoded
                if (thumbnail) inlinePhotos.put(key, decoded)
                if (target != null && pendingPhotoWrites.tryAcquire()) {
                    viewModelScope.launch(photoWriter) {
                        try { diskPhotos.write(target, decoded) } finally { pendingPhotoWrites.release() }
                    }
                }
                if (thumbnail) decoded.fitPreview(160) else decoded
            }
            if (!full && bitmap != null) {
                if (thumbnail) featuredThumbnails.put(key, bitmap) else inlinePhotos.put(key, bitmap)
            }
            bitmap
        }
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

    fun newPage(folder: UUID? = null): UUID? {
        val current = state.value
        if (current.busy || current.draft != null) return null
        val directory = if (folder == null || active == null) "" else current.library.folders[folder] ?: return null
        val page = Note(createdAt = System.currentTimeMillis(), directory = directory)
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

    fun reload(restore: Boolean = false, refreshTree: Boolean = true) {
        if (scanJob?.isActive == true) return
        scanJob = viewModelScope.launch {
            val edits = mutableMapOf<UUID, NoteHeader?>()
            scanEdits = edits
            state.update { it.copy(busy = true, indexing = true, error = null) }
            var initializing = true
            try {
                if (active != null) {
                    val (physical, reviewCount) = withContext(Dispatchers.IO) {
                        if (refreshTree) active.refresh()
                        if (restore) active.protectExistingAttachments()
                        featuredThumbnails.evictAll()
                        inlinePhotos.evictAll()
                        active.initialLibrary() to active.reviews().size
                    }
                    state.update { it.copy(location = active.label, error = active.identityWarning, reviewCount = reviewCount, storageFailure = false, storageSetup = false,
                        library = physical, selectedFolder = it.selectedFolder?.takeIf(physical.folders::containsKey),
                        restoreOffer = storage.getBoolean("offer", false), imageGeneration = it.imageGeneration + 1,
                        transfer = it.transfer ?: if (storage.getBoolean("import$suffix", false))
                            "Importação interrompida. Confira os arquivos e selecione o ZIP novamente para completar." else null) }
                }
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
                    try { if (active != null) state.value.library else libraryStore.load() } catch (_: IOException) { null }
                }
                if (restore) restoreCheckpoint()
                state.update { it.copy(library = library ?: NoteLibrary(), libraryReadable = library != null, busy = false) }
                initializing = false
                val unreadable = store.reconcile(index, pin, writes, edits) { notes, failures ->
                    warmCursor = null
                    state.update { it.copy(notes = notes, unreadable = failures) }
                }
                if (active == null && restore) {
                    val legacy = state.value.notes.isNotEmpty() || unreadable > 0 || library?.folders?.isNotEmpty() == true
                    state.update { it.copy(legacy = legacy, storageSetup = !legacy || !storage.getBoolean("later", false)) }
                }
                if (active == null && restore && unreadable == 0) writes.withLock { cleanupMissingOrganization() }
                schedulePhotoMaintenance()
            } catch (error: java.nio.file.DirectoryIteratorException) {
                state.update { it.copy(error = "Não foi possível listar as páginas.") }
            } catch (error: IOException) {
                val message = "Não foi possível abrir as páginas. ${error.message.orEmpty()}"
                state.update { it.copy(error = message, storageFailure = active != null, storageMessage = message) }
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
        if ((!pending.hasContent && (pending.revision == null || active == null)) || (saved?.title == pending.title && saved.body == pending.body)) {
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
                if (reconcileOnClose && state.value.draft == null) {
                    reconcileOnClose = false
                    reload()
                }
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
                            library = if (active != null && draft.revision == null) latest.library.move(saved.id,
                                latest.library.folders.entries.firstOrNull { it.value == saved.directory }?.key) else latest.library,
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

    private val importFile = app.cacheDir.resolve("collection$suffix.zip").toPath()
    private var pendingZip: ZipPlan? = null
    @Volatile private var stopTransfer = false

    fun closeOffer() {
        storage.edit().remove("offer").apply()
        state.update { it.copy(restoreOffer = false) }
    }

    fun closeTransfer() {
        if (state.value.transferRunning) {
            stopTransfer = true
            return
        }
        pendingZip = null
        state.update { it.copy(transfer = null, confirmingZip = false) }
        viewModelScope.launch { writes.withLock { withContext(Dispatchers.IO) { importFile.toFile().delete() } } }
    }

    fun importCollection(uri: Uri? = null) {
        val tree = active ?: return
        if (state.value.transferRunning || state.value.draft != null || state.value.storageBusy) return
        val plan = if (uri == null) pendingZip ?: return else null
        stopTransfer = false
        state.update { it.copy(transfer = if (plan == null) "Lendo ZIP…" else "Restaurando arquivos…",
            busy = true, transferRunning = true, confirmingZip = false) }
        viewModelScope.launch {
            var message: String
            var confirm = false
            var imported = 0
            try {
                scanJob?.join()
                message = writes.withLock {
                    withContext(Dispatchers.IO) {
                        fun check() {
                            ensureActive()
                            if (stopTransfer) throw IOException("Operação cancelada.")
                        }
                        fun progress(done: Int, total: Int) {
                            check()
                            if (done % 10 == 0 || done + 1 == total) state.update {
                                it.copy(transfer = (if (plan == null) "Validando" else "Restaurando") + " · ${done + 1} de $total")
                            }
                        }
                        documentIO {
                            tree.refresh()
                            val existing = tree.entries()
                            fun checkSpace(zip: ZipPlan) {
                                if (zip.remainingBytes > 0 &&
                                    android.provider.DocumentsContract.getTreeDocumentId(tree.tree).startsWith("primary:") &&
                                    zip.remainingBytes > importFile.toFile().usableSpace - 32L * 1024 * 1024)
                                    throw IOException("Espaço insuficiente para os arquivos restantes.")
                            }
                            if (plan == null) {
                                app.contentResolver.openInputStream(requireNotNull(uri))?.use { cacheZip(it, importFile, ::check) }
                                    ?: throw IOException("ZIP indisponível.")
                                val inspected = inspectZip(importFile, existing.mapValues { it.value.directory }, ::progress)
                                tree.validateRestore(inspected)
                                checkSpace(inspected)
                                pendingZip = inspected
                                confirm = true
                                val mode = if (existing.isEmpty()) "Restaurar em" else "Integrar em"
                                "$mode ${tree.label}?\n${inspected.notes} notas · ${inspected.folders.size} pastas · ${inspected.images} imagens" +
                                    "\n${inspected.bytes / 1024} KiB descompactados. Faltam ${(inspected.remainingBytes + 1023) / 1024} KiB para gravar." +
                                    (if (inspected.unresolvedImages == 0) "" else
                                        "\nReferências de imagem sem arquivo encontrado: ${inspected.unresolvedImages}.") +
                                    if (inspected.conflicts.isEmpty()) "" else
                                        "\n${inspected.conflicts.size} arquivos idênticos já presentes.\n" +
                                            inspected.conflicts.take(3).joinToString("\n")
                            } else {
                                tree.validateRestore(plan)
                                checkSpace(plan)
                                if (!storage.edit().putBoolean("import$suffix", true).commit())
                                    throw IOException("Falha ao registrar início da importação.")
                                restoreZip(importFile, plan, { folder ->
                                    if (existing[folder]?.directory != true) tree.newFolder(folder)
                                }, { path, raw -> tree.addFile(path, raw); imported++ }, ::progress)
                                tree.refresh()
                                tree.identityWarning?.let { throw IOException(it) }
                                for ((name, hash) in plan.hashes) {
                                    check()
                                    if (tree.lookup(name)?.let { revision(tree.bytes(it)) } != hash)
                                        throw IOException("Falha ao conferir $name.")
                                }
                                if (!storage.edit().remove("import$suffix").commit()) throw IOException("Confira a conclusão da importação.")
                                "$imported arquivos conferidos. ${plan.conflicts.size} arquivos idênticos mantidos."
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                message = e.message.orEmpty() + if (plan == null) " Nenhum arquivo importado."
                    else " Importação incompleta. $imported arquivos gravados. Reabra o ZIP para retomar."
            }
            if (!confirm) {
                pendingZip = null
                withContext(Dispatchers.IO) { importFile.toFile().delete() }
            }
            state.update { it.copy(busy = false, transfer = message, confirmingZip = confirm, transferRunning = false) }
            if (plan != null) reload()
        }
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
                        if (active == null) store.save(input.use { readImportedNote(it, name) })
                        else {
                            val raw = input.use { it.boundedBytes(noteLimit) }
                            val note = Markdown.sharedNote(UUID.randomUUID(), raw.utf8(), System.currentTimeMillis(), "", "")
                            active.save(note.copy(revision = null))
                        }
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
                            writeAtomically(exportFile, active?.let { it.bytes(it.entry(note.id)) } ?: Markdown.encode(source).toByteArray(Charsets.UTF_8))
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
                    val expected = streamRevision(Files.newInputStream(exportFile))
                    val actual = streamRevision(app.contentResolver.openInputStream(uri) ?: throw IOException())
                    if (expected != actual) throw IOException("Exportação incompleta.")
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
