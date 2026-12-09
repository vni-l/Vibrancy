package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.time.Instant
import java.util.UUID

class NoteStoreTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun emptyNotesAreRejectedAndEitherFieldCanBeSavedOnItsOwn() {
        val directory = temp.root.toPath()
        val store = NoteStore(directory)
        val blank = Note(title = "  ", body = "\n\t")
        assertThrows(java.io.IOException::class.java) { store.save(blank) }
        assertFalse(Files.exists(directory.resolve("${blank.id}.md")))

        val titleOnly = store.save(Note(title = "Só título", body = "\n"))
        val bodyOnly = store.save(Note(body = "Só texto"))
        assertThrows(java.io.IOException::class.java) { store.save(titleOnly.copy(title = "")) }

        val pages = store.list().notes.associateBy { it.id }
        assertEquals("Só título", pages.getValue(titleOnly.id).title)
        assertEquals("", pages.getValue(bodyOnly.id).title)
        assertEquals("Só texto", pages.getValue(bodyOnly.id).body)
    }

    @Test fun savingAnEmptiedDraftRemovesItsStoredNote() {
        val directory = temp.root.toPath()
        val store = NoteStore(directory)
        val saved = requireNotNull(store.saveDraft(Note(title = "Título", body = "Texto")))

        val titleOnly = requireNotNull(store.saveDraft(saved.copy(body = "")))
        assertEquals("Título", store.list().notes.single().title)
        val bodyOnly = requireNotNull(store.saveDraft(titleOnly.copy(title = "", body = "Texto")))
        assertEquals("Texto", store.list().notes.single().body)

        assertNull(store.saveDraft(bodyOnly.copy(title = " ", body = "\n")))
        assertNull(store.saveDraft(Note()))
        assertTrue(store.list().notes.isEmpty())
        assertFalse(Files.exists(directory.resolve(".${saved.id}.created")))
    }

    @Test fun anEmptiedStaleDraftCannotRemoveNewerContent() {
        val directory = temp.root.toPath()
        val store = NoteStore(directory)
        val original = store.save(Note(title = "Original"))
        store.save(original.copy(title = "Alterada"))
        assertThrows(java.io.IOException::class.java) { store.saveDraft(original.copy(title = "")) }
        assertEquals("Alterada", store.list().notes.single().title)
    }

    @Test fun savesAndReopensMarkdownWithoutLosingWhitespace() {
        val directory = temp.root.toPath()
        val original = Note(title = "Ação", body = "\n# Bloco\n\n- café\n")
        val saved = NoteStore(directory).save(original)
        val listing = NoteStore(directory).list()
        assertEquals(0, listing.unreadable)
        assertEquals(original.title, listing.notes.single().title)
        assertEquals(original.body, listing.notes.single().body)
        assertEquals(saved.revision, listing.notes.single().revision)
        assertEquals("# Ação\n\n\n# Bloco\n\n- café\n", Files.readString(directory.resolve("${saved.id}.md")))
    }

    @Test fun updatesExistingPageAndRejectsStaleWrite() {
        val store = NoteStore(temp.root.toPath())
        val first = store.save(Note(title = "Primeira"))
        val updated = store.save(first.copy(title = "Atualizada", body = "Texto"))
        assertThrows(NoteConflict::class.java) { store.save(first.copy(body = "Antigo")) }
        val persisted = store.list().notes.single()
        assertEquals(first.id, persisted.id)
        assertEquals(updated.revision, persisted.revision)
        assertEquals("Texto", persisted.body)
    }

    @Test fun creationDateSurvivesAtomicRewritesAndStaysOutsideMarkdown() {
        val directory = temp.root.toPath()
        val store = NoteStore(directory)
        val created = Instant.parse("2026-11-29T04:00:00Z")
        val first = store.save(Note(title = "Original", createdAt = created.toEpochMilli()))
        store.save(first.copy(body = "Novo corpo"))
        val reopened = NoteStore(directory).list().notes.single()
        assertEquals(created.toEpochMilli(), reopened.createdAt)
        assertEquals(created.toString(), Files.readString(directory.resolve(".${first.id}.created")))
        assertEquals("# Original\n\nNovo corpo", Files.readString(directory.resolve("${first.id}.md")))
        store.delete(reopened)
        assertFalse(Files.exists(directory.resolve(".${first.id}.created")))
    }

    @Test fun legacyNoteKeepsItsFirstKnownDateAfterAnEdit() {
        val directory = temp.root.toPath()
        val id = UUID.randomUUID()
        val path = directory.resolve("$id.md")
        val knownDate = Instant.parse("2024-04-05T10:30:00Z")
        Files.writeString(path, "# Antiga\n\n")
        Files.setLastModifiedTime(path, FileTime.from(knownDate))
        val store = NoteStore(directory)
        val legacy = store.list().notes.single()
        assertEquals(knownDate.toEpochMilli(), legacy.createdAt)
        store.save(legacy.copy(body = "Atualizada"))
        assertEquals(knownDate.toEpochMilli(), store.list().notes.single().createdAt)
    }

    @Test fun deleteRejectsStaleRevisionAndOnlyRemovesTheSelectedNote() {
        val store = NoteStore(temp.root.toPath())
        val earlier = store.save(Note(title = "Versão anterior"))
        val changed = store.save(earlier.copy(title = "Versão atual"))
        val unrelated = store.save(Note(title = "Outra"))
        assertThrows(java.io.IOException::class.java) { store.delete(earlier) }
        assertEquals(setOf(changed, unrelated).map { it.id }.toSet(), store.list().notes.map { it.id }.toSet())
        store.delete(changed)
        store.delete(changed)
        assertEquals(unrelated.id, store.list().notes.single().id)
    }

    @Test fun brokenMarkdownDoesNotHideReadableNotes() {
        val directory = temp.root.toPath()
        val store = NoteStore(directory)
        val saved = store.save(Note(body = "Boa"))
        Files.write(directory.resolve("${UUID.randomUUID()}.md"), byteArrayOf(0xFF.toByte()))
        val listing = store.list()
        assertEquals(1, listing.unreadable)
        assertEquals(saved.id, listing.notes.single().id)
    }

    @Test fun countsUnicodeWordsAndCodePoints() {
        assertEquals(NoteCount(3, 10), NoteCount.of("a\u00a0b\nemoji😀"))
        assertEquals(NoteCount(0, 2), NoteCount.of(" \n"))
    }
}
