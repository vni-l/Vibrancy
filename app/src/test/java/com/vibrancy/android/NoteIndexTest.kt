package com.vibrancy.android

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.util.UUID

class NoteIndexTest {
    @get:Rule val temp = TemporaryFolder()
    private val store get() = NoteStore(temp.root.toPath().resolve("notes"))

    @Test fun serializedStylesMatchExistingCardsAcrossThemesAndBoundaries() {
        val image = UUID.randomUUID()
        val link = UUID.randomUUID()
        val bodies = listOf("", "# Cabeçalho\n> **citação** e _itálico_\n- lista",
            "![Imagem](attachments/$image.jpg)\n- [ ] revisar\n[Nota vinculada]($link.md)\n<u>texto</u>",
            "a".repeat(159) + "😀 texto", "~~" + "ação 🌿 ".repeat(2000) + "~~",
            "x\n".repeat(400) + "- [ ] feita depois\n- [x] ok", "  \r\n\n**fim**\r\n",
            "**a** ".repeat(160) + "\n" + "`código`")
        for (body in bodies) {
            val preview = IndexedPreview.decode(IndexedPreview.from(body).encode())
            for (theme in listOf(lightColorScheme(), darkColorScheme())) {
                assertEquals(renderMarkdownExcerpt(body, 160, true, theme), preview.compact.render(theme))
                assertEquals(renderMarkdownExcerpt(body, 640, false, theme), preview.expanded.render(theme))
                assertEquals(renderMarkdownExcerpt(body, 240, false, theme), preview.linked.render(theme))
                assertEquals(featuredPhotoSummary(body), preview.photos)
                assertEquals(latestPendingTasks(body), preview.tasks)
            }
        }
    }

    @Test fun boundedPayloadRejectsTruncationAndRetainsOnlyDisplayedTaskText() {
        val preview = IndexedPreview.from("**" + "a".repeat(120000) + "**\n- [ ] " + "b".repeat(200000))
        val bytes = preview.encode()
        assertTrue(bytes.size < 4000)
        assertEquals(1024, preview.tasks.single().length)
        assertThrows(IOException::class.java) { IndexedPreview.decode(bytes.copyOf(bytes.size - 1)) }
    }

    @Test fun reconciliationUsesFileAndSidecarMetadataAndNeverCleansUnreadableSources() = runBlocking {
        val store = store
        val original = store.save(Note(title = "Igual", body = "palavras"))
        val older = store.save(Note(title = "Igual", body = "segunda"))
        val initial = store.scan(emptyMap(), older.id)
        assertEquals(older.id, initial.changed.first().first)
        val rows = initial.changed.associate { (id, stamp) -> id to store.prepare(id, stamp)!!.row }
        val warm = store.scan(rows, null)
        assertEquals(2, warm.known.size)
        assertTrue(warm.changed.isEmpty())
        Files.setLastModifiedTime(store.directory.resolve(".${older.id}.created"), FileTime.fromMillis(42))
        assertEquals(listOf(older.id), store.scan(rows, null).changed.map { it.first })
        Files.write(store.directory.resolve("${older.id}.md"), byteArrayOf(-1))
        assertThrows(IOException::class.java) { store.read(older.id) }
        assertTrue(store.scan(rows, null).absent.isEmpty())
        store.delete(original)
        assertEquals(listOf(original.id), store.scan(rows, null).absent)
    }

    @Test fun staleSnapshotCannotPrepareAnEditedOrRemovedSource() = runBlocking {
        val store = store
        val first = store.save(Note(body = "original"))
        val stamp = store.stamp(first.id)
        val renamed = store.save(first.copy(body = "texto diferente", title = "Novo título"))
        assertNull(store.prepare(first.id, stamp))
        assertEquals(renamed.revision, store.prepare(first.id, store.stamp(first.id))!!.row.header.revision)
        store.delete(renamed)
        assertThrows(IOException::class.java) { runBlocking { store.prepare(first.id, stamp) } }
        Unit
    }

    @Test fun fullSearchReachesPastBothTheFirstPageAndTheIndexedExcerpt() = runBlocking {
        val store = store
        val headers = (1..35).map {
            val note = Note(title = if (it == 35) "Marcador" else "Igual",
                body = if (it == 24) "a".repeat(9000) + " marcador" else "outra")
            store.save(note).header()
        }
        assertEquals(listOf(headers[23]), store.search(headers, NoteSearch.Body, "MARCADOR"))
        assertEquals(listOf(headers.last()), store.search(headers, NoteSearch.Title, "marcador"))
        assertEquals(listOf(headers[23], headers.last()), store.search(headers, NoteSearch.All, "Marcador"))
    }

