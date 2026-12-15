package com.vibrancy.android

import java.util.UUID

internal data class HomeNotes(
    val pages: List<NoteHeader>,
    val featuredId: UUID?,
    val pinnedIsFeatured: Boolean,
)

internal enum class NoteSearch(val label: String) {
    All("Tudo"), Title("Nome da nota"), Body("Conteúdo")
}

internal fun homeNotes(
    all: List<NoteHeader>,
    filtered: List<NoteHeader>,
    pinnedId: UUID?,
    searching: Boolean = false,
    limit: Int = Int.MAX_VALUE,
): HomeNotes {
    val pinCandidates = if (searching) filtered else all
    val pinned = pinnedId?.let { id -> pinCandidates.firstOrNull { it.id == id } }
    if (pinned != null) {
        val remainingPages = filtered.asSequence()
            .filterNot { it.id == pinned.id }
            .take(limit - 1)
            .toList()
        return HomeNotes(
            pages = listOf(pinned) + remainingPages,
            featuredId = pinned.id,
            pinnedIsFeatured = true,
        )
    }
    return HomeNotes(
        pages = filtered.subList(0, minOf(limit, filtered.size)),
        featuredId = all.firstOrNull()?.id,
        pinnedIsFeatured = false,
    )
}
