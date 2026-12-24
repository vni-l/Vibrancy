package com.vibrancy.android

import java.util.UUID

// O prefixo da coleção pertence ao caminho físico, não ao rótulo.
internal fun libraryPath(path: String): String =
    if (path.substringBefore('/').equals("Vibrancy", true)) path.substringAfter('/', "") else path

internal fun isLibraryFolder(path: String) =
    libraryPath(path).isNotEmpty() && path.split('/').none { it.equals("attachments", true) }

internal fun visibleBranch(folders: List<Map.Entry<UUID, String>>,
                           physical: Map<UUID, String>, open: Set<String>): List<Map.Entry<UUID, String>> {
    val children = folders.groupBy { if ('/' in it.value) physical.getValue(it.key).parentDir() else "" }
    return buildList {
        fun appendFolder(entry: Map.Entry<UUID, String>) {
            add(entry)
            val path = physical.getValue(entry.key)
            if (path in open) children[path].orEmpty().forEach(::appendFolder)
        }
        children[""].orEmpty().forEach(::appendFolder)
    }
}

/** Pastas referenciam IDs de notas. Mover uma nota não renomeia seu Markdown. */
data class NoteLibrary(
    val folders: Map<UUID, String> = emptyMap(),
    val assignments: Map<UUID, UUID> = emptyMap(),
) {
    internal fun folderFor(note: UUID): UUID? = assignments[note]?.takeIf(folders::containsKey)

    internal fun addFolder(name: String, id: UUID = UUID.randomUUID()): NoteLibrary {
        val label = name.trim()
        require(label.isNotEmpty() && label.length <= 60) { "Digite um nome de até 60 caracteres." }
        require(folders.values.none { it.equals(label, ignoreCase = true) }) { "Esse nome já está em uso." }
        return copy(folders = folders + (id to label))
    }

    internal fun move(note: UUID, destination: UUID?): NoteLibrary {
        require(destination == null || destination in folders) { "Essa pasta não está disponível." }
        return copy(assignments = if (destination == null) assignments - note else assignments + (note to destination))
    }

    internal fun removeFolder(id: UUID): NoteLibrary =
        copy(folders = folders - id, assignments = assignments.filterValues { it != id })
}