    @Test fun pagedPrefixHonorsAnOldPinWhileAnEditMovesAcrossTheBoundary() {
        var notes = (35 downTo 1).map { Note(title = "Igual", revision = "r", updatedAt = it.toLong()).header() }
        val pin = notes.last().id
        fun page(limit: Int) = homeNotes(notes, notes, pin, limit = limit).pages.map { it.id }
        assertEquals(pin, page(15).first())
        val changed = notes[20].copy(updatedAt = 50)
        notes = notes.withHeader(changed).filterNot { it.id == notes[4].id }
        assertEquals(changed.id, page(15)[1])
        assertEquals(page(15), page(30).take(15))
        assertEquals(notes.size, page(45).distinct().size)
        assertEquals(notes.map { it.id }.toSet(), page(45).toSet())
    }
    @Test fun failedIndexWriteLeavesConfirmedMarkdownAvailableAndRetriesNextScan() = runBlocking {
        val store = store
        val source = store.save(Note(title = "Persistida", body = "íntegra"))
        val cache = TestIndex().apply { writable = false }
        var published = emptyList<NoteHeader>()
        suspend fun scan() = store.reconcile(cache, null, kotlinx.coroutines.sync.Mutex(), emptyMap()) { notes, _ ->
            published = notes
        }
        assertEquals(0, scan())
        assertEquals(source.revision, published.single().revision)
        assertTrue(cache.rows.isEmpty())
        assertEquals(source.body, store.read(source.id).body)
        cache.writable = true
        scan()
        assertEquals(source.revision, cache.rows.getValue(source.id).row.header.revision)
        cache.writes = 0
        scan()
        assertEquals(0, cache.writes)
    }

    @Test fun confirmedEditsAndDeletionsWinOverAnOlderScan() = runBlocking {
        val store = store
        val saved = (1..50).map { store.save(Note(title = "Igual", body = "nota $it")) }
        val cache = TestIndex()
        val edits = mutableMapOf<UUID, NoteHeader?>()
        var published = emptyList<NoteHeader>()
        val renamed = saved[0]
        val deleted = saved[1]
        store.reconcile(cache, null, kotlinx.coroutines.sync.Mutex(), edits) { notes, _ ->
            published = notes
            if (edits.isEmpty()) {
                store.delete(deleted)
                cache.remove(deleted.id)
                edits[deleted.id] = null
                val updated = store.save(renamed.copy(title = "Revisada"))
                edits[updated.id] = updated.header()
            }
        }
        assertEquals(49, published.size)
        assertFalse(published.any { it.id == deleted.id })
        assertEquals("Revisada", published.single { it.id == renamed.id }.title)
        assertFalse(cache.rows.containsKey(deleted.id))
    }

    @Test fun spaceRebuildsIndexInFreshDirectory() = runBlocking {
        val root = temp.root.toPath()
        val store = NoteStore(root.resolve("source"))
        val note = store.save(Note(title = "Ação", body = "Teste"))
        val archive = root.resolve("renamed.zip")
        prepareArchive(archive, store, root.resolve("attachments"), "test", CollectionFormat.Space)
        val plan = inspectZip(archive, emptyMap()) { _, _ -> }
        val target = NoteStore(Files.createDirectory(root.resolve("target")))
        restoreZip(archive, plan, {}, { name, raw -> Files.write(target.directory.resolve(name), raw) }) { _, _ -> }
        val cache = TestIndex()
        target.reconcile(cache, null, kotlinx.coroutines.sync.Mutex(), emptyMap()) { _, _ -> }
        assertEquals("Ação", cache.catalog().getValue(note.id).header.title)
        assertEquals(note.revision, target.read(note.id).revision)
    }

    private class TestIndex : CatalogIndex {
        val rows = mutableMapOf<UUID, PreparedRow>()
        var writable = true
        var writes = 0

        override fun catalog() = rows.mapValues { it.value.row }
        override fun put(entries: List<PreparedRow>): Boolean {
            if (!writable) return false
            for (entry in entries) rows[entry.row.header.id] = entry
            writes += entries.size
            return true
        }
        override fun remove(id: UUID) { rows.remove(id) }
    }

}
