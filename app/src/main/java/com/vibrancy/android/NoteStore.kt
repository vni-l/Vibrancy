package com.vibrancy.android

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.UUID

data class NoteListing(val notes: List<Note>, val unreadable: Int)

class NoteConflict : IOException("O arquivo foi alterado fora do editor. Você pode salvar esta edição como uma nova nota.")

/**
 * Persiste cada nota em um Markdown identificado por UUID.
 * O chamador serializa as escritas. A revisão detecta mudanças anteriores à substituição.
 */
class NoteStore(val directory: Path) {
    internal var tree: TreeStorage? = null

    fun list(): NoteListing {
        tree?.let { storage ->
            storage.refresh()
            var failures = 0
            val all = storage.inventory().keys.mapNotNull {
                try { read(it) } catch (_: IOException) { failures++; null }
            }
            return NoteListing(all, failures)
        }
        Files.createDirectories(directory)
        val notes = mutableListOf<Note>()
        var unreadable = 0
        Files.newDirectoryStream(directory, "*.md").use { paths ->
            for (path in paths) {
                try {
                    val id = UUID.fromString(path.fileName.toString().removeSuffix(".md"))
                    notes += read(id, path)
                } catch (_: IOException) {
                    unreadable++
                } catch (_: IllegalArgumentException) {
                    unreadable++
                }
            }
        }
        return NoteListing(notes.sortedWith(compareByDescending<Note> { it.updatedAt }.thenBy { it.id }), unreadable)
    }

    fun read(id: UUID): Note = tree?.read(id) ?: read(id, directory.resolve("$id.md"))

    internal fun body(id: UUID): String {
        tree?.let { return it.read(id).body }
        val bytes = Files.readAllBytes(directory.resolve("$id.md"))
        return Markdown.body(Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString())
    }

    private fun read(id: UUID, path: Path): Note {
        val bytes = Files.readAllBytes(path)
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
        val updatedAt = Files.getLastModifiedTime(path).toMillis()
        return Markdown.decode(id, text, updatedAt, revision(bytes))
            .copy(createdAt = readCreationDate(id) ?: updatedAt)
    }

    fun save(note: Note): Note {
        if (!note.hasContent) throw IOException("A nota está vazia.")
        tree?.let { return it.save(note) }
        Files.createDirectories(directory)
        val path = directory.resolve("${note.id}.md")
        val bytes = Markdown.encode(note).toByteArray(Charsets.UTF_8)
        val now = System.currentTimeMillis()
        var createdAt = now
        writeAtomically(path, bytes) {
            val current = try {
                revision(Files.readAllBytes(path))
            } catch (_: NoSuchFileException) {
                null
            }
            if (current != note.revision) throw NoteConflict()
            val recorded = readCreationDate(note.id)
            createdAt = recorded ?: note.createdAt ?: if (current == null) now else Files.getLastModifiedTime(path).toMillis()
            if (recorded == null) {
                val timestamp = Instant.ofEpochMilli(createdAt).toString()
                writeAtomically(creationPath(note.id), timestamp.toByteArray(Charsets.UTF_8))
            }
        }
        return note.copy(updatedAt = now, revision = revision(bytes), createdAt = createdAt)
    }

    internal fun saveDraft(note: Note): Note? {
        if (note.revision != null) tree?.let { return it.save(note) }
        if (note.hasContent) return save(note)
        if (note.revision != null) delete(note)
        return null
    }

    fun delete(note: Note) {
        tree?.let { return it.delete(note) }
        val path = directory.resolve("${note.id}.md")
        val bytes = try {
            Files.readAllBytes(path)
        } catch (_: NoSuchFileException) {
            return
        }
        if (revision(bytes) != note.revision) {
            throw IOException("O arquivo mudou. Atualize a lista antes de apagar a nota.")
        }
        Files.deleteIfExists(path)
        try {
            Files.deleteIfExists(creationPath(note.id))
        } catch (_: IOException) {
            // The Markdown was already removed. A leftover date is ignored when listing pages.
        }
    }

    private fun creationPath(id: UUID): Path = directory.resolve(".$id.created")

    private fun readCreationDate(id: UUID): Long? = try {
        val bytes = Files.readAllBytes(creationPath(id))
        Instant.parse(bytes.toString(Charsets.UTF_8)).toEpochMilli()
    } catch (_: IOException) {
        null
    } catch (_: DateTimeParseException) {
        null
    } catch (_: ArithmeticException) {
        null
    }

}

internal fun revision(bytes: ByteArray) = hexDigest(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun streamRevision(stream: java.io.InputStream): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(65536)
    stream.use {
        while (true) {
            val count = it.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    return hexDigest(digest.digest())
}

private fun hexDigest(digest: ByteArray): String {
    val digits = "0123456789abcdef"
    return buildString(digest.size * 2) {
        for (byte in digest) {
            val value = byte.toInt() and 255
            append(digits[value ushr 4])
            append(digits[value and 15])
        }
    }
}

internal fun writeAtomically(path: Path, bytes: ByteArray, beforeReplace: () -> Unit = {}) {
    replaceAtomically(path, beforeReplace) { temporary ->
        Files.write(temporary, bytes)
    }
}

/**
 * O temporário fica no mesmo diretório para permitir a troca atômica após sincronizar seus bytes.
 * A checagem de revisão ocorre imediatamente antes da troca. Não há bloqueio entre processos.
 */
internal fun replaceAtomically(
    path: Path,
    beforeReplace: () -> Unit = {},
    write: (Path) -> Unit,
) {
    Files.createDirectories(path.parent)
    val temporary = Files.createTempFile(path.parent, ".saving-", ".tmp")
    try {
        write(temporary)
        java.nio.channels.FileChannel.open(temporary, java.nio.file.StandardOpenOption.WRITE).use {
            it.force(true)
        }
        beforeReplace()
        Files.move(temporary, path, ATOMIC_MOVE, REPLACE_EXISTING)
    } finally {
        Files.deleteIfExists(temporary)
    }
}
