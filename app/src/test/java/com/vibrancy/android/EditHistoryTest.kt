package com.vibrancy.android

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.*
import org.junit.Test
import org.junit.Rule
import org.junit.rules.TemporaryFolder

class EditHistoryTest {
    @get:Rule val temp = TemporaryFolder()
    private fun text(body: String) = NoteEdit("", body)

    @Test fun wordsAndNewlinesEndUndoGroups() {
        val history = EditHistory()
        var current = text("")
        var time = 0L
        for (letter in "um dois\nfim") {
            val next = text(current.body + letter)
            history.record(current, next, time++)
            current = next
        }
        for (expected in listOf("um dois\n", "um dois", "um ", "")) {
            current = requireNotNull(history.undo(current))
            assertEquals(text(expected), current)
        }
        assertFalse(history.canUndo)
    }

    @Test fun horizontalSpacesDoNotOccupyUndoSlots() {
        val history = EditHistory()
        var current = text("")
        for ((index, char) in "um    dois".withIndex()) {
            val next = text(current.body + char)
            history.record(current, next, index.toLong())
            current = next
        }
        assertEquals(text("um    "), history.undo(current))
        assertEquals(text(""), history.undo(text("um    ")))
        assertFalse(history.canUndo)
        assertEquals(text("um    "), history.redo(text(""))?.text)
        assertEquals(current, history.redo(text("um    "))?.text)
    }

    @Test fun deletingSeparatingSpaceDoesNotCreateItsOwnUndoStep() {
        val history = EditHistory()
        var current = text("um dois")
        repeat(current.body.length) { index ->
            val next = text(current.body.dropLast(1))
            history.record(current, next, index.toLong())
            current = next
        }
        assertEquals(text("um"), history.undo(current))
        assertEquals(text("um dois"), history.undo(text("um")))
        assertFalse(history.canUndo)
    }

    @Test fun editingOnlyHorizontalWhitespaceDoesNotEnableUndo() {
        val history = EditHistory()
        val before = text("um dois")
        val after = text("um\t  dois")
        history.record(before, after, 0)
        history.record(after, before, 1)
        assertFalse(history.canUndo)
    }

    @Test fun continuousTypingAndDeletionAreSeparateUndoActions() {
        val history = EditHistory()
        history.record(text(""), text("a"), 10)
        history.record(text("a"), text("ab"), 20)
        history.record(text("ab"), text("abc"), 30)
        history.record(text("abc"), text("ab"), 40)
        history.record(text("ab"), text("a"), 50)
        assertEquals(text("abc"), history.undo(text("a")))
        assertEquals(text(""), history.undo(text("abc")))
        assertNull(history.undo(text("")))
        assertEquals(text("abc"), history.redo(text(""))?.text)
        assertEquals(text("a"), history.redo(text("abc"))?.text)
    }

    @Test fun redoRestoresCaretAfterGroupedTypingAndBeforeExistingSuffix() {
        val history = EditHistory()
        val before = text("Início  fim")
        val a = text("Início c fim")
        val b = text("Início ca fim")
        val after = text("Início casa fim")
        history.record(before, a, 0, EditCaret(false, 8))
        history.record(a, b, 20, EditCaret(false, 9))
        history.record(b, after, 40, EditCaret(false, 11))

        val removed = requireNotNull(history.undo(after))
        assertEquals(before, removed)
        val restored = requireNotNull(history.redo(removed))
        val editor = reconcileEditorValue(
            TextFieldValue(removed.body, TextRange(7)),
            restored.text.body,
            restored.caret?.offset,
        )
        assertEquals(after.body, editor.text)
        assertEquals(11, editor.selection.end)
        assertEquals(" fim", editor.text.substring(editor.selection.end))
        assertEquals(before, history.undo(after))
        assertEquals(restored, history.redo(before))
    }

    @Test fun redoRetainsExactCaretForRepeatedLettersAndSeparateFields() {
        val history = EditHistory()
        val before = NoteEdit("Nota", "aaaa")
        val withRepeat = before.copy(body = "aaaaa")
        val withTitle = withRepeat.copy(title = "Nova Nota")
        val bodyCaret = EditCaret(false, 2)
        val titleCaret = EditCaret(true, 5)
        history.record(before, withRepeat, 0, bodyCaret)
        history.record(withRepeat, withTitle, 10, titleCaret)

        assertEquals(withRepeat, history.undo(withTitle))
        assertEquals(before, history.undo(withRepeat))
        assertEquals(NoteRedo(withRepeat, bodyCaret), history.redo(before))
        assertEquals(NoteRedo(withTitle, titleCaret), history.redo(withRepeat))
    }

