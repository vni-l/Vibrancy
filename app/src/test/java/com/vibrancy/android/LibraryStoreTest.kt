package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.nio.file.Files
import java.util.UUID

class LibraryStoreTest {
    @Test fun wrappedCollectionExpandsInPlace() {
        val raw = listOf("Vibrancy", "Vibrancy/Attachments", "Vibrancy/A", "Vibrancy/A/B",
            "Vibrancy/A/B/C", "Vibrancy/D").filter(::isLibraryFolder).associateBy { UUID.randomUUID() }
        val shown = raw.mapValues { libraryPath(it.value) }.entries.toList()
        fun branch(path: String) = visibleBranch(shown, raw, raw.values.filter { "Vibrancy/$path".under(it) }.toSet()).map { it.value }
        assertEquals(listOf("A", "D"), branch(""))
        val siblings = listOf("A","A/B","A/B/E","A/C","A/C/F","D").associateBy { UUID.randomUUID() }
        fun visible(vararg open: String) = visibleBranch(siblings.entries.toList(), siblings, open.toSet()).map { it.value }
        assertEquals(siblings.values.toList(), visible("A", "A/B", "A/C"))
        assertEquals(listOf("A","A/B","A/C","A/C/F","D"), visible("A", "A/C"))
        assertEquals(listOf("A","D"), visible("D"))
        assertEquals(listOf("A", "A/B", "D"), branch("A"))
        assertEquals(listOf("A", "A/B", "A/B/C", "D"), branch("A/B"))
    }

    @Test fun libraryHidesOnlyRootAndTechnicalTree() {
        val paths = listOf("", "attachments", "Attachments/import", "A", "A/attachments", "attachments-old")
        assertEquals(listOf("A", "attachments-old"), paths.filter(::isLibraryFolder))
        for (dark in listOf(true, false)) for (tone in BackgroundTone.entries) {
            val selected = tone.scheme(dark).secondaryContainer
            assertEquals(if (dark) BackgroundTone.Sand.day else BackgroundTone.Original.scheme(false).primary, selected)
        }
    }

    @get:Rule val temp = TemporaryFolder()

    @Test fun filingAndRemovingFoldersLeavesMarkdownAndNoteIdsIntact() {
        val directory = temp.root.toPath()
        val notes = NoteStore(directory.resolve("notes"))
        val path = directory.resolve("library.properties")
        val store = LibraryStore(path)
        val note = notes.save(Note(title = "Teste", body = "**conteúdo**"))
        val original = Files.readAllBytes(notes.directory.resolve("${note.id}.md"))
        val family = UUID.randomUUID()
        val school = UUID.randomUUID()

        assertNull(store.load().folderFor(note.id))
        val library = store.load().addFolder(" Família: férias ", family).addFolder("Escola", school)
        store.save(library.move(note.id, family))
        assertEquals("Família: férias", LibraryStore(path).load().folders[family])
        assertEquals(family, store.load().folderFor(note.id))
        store.save(store.load().move(note.id, school))
        assertEquals(school, LibraryStore(path).load().folderFor(note.id))
        store.save(store.load().removeFolder(school))
        assertNull(store.load().folderFor(note.id))
        assertEquals(setOf(family), store.load().folders.keys)
        assertArrayEquals(original, Files.readAllBytes(notes.directory.resolve("${note.id}.md")))
        assertEquals(note.id, notes.list().notes.single().id)
    }

    @Test fun rejectsDuplicatedNamesAndMissingDestinations() {
        val library = NoteLibrary().addFolder("Casa")
        val note = UUID.randomUUID()
        assertThrows(IllegalArgumentException::class.java) { library.addFolder(" casa ") }
        assertThrows(IllegalArgumentException::class.java) { library.move(note, UUID.randomUUID()) }
        val id = library.folders.keys.single()
        assertNull(library.move(note, id).move(note, null).folderFor(note))
        assertNull(NoteLibrary(assignments = mapOf(note to id)).folderFor(note))
    }

    @Test fun unsupportedIndexIsNotSilentlyReset() {
        val path = temp.root.toPath().resolve("library.properties")
        Files.writeString(path, "version=2\n")
        assertThrows(IOException::class.java) { LibraryStore(path).load() }
        assertEquals("version=2\n", Files.readString(path))
    }
}
