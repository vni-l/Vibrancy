package com.vibrancy.android

import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecoveryAndImportTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun pendingDraftSurvivesReopenAndKeepsBaseRevision() {
        val path = temp.root.toPath().resolve("pending")
        val note = Note(title = "Rascunho", body = "\nCom espaços\n", revision = "base", createdAt = 1_795_900_000_000L)
        DraftStore(path).write(note)
        val reopened = DraftStore(path)
        assertEquals(note, reopened.read())
        reopened.clear()
        assertNull(DraftStore(path).read())
    }

    @Test fun clearingBothFieldsRemovesThePendingCheckpoint() {
        val path = temp.root.toPath().resolve("pending")
        val note = Note(title = "Rascunho")
        val drafts = DraftStore(path)
        drafts.write(note)
        assertEquals(note, drafts.read())
        drafts.write(note.copy(title = " ", body = "\n\t"))
        assertNull(drafts.read())
    }

    @Test fun recoversCheckpointsWrittenBeforeCreationDates() {
        val path = temp.root.toPath().resolve("pending")
        val note = Note(title = "Legada", body = "Corpo", revision = "base")
        Files.writeString(path, "${note.id}\n${note.revision}\n${Markdown.encode(note)}")
        assertEquals(note, DraftStore(path).read())
    }

    @Test fun importsDesktopMarkdownAndPlainMarkdownWithIndependentIds() {
        val desktop = "# Título\n\ncorpo\n"
        val imported = readImportedNote(desktop.byteInputStream(), "ab129-ff.md")
        assertEquals(desktop, Markdown.encode(imported))
        assertNull(imported.revision)
        val plain = "- Item"
        val untitled = readImportedNote(plain.byteInputStream(), "Lista.md")
        assertEquals("Lista", untitled.title)
        assertEquals(plain, untitled.body)
        assertNotEquals(imported.id, untitled.id)
    }

    @Test fun rejectsMalformedUtf8() {
        assertThrows(IOException::class.java) {
            readImportedNote(ByteArrayInputStream(byteArrayOf(0xFF.toByte())), "arquivo.md")
        }
    }
}
