package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.UUID

internal class DraftStore(private val path: Path) {
    // Access is serialized by NotesViewModel.writes. Cache only successful durable writes.
    private var protectedNote: Note? = null

    fun write(note: Note) {
        if (!note.hasContent && note.revision == null) {
            clear()
            return
        }
        if (protectedNote == note) return
        val metadata = "${note.revision.orEmpty()} ${note.createdAt?.toString().orEmpty()}"
        fun encode(value: String) = java.util.Base64.getEncoder().encodeToString(value.toByteArray())
        val layout = encode(note.directory) + ":" + (note.headingBreak?.let(::encode) ?: "-")
        val content = "${note.id}\n$metadata $layout\n${Markdown.encode(note)}"
        writeAtomically(path, content.toByteArray(Charsets.UTF_8))
        protectedNote = note
    }

    // O novo ID é protegido no checkpoint antes de salvar a cópia de um conflito.
    fun fork(note: Note): Note {
        require(note.hasContent)
        val copy = note.copy(id = UUID.randomUUID(), revision = null, updatedAt = 0, createdAt = System.currentTimeMillis())
        write(copy)
        return copy
    }

    fun read(): Note? {
        val content = try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(Files.readAllBytes(path))).toString()
        } catch (_: NoSuchFileException) {
            return null
        }
        val fields = content.split('\n', limit = 3)
        if (fields.size != 3) throw IOException("Rascunho inválido.")
        val id = try {
            UUID.fromString(fields[0])
        } catch (error: IllegalArgumentException) {
            throw IOException("Identificador do rascunho inválido.", error)
        }
        val revision = fields[1].substringBefore(' ')
        val createdAt = fields[1].substringAfter(' ', "").substringBefore(' ').toLongOrNull()
        val layout = fields[1].split(' ', limit = 3).getOrNull(2)
        fun decode(value: String) = try { String(java.util.Base64.getDecoder().decode(value), Charsets.UTF_8) }
            catch (e: IllegalArgumentException) { throw IOException("Rascunho inválido.", e) }
        return Markdown.decode(id, fields[2], 0, revision).copy(
            revision = revision.ifEmpty { null },
            createdAt = createdAt,
            directory = layout?.substringBefore(':')?.let(::decode).orEmpty(),
            headingBreak = if (layout == null) "\n\n" else layout.substringAfter(':').takeUnless { it == "-" }?.let(::decode),
        )
    }

    fun clear() {
        protectedNote = null
        Files.deleteIfExists(path)
    }
}
