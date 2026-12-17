package com.vibrancy.android

import java.io.IOException
import java.io.StringWriter
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.Properties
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

internal class LibraryStore(private val path: Path) {
    fun load(): NoteLibrary {
        val records = Properties()
        try {
            Files.newBufferedReader(path, Charsets.UTF_8).use { records.load(it) }
        } catch (_: NoSuchFileException) {
            return NoteLibrary()
        } catch (error: IllegalArgumentException) {
            throw IOException("Índice da biblioteca inválido.", error)
        }
        if (records.getProperty("version") != "1") throw IOException("Versão da biblioteca incompatível.")

        val folders = mutableMapOf<UUID, String>()
        val assignments = mutableMapOf<UUID, UUID>()
        try {
            for (key in records.stringPropertyNames()) {
                val value = records.getProperty(key)
                when {
                    key == "version" -> Unit
                    key.startsWith("folder.") -> {
                        require(value.isNotBlank())
                        folders[UUID.fromString(key.removePrefix("folder."))] = value
                    }
                    key.startsWith("note.") -> assignments[UUID.fromString(key.removePrefix("note."))] = UUID.fromString(value)
                    else -> throw IllegalArgumentException("Campo desconhecido.")
                }
            }
        } catch (error: IllegalArgumentException) {
            throw IOException("Índice da biblioteca inválido.", error)
        }
        return NoteLibrary(folders, assignments)
    }

    fun save(library: NoteLibrary) {
        val records = Properties()
        records.setProperty("version", "1")
        for ((id, name) in library.folders) records.setProperty("folder.$id", name)
        for ((note, folder) in library.assignments) records.setProperty("note.$note", folder.toString())
        val output = StringWriter()
        records.store(output, null)
        writeAtomically(path, output.toString().toByteArray(Charsets.UTF_8))
    }
}
