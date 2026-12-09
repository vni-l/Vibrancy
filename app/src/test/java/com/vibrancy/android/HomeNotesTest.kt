package com.vibrancy.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class HomeNotesTest {
    @Test fun pinnedNoteReplacesTheAutomaticHighlightWithoutDuplicatingIt() {
        val recent = Note(title = "Recente")
        val pinned = Note(title = "Fixada")
        val all = listOf(recent, pinned)
        val home = homeNotes(all, all, pinned.id)
        assertEquals(listOf(pinned, recent), home.pages)
        assertEquals(pinned.id, home.featuredId)
        assertTrue(home.pinnedIsFeatured)
    }

    @Test fun editingAnotherNoteDoesNotDisplaceThePinAndSearchKeepsItOnTop() {
        val pinned = Note(title = "Fixada")
        val edited = Note(title = "Editada")
        val all = listOf(edited, pinned)
        assertEquals(listOf(pinned, edited), homeNotes(all, listOf(edited), pinned.id).pages)
        assertEquals(listOf(pinned), homeNotes(all, emptyList(), pinned.id).pages)
    }

    @Test fun searchScopesRespectTitleAndBodyAndExcludeANonMatchingPin() {
        val pinned = Note(title = "Ideias", body = "Agenda de hoje")
        val other = Note(title = "Agenda", body = "Ideias para amanhã")
        val all = listOf(pinned, other)
        assertEquals(listOf(other), all.filter { NoteSearch.Title.matches(it, "AGENDA") })
        assertEquals(listOf(pinned), all.filter { NoteSearch.Body.matches(it, "AGENDA") })
        assertEquals(all, all.filter { NoteSearch.All.matches(it, "AGENDA") })
        assertEquals(listOf(other), homeNotes(all, listOf(other), pinned.id, searching = true).pages)
    }

    @Test fun clearingOrLosingThePinRestoresTheRecentHighlight() {
        val recent = Note(title = "Recente")
        val all = listOf(recent)
        for (pin in listOf(null, UUID.randomUUID())) {
            val home = homeNotes(all, all, pin)
            assertEquals(all, home.pages)
            assertEquals(recent.id, home.featuredId)
            assertFalse(home.pinnedIsFeatured)
        }
    }
}
