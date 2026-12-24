package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal data class CatalogScan(
    val known: List<NoteHeader>,
    val changed: List<Pair<UUID, FileStamp>>,
    val absent: List<UUID>,
    val unreadable: Int,
)

/** A enumeração deve terminar antes de considerar ausências. Uma falha de stat não confirma exclusão. */
internal fun NoteStore.scan(cached: Map<UUID, IndexRow>, pin: UUID?): CatalogScan {
    tree?.let { storage ->
        val inventory = storage.inventory()
        val known = mutableListOf<NoteHeader>()
        val changed = mutableListOf<Pair<UUID, FileStamp>>()
        for ((id, stamp) in inventory) {
            val row = cached[id]
            if (stamp.modified > 0 && row?.stamp == stamp &&
                row == storage.indexRow(row.header, stamp)) known += row.header else changed += id to stamp
        }
        changed.sortWith(compareByDescending<Pair<UUID, FileStamp>> { it.first == pin }
            .thenByDescending { it.second.updatedAt }.thenBy { it.first })
        return CatalogScan(known.sortedWith(recentOrder), changed, cached.keys.filterNot(inventory::containsKey), 0)
    }
    Files.createDirectories(directory)
    val seen = mutableSetOf<UUID>()
    val known = mutableListOf<NoteHeader>()
    val changed = mutableListOf<Pair<UUID, FileStamp>>()
    var unreadable = 0
    Files.newDirectoryStream(directory, "*.md").use { paths ->
        for (path in paths) {
            try {
                val id = UUID.fromString(path.fileName.toString().removeSuffix(".md"))
                seen += id
                val stamp = stamp(id)
                val indexed = cached[id]
                if (indexed?.stamp == stamp) {
                    known += indexed.header
                } else {
                    changed += id to stamp
                }
            } catch (_: IOException) {
                unreadable++
            } catch (_: IllegalArgumentException) {
                unreadable++
            }
        }
    }
    changed.sortWith(
        compareByDescending<Pair<UUID, FileStamp>> { (id, _) -> id == pin }
            .thenByDescending { (_, stamp) -> stamp.updatedAt }
            .thenBy { (id, _) -> id },
    )
    val confirmedAbsent = cached.keys.filter { id ->
        id !in seen && Files.notExists(directory.resolve("$id.md"))
    }
    return CatalogScan(
        known = known.sortedWith(recentOrder),
        changed = changed,
        absent = confirmedAbsent,
        unreadable = unreadable,
    )
}

private val sourceReads = Semaphore(2)
private val previewDispatcher = Dispatchers.Default.limitedParallelism(2)

internal suspend fun preparePreview(body: String): IndexedPreview =
    withContext(previewDispatcher) { IndexedPreview.from(body) }

internal suspend fun NoteStore.prepare(id: UUID, expected: FileStamp): PreparedRow? = sourceReads.withPermit {
    val note = withContext(Dispatchers.IO) {
        val source = read(id)
        if (stamp(id) == expected) source else null
    } ?: return@withPermit null
    val preview = preparePreview(note.cardBody())
    withContext(previewDispatcher) {
        val row = tree?.indexRow(note.header(), expected) ?: IndexRow(note.header(), expected)
        PreparedRow(row, preview, note.indexText(tree != null))
    }
}

internal fun Note.indexText(shared: Boolean) =
    if (shared) Markdown.sharedBytes(this).toString(Charsets.UTF_8) else Markdown.encode(this)

internal suspend fun NoteStore.search(notes: List<NoteHeader>, scope: NoteSearch, term: String): List<NoteHeader> =
    withContext(Dispatchers.IO) {
        notes.filter { header ->
            currentCoroutineContext().ensureActive()
            when {
                scope != NoteSearch.Body && header.displayTitle.contains(term, ignoreCase = true) -> true
                scope == NoteSearch.Title -> false
                else -> try {
                    body(header.id).contains(term, ignoreCase = true)
                } catch (_: IOException) {
                    false
                }
            }
        }
    }

internal interface CatalogIndex {
    fun catalog(): Map<UUID, IndexRow>
    fun put(entries: List<PreparedRow>): Boolean
    fun remove(id: UUID)
}

/**
 * O ViewModel mantém [edits] na thread principal. O editor registra em [writes] o cabeçalho
 * salvo ou null para exclusão. A reconciliação consulta esse registro antes de publicar
 * cabeçalhos e novamente antes de gravar um lote do índice.
 */
internal suspend fun NoteStore.reconcile(
    index: CatalogIndex,
    pin: UUID?,
    writes: Mutex,
    edits: Map<UUID, NoteHeader?>,
    audit: Boolean = false,
    publish: (List<NoteHeader>, Int) -> Unit,
): Int {
    suspend fun publishSnapshot(headers: Collection<NoteHeader>, unreadable: Int) {
        val ordered = withContext(Dispatchers.Default) { headers.sortedWith(recentOrder) }
        val current = if (edits.isEmpty()) {
            ordered
        } else {
            (ordered.filterNot { it.id in edits } + edits.values.filterNotNull()).sortedWith(recentOrder)
        }
        publish(current, unreadable)
    }

    val cached = withContext(Dispatchers.IO) { index.catalog() }
    val scan = withContext(Dispatchers.IO) {
        if (!audit) scan(cached, pin) else {
            val all = scan(emptyMap(), pin)
            val seen = all.changed.mapTo(hashSetOf()) { it.first }
            all.copy(absent = cached.keys.filterNot(seen::contains))
        }
    }
    val headers = scan.known.associateByTo(mutableMapOf()) { it.id }
    var unreadable = scan.unreadable
    if (headers.isNotEmpty() || scan.changed.isEmpty()) publishSnapshot(headers.values, unreadable)
    var offset = 0
    while (offset < scan.changed.size) {
        val batchSize = if (offset == 0) homePageSize else 96
        var end = offset
        var bytes = 0L
        while (end < scan.changed.size && end - offset < batchSize && bytes < noteLimit) {
            bytes += scan.changed[end++].second.size.coerceAtLeast(0)
        }
        val batch = scan.changed.subList(offset, end).filterNot { it.first in edits }
        val entries = withContext(Dispatchers.IO) {
            batch.mapNotNull { (id, stamp) ->
                try {
                    prepare(id, stamp)
                } catch (_: IOException) {
                    null
                }
            }
        }
        unreadable += batch.size - entries.size
        writes.withLock {
            val entriesWithoutEditorChanges = entries.filterNot { it.row.header.id in edits }
            if (entriesWithoutEditorChanges.isNotEmpty()) {
                withContext(Dispatchers.IO) { index.put(entriesWithoutEditorChanges) }
            }
            for ((row) in entriesWithoutEditorChanges) {
                headers[row.header.id] = row.header
            }
        }
        publishSnapshot(headers.values, unreadable)
        offset = end
    }
    writes.withLock {
        val absent = scan.absent.filterNot { it in edits }
        withContext(Dispatchers.IO) {
            for (id in absent) if (tree != null || Files.notExists(directory.resolve("$id.md"))) index.remove(id)
        }
    }
    if (audit && tree != null) {
        val storage = requireNotNull(tree)
        storage.catalog?.invalidateObservations()
        unreadable += withContext(Dispatchers.IO) {
            var failed = 0
            for (file in storage.entries().values) {
                currentCoroutineContext().ensureActive()
                if (!file.directory && file.path.isImagePath()) {
                    try { storage.auditImage(file) } catch (_: IOException) { failed++ }
                }
            }
            failed
        }
    }
    return unreadable
}
