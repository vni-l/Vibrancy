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