    @Test fun redoIncludesTrailingSpaceWithoutAnExtraCaretStep() {
        val history = EditHistory()
        history.record(text(""), text("ola"), 0, EditCaret(false, 3))
        history.record(text("ola"), text("ola "), 10, EditCaret(false, 4))
        history.record(text("ola "), text("ola  "), 20, EditCaret(false, 5))
        assertEquals(text(""), history.undo(text("ola  ")))
        assertFalse(history.canUndo)
        assertEquals(NoteRedo(text("ola  "), EditCaret(false, 5)), history.redo(text("")))
    }

    @Test fun retainsFiveActionsAndNewEditsInvalidateRedo() {
        val history = EditHistory()
        var now = text("")
        repeat(7) { i ->
            val next = text("alteração $i")
            history.record(now, next, i * 1000L)
            now = next
        }
        repeat(5) { now = requireNotNull(history.undo(now)) }
        assertEquals(text("alteração 1"), now)
        assertFalse(history.canUndo)
        history.record(now, text("outra edição"), 9000)
        assertFalse(history.canRedo)
        assertEquals(now, history.undo(text("outra edição")))
        history.clear()
        assertFalse(history.canUndo)
        assertFalse(history.canRedo)
    }

    @Test fun pausesAndNonAdjacentTypingStartNewGroups() {
        val history = EditHistory()
        history.record(text("abc"), text("abcd"), 0)
        history.record(text("abcd"), text("Xabcd"), 10)
        history.record(text("Xabcd"), text("XabcdY"), 1000)
        assertEquals(text("Xabcd"), history.undo(text("XabcdY")))
        assertEquals(text("abcd"), history.undo(text("Xabcd")))
        assertEquals(text("abc"), history.undo(text("abcd")))
    }

    @Test fun titleFormattingAndAttachmentsCanBeRestoredWithTheirExactBytes() {
        val history = EditHistory()
        val a = NoteEdit("Título", "Texto")
        val b = a.copy(title = "Outro")
        val c = b.copy(body = "**Texto**")
        val d = c.copy(body = c.body + "\n![Imagem](attachments/00000000-0000-0000-0000-000000000001.jpg)\n")
        history.record(a, b, 0)
        history.record(b, c, 10)
        history.record(c, d, 20)
        assertEquals(c, history.undo(d))
        assertEquals(b, history.undo(c))
        assertEquals(a, history.undo(b))
        assertEquals(b, history.redo(a)?.text)
        assertEquals(c, history.redo(b)?.text)
        assertEquals(d, history.redo(c)?.text)
    }

    @Test fun restoringAnEmptiedSavedPageUsesTheCurrentDiskRevision() {
        val store = NoteStore(temp.root.toPath())
        val history = EditHistory()
        val first = store.save(Note(title = "Nota", body = "conteúdo"))
        history.record(NoteEdit.of(first), NoteEdit("", ""), 0)
        assertNull(store.saveDraft(first.copy(title = "", body = "")))
        val restored = requireNotNull(history.undo(NoteEdit("", "")))
        val saved = store.save(first.copy(title = restored.title, body = restored.body, revision = null))
        assertEquals(first.id, saved.id)
        assertEquals(first.body, store.list().notes.single().body)
    }

    @Test fun largeRepeatedDeletionIsOneRecoverableAction() {
        val history = EditHistory()
        val initial = "Escrita 🌿 com acentos.\n".repeat(5000)
        assertTrue(initial.length > 100_000)
        var current = initial
        repeat(1200) { i ->
            val next = current.dropLast(1)
            history.record(text(current), text(next), i * 2L)
            current = next
        }
        val restored = requireNotNull(history.undo(text(current)))
        assertTrue(restored.body.length > current.length)
        assertTrue(restored.body.startsWith(current))
        assertEquals(text(current), history.redo(restored)?.text)
    }
}
