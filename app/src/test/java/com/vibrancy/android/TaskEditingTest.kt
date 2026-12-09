package com.vibrancy.android

import org.junit.Assert.*
import org.junit.Test

class TaskEditingTest {
    @Test fun insertsEmptyTaskBetweenParagraphsAndPlacesCursorInItsText() {
        val edit = requireNotNull(insertTask("Antes /Depois", 6))
        assertEquals("Antes \n- [ ] \nDepois", edit.text)
        val task = requireNotNull(editorSections(edit.text)[0].task)
        assertEquals(task.textStart, edit.cursor)
        assertEquals(task.textStart, task.textEnd)
        assertFalse(task.checked)
        val checked = edit.text.replaceRange(task.checkOffset, task.checkOffset + 1, "x")
        assertTrue(requireNotNull(editorSections(checked)[0].task).checked)
        assertEquals("Antes \nDepois", noteExcerpt(checked, 80))
    }

    @Test fun homeUsesOnlyTheThreeLatestNonEmptyPendingTasks() {
        val body = """
            Título
            - [ ] antiga
            - [ ] a
            - [x] concluída
            - [ ] b
            - [X] também concluída
            - [ ] c
        """.trimIndent() + "\n- [ ] "
        assertEquals(listOf("c", "b", "a"), latestPendingTasks(body))
        assertEquals("Título", noteExcerpt(body, 80))
    }
}
