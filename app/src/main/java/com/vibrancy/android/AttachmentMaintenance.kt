package com.vibrancy.android

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.time.Duration

private val managedJpeg = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\\.jpg")
private val referencedJpeg = Regex(managedJpeg.pattern, RegexOption.IGNORE_CASE)
private val graceMillis = Duration.ofDays(7).toMillis()

/** Run under the same write lock as imports, while the editor is closed.
 * Mark first, then re-read every document before reclaiming an expired candidate. */
internal fun maintainAttachments(
    directory: Path, store: NoteStore, drafts: DraftStore, checkActive: () -> Unit = {},
) {
    if (!Files.isDirectory(directory, NOFOLLOW_LINKS)) return
    val images = Files.newDirectoryStream(directory, "*.jpg").use { paths ->
        paths.filter { managedJpeg.matches(it.fileName.toString()) && Files.isRegularFile(it, NOFOLLOW_LINKS) }
    }
    if (images.isEmpty()) return
    val referenced = mutableSetOf<String>()
    fun collect(text: String) {
        checkActive()
        for (match in referencedJpeg.findAll(text)) referenced += match.value.lowercase()
    }
    // A read/decoding error aborts the entire scan before any marker or image changes.
    Files.newDirectoryStream(store.directory, "*.md").use { paths ->
        for (path in paths) {
            checkActive()
            Files.newBufferedReader(path, Charsets.UTF_8).useLines { lines -> lines.forEach(::collect) }
        }
    }
    drafts.read()?.let { collect(it.title); collect(it.body) }

    val cutoff = System.currentTimeMillis() - graceMillis
    for (image in images) {
        checkActive()
        val name = image.fileName.toString()
        val marker = directory.resolve(".$name.unreferenced")
        when {
            name in referenced -> Files.deleteIfExists(marker)
            Files.notExists(marker, NOFOLLOW_LINKS) -> Files.createFile(marker)
            Files.isRegularFile(marker, NOFOLLOW_LINKS) && Files.getLastModifiedTime(marker).toMillis() <= cutoff -> {
                Files.deleteIfExists(image)
                Files.deleteIfExists(marker)
            }
        }
    }
}
