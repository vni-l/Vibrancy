package com.vibrancy.android

import java.util.UUID

/** Informações da lista. Somente Note pode ser entregue à persistência do editor. */
data class NoteHeader @JvmOverloads constructor(
    val id: UUID,
    val title: String,
    val updatedAt: Long,
    val createdAt: Long?,
    val revision: String,
    val directory: String = "",
) {
    val displayTitle get() = title.trim().ifEmpty { "Sem título" }
}

internal fun Note.header() = NoteHeader(id, title, updatedAt, createdAt, requireNotNull(revision), directory)

internal val recentOrder = compareByDescending<NoteHeader> { it.updatedAt }.thenBy { it.id }
internal const val homePageSize = 15
internal const val prefetchDistance = 5

internal fun List<NoteHeader>.withHeader(header: NoteHeader): List<NoteHeader> {
    val result = filterNotTo(ArrayList(size + 1)) { it.id == header.id }
    val position = result.binarySearch(header, recentOrder)
    result.add(if (position < 0) -position - 1 else position, header)
    return result
}
