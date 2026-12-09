package com.vibrancy.android

import java.util.UUID

internal data class HomeNotes(val pages: List<Note>, val featuredId: UUID?, val pinnedIsFeatured: Boolean)

internal enum class NoteSearch(val label: String) {
    All("Tudo"), Title("Nome da nota"), Body("Conteúdo");

    fun matches(note: Note, term: String): Boolean = when (this) {
        All -> Title.matches(note, term) || Body.matches(note, term)
        Title -> note.displayTitle.contains(term, ignoreCase = true)
        Body -> note.body.contains(term, ignoreCase = true)
    }
}

internal fun homeNotes(
    all: List<Note>,
    filtered: List<Note>,
    pinnedId: UUID?,
    searching: Boolean = false,
): HomeNotes {
    val pinned = pinnedId?.let { id -> (if (searching) filtered else all).firstOrNull { it.id == id } }
    if (pinned != null) {
        return HomeNotes(
            pages = listOf(pinned) + filtered.filterNot { it.id == pinned.id },
            featuredId = pinned.id,
            pinnedIsFeatured = true,
        )
    }
    return HomeNotes(filtered, all.firstOrNull()?.id, pinnedIsFeatured = false)
}
