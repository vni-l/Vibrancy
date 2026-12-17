package com.vibrancy.android

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal data class ArchiveResult(val unreadableNotes: Int, val missingImages: Int) {
    val partial get() = unreadableNotes > 0 || missingImages > 0
}

private val imagePath = Regex("""attachments/([0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.jpg)""")

/** Copia os bytes dos Markdown para o ZIP e contabiliza ausências para confirmar a cópia parcial. */
internal fun prepareArchive(output: Path, store: NoteStore, attachments: Path): ArchiveResult {
    store.tree?.let { return exportTree(output, it) }
    val listing = store.list()
    var missing = 0
    replaceAtomically(output) { temporary ->
        ZipOutputStream(Files.newOutputStream(temporary).buffered()).use { zip ->
            for (note in listing.notes) {
                zip.putNextEntry(ZipEntry("${note.id}.md"))
                Files.copy(store.directory.resolve("${note.id}.md"), zip)
                zip.closeEntry()
            }
            val filenames = listing.notes.asSequence().flatMap { note ->
                imagePath.findAll(note.body).map { it.groupValues[1] }
            }.distinct()
            for (name in filenames) {
                val path = attachments.resolve(name)
                if (Files.notExists(path)) {
                    missing++
                    continue
                }
                zip.putNextEntry(ZipEntry("attachments/$name"))
                Files.copy(path, zip)
                zip.closeEntry()
            }
        }
        val verified = inspectZip(temporary, emptyMap()) { _, _ -> }
        if (listing.notes.any { verified.hashes["${it.id}.md"] != it.revision })
            throw java.io.IOException("Nota alterada durante a exportação.")
    }
    return ArchiveResult(listing.unreadable, missing)
}
