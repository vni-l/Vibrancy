package com.vibrancy.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class HomeNotesTest {
    private fun head(title: String) = Note(title = title, revision = "1").header()

    @Test fun pinnedNoteReplacesTheAutomaticHighlightWithoutDuplicatingIt() {
        val recent = head("Recente")
        val pinned = head("Fixada")
        val all = listOf(recent, pinned)
        val home = homeNotes(all, all, pinned.id)
        assertEquals(listOf(pinned, recent), home.pages)
        assertEquals(pinned.id, home.featuredId)
        assertTrue(home.pinnedIsFeatured)
    }

    @Test fun editingAnotherNoteDoesNotDisplaceThePinAndSearchKeepsItOnTop() {
        val pinned = head("Fixada")
        val edited = head("Editada")
        val all = listOf(edited, pinned)
        assertEquals(listOf(pinned, edited), homeNotes(all, listOf(edited), pinned.id).pages)
        assertEquals(listOf(pinned), homeNotes(all, emptyList(), pinned.id).pages)
    }

    @Test fun searchScopesRespectTitleAndBodyAndExcludeANonMatchingPin() {
        val pinned = head("Ideias")
        val other = head("Agenda")
        assertEquals(listOf(other), homeNotes(listOf(pinned, other), listOf(other), pinned.id, searching = true).pages)
    }

    @Test fun clearingOrLosingThePinRestoresTheRecentHighlight() {
        val recent = head("Recente")
        val all = listOf(recent)
        for (pin in listOf(null, UUID.randomUUID())) {
            val home = homeNotes(all, all, pin)
            assertEquals(all, home.pages)
            assertEquals(recent.id, home.featuredId)
            assertFalse(home.pinnedIsFeatured)
        }
    }
}
