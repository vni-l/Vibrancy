package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Test

class PhysicalNotesTest {
    @Test fun draftRoundTrip() {
        val path = java.nio.file.Files.createTempDirectory("draft").resolve("pending")
        val draft = Note(title = "", body = "# Corpo?\r\n", confirmedName = "Antigo.md", revision = "r")
        DraftStore(path).write(draft)
        assertEquals(draft, DraftStore(path).read())
        java.nio.file.Files.writeString(path, "${draft.id}\nr 1\n# Antigo\n\nTexto")
        assertEquals("Texto", DraftStore(path).read()?.body)
    }
    @Test fun legacyHeadingSurvivesEditsAndDrafts() {
        val id = java.util.UUID.randomUUID()
        val body = "Texto\r\n![Imagem](../attachments/foto.png)"
        val raw = "# Viagem antiga\r\n\r\n$body"
        val note = Markdown.physicalNote(id, "$id.md", raw, 1, "rev", "Pasta")
        assertEquals("Viagem antiga", note.title)
        assertEquals(body, note.body)
        assertEquals(raw, Markdown.sharedBytes(note).utf8())
        val drafts = DraftStore(java.nio.file.Files.createTempDirectory("legacy").resolve("draft"))
        drafts.write(note.copy(title = "Passeio", body = "$body!"))
        assertEquals("# Passeio\r\n\r\n$body!", Markdown.sharedBytes(drafts.read()!!).utf8())
        val normal = Markdown.physicalNote(id, "Diário.md", raw, 1, "rev", "")
        assertEquals("Diário", normal.title)
        assertEquals(raw, normal.body)
        assertEquals(body, Markdown.physicalNote(id, "$id.md", body, 1, "rev", "").body)
    }

    @Test fun titles() {
        assertEquals("Avó", physicalTitle(" Avo\u0301 "))
        assertNotEquals("Avó".pathKey(), "Avo".pathKey())
        assertEquals("ideias", physicalTitle(" Ideias ").pathKey())
        for (bad in listOf(" ", "CON.txt", "lpt1", "a?", "..", "x.md", "a\n", "😀".repeat(61)))
            assertThrows(java.io.IOException::class.java) { physicalTitle(bad) }
        assertEquals(240, physicalTitle("😀".repeat(60)).toByteArray().size)
    }
    @Test fun links() {
        val raw = "---\r\nx: [[B]]\r\n---\r\n`[[B]]` [[B#x|nome]] [b](B.md#h)"
        val move = LinkMove(mapOf("A.md" to "A.md", "B.md" to "P/C.md"))
        assertEquals(raw.replace("B#x","P/C.md#x").replace("B.md#h","P/C.md#h"),
            move.rewrite("A.md",raw.toByteArray()).utf8())
    }
    @Test fun body() {
        val note = Note(title="A", confirmedName="A.md", body="---\r\na: b\r\n---\r\n# A\r\nOlá?")
        assertEquals("Olá?", note.cardBody())
        assertEquals(note.body, Markdown.sharedBytes(note).utf8())
    }
}
