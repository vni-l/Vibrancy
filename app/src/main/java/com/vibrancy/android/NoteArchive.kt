package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class CollectionFormat(val filename: String) {
    Space("Vibrancy.me"), Portable("você-para-sempre.zip"), Legacy("Vibrancy.zip")
}

internal data class ArchiveResult(val missingImages: Int, val warning: String? = null, val unresolved: Int = 0) {
    val partial get() = unresolved > 0 || missingImages > 0 || warning != null
}

internal fun prepareArchive(output: Path, store: NoteStore, attachments: Path, version: String,
                            format: CollectionFormat): ArchiveResult {
    store.tree?.let { tree ->
        tree.refresh()
        val files = tree.entries()
        val folders = files.filterValues { it.directory }.keys
        val paths = files.keys.filter { it !in folders && (it.isNotePath() || it.isImagePath()) }.toSet()
        return exportCollection(output, version, format, folders, paths, tree::exportIdentities, {
            tree.refresh()
            if (tree.entries() != files) throw NoteConflict()
        }, parallel = { it.isNotePath() && files.getValue(it).stamp.size in 0L..262144L }) {
            tree.bytes(files.getValue(it))
        }
    }
    // O legado privado só inclui fotos referenciadas. Nunca incluir órfãos ou rascunhos.
    fun listing(): Set<String> = Files.newDirectoryStream(store.directory, "*.md").use { paths ->
        paths.map { it.fileName.toString() }.toSet()
    }
    val notes = listing()
    val scanned = mutableMapOf<String, String>()
    val files = notes.associateWith { store.directory.resolve(it) }.toMutableMap()
    val missing = mutableSetOf<String>()
    var failures = 0
    fun read(path: Path, limit: Int) = Files.newInputStream(path).use { it.verifiedBytes(limit, Files.size(path)) }
    for (path in notes) {
        try {
            if (path.filenameId() == null) throw IOException("Nome privado inválido.")
            val bytes = read(files.getValue(path), noteLimit)
            scanned[path] = revision(bytes)
            val text = bytes.utf8()
            for ((_, target) in localLinks(text, path)) {
                if (target.isImagePath() && target.parentDir() == "attachments") {
                    val photo = attachments.resolve(target.substringAfterLast('/'))
                    when {
                        Files.isRegularFile(photo) -> files[target] = photo
                        Files.notExists(photo) -> missing += target
                        else -> throw IOException("Imagem ilegível.")
                    }
                }
            }
        } catch (_: IOException) { failures++ }
    }
    if (failures > 0) throw IOException("Notas ilegíveis: $failures. Imagens ausentes: ${missing.size}.")
    val folders = if (files.size > notes.size) setOf("attachments") else emptySet()
    return exportCollection(output, version, format, folders, files.keys, {
        if (scanned.any { (path, hash) -> it[path] != hash }) throw NoteConflict()
        identifyNotes("", notes, emptyMap<String, String>(), it::getValue)
    }, { if (listing() != notes) throw NoteConflict() }) {
        read(files.getValue(it), if (it.isNotePath()) noteLimit else imageLimit)
    }
}

internal fun exportCollection(output: Path, version: String, format: CollectionFormat, folders: Set<String>,
                              paths: Set<String>, identify: (Map<String, String>) -> Map<String, Identity>,
                              verifyInventory: () -> Unit, parallel: (String) -> Boolean = { false }, read: (String) -> ByteArray): ArchiveResult {
    val portable = format == CollectionFormat.Portable
    val space = format == CollectionFormat.Space
    if (paths.isEmpty() && folders.isEmpty()) throw IOException("Coleção vazia.")
    if (folders.size + paths.size + (if (space) 1 else 0) > entryLimit) throw IOException("Itens demais.")
    val names = mutableMapOf<String, String>()
    val hashes = mutableMapOf<String, String>()
    val links = mutableMapOf<String, List<ExportLink>>()
    val titles = mutableMapOf<String, String>()
    val references = if (portable) PortableReferences(paths) else null
    val missing = mutableSetOf<String>()
    var total = 0L
    var unresolved = 0
    val distinct = mutableSetOf<String>()
    for (path in folders + paths) {
        validatePath(path)
        if (!distinct.add(path.pathKey()) || path.pathKey().under(manifestName))
            throw IOException("Caminho reservado ou repetido em $path.")
    }
    val ordered = paths.sorted()
    fun readPass(consume: (String, ByteArray) -> Unit) {
        val iterator = ordered.iterator()
        orderedReads(4, { if (iterator.hasNext()) iterator.next() else null }, parallel, read, consume)
    }
    readPass { path, raw ->
        total += raw.size
        if (total > collectionLimit) throw IOException("Coleção acima de 1 GiB.")
        hashes[path] = revision(raw)
        verifyAddress(path, raw, hashes.getValue(path))
        names[path] = path
        if (!path.isNotePath()) return@readPass
        val text = raw.utf8()
        val ranges = if ("![" in text) literalRanges(text) else null
        for (use in imageUses(text, path, ranges)) {
            if (use.target(paths) == null) {
                unresolved++
                missing += use.paths?.relative ?: path.parentDir() + ":" + use.group.value
            }
        }
        if (references != null) {
            val title = text.lineSequence().first().removeSuffix("\r").takeIf { it.startsWith("# ") }?.drop(2).orEmpty()
            titles[path] = title.take(512)
            links[path] = references.plan(path, text, ranges)
        } else {
            for ((group, target) in localLinks(text, path)) {
                if (target.isImagePath() && target !in paths && imagePaths(path, group.value)?.root !in paths)
                    missing += target
            }
        }
    }
    if (folders.size + paths.size != distinct.size) throw IOException("Conflito entre pasta e arquivo.")
    references?.allocate(folders, names, titles, links)
    val verifier = if (portable && links.isNotEmpty()) PortableReferences(names.values.toSet()) else null
    val identities = identify(hashes)
    checkIdentities(identities)
    val manifest = if (!space) null else spaceManifest(version, folders, hashes, identities, missing.size)
    if (manifest != null && manifest.size > noteLimit) throw IOException("Inventário acima de 8 MiB.")
    val expected = mutableMapOf<String, String>()
    replaceAtomically(output) { temp ->
        if (temp.toFile().usableSpace < 32L * 1024 * 1024) throw IOException("Espaço insuficiente para preparar a cópia.")
        ZipOutputStream(Files.newOutputStream(temp).buffered()).use { zip ->
            fun entry(path: String, data: ByteArray? = null) {
                val item = ZipEntry(path)
                // Não recomprimir anexos grandes já compactados. BMP ainda se beneficia de DEFLATE.
                if (data != null && data.size >= 64 * 1024 && path.isImagePath() &&
                    !path.endsWith(".bmp", ignoreCase = true)) {
                    item.method = ZipEntry.STORED
                    item.size = data.size.toLong()
                    item.compressedSize = item.size
                    item.crc = CRC32().apply { update(data) }.value
                }
                zip.putNextEntry(item)
                if (data != null) zip.write(data)
                zip.closeEntry()
            }
            for (folder in folders) entry("$folder/")
            readPass { path, raw ->
                val name = names.getValue(path)
                if (revision(raw) != hashes[path]) throw NoteConflict()
                val data = portableBytes(path, raw, links[path].orEmpty(), names)
                if (verifier != null && name.isNotePath()) {
                    val actual = verifier.plan(name, data.utf8()).map { it.target }
                    val intended = links[path].orEmpty().map { names.getValue(it.target) }
                    if (actual != intended || verifier.keepPaths)
                        throw IOException("Não foi possível confirmar os destinos após converter $path.")
                }
                if (name.isNotePath() && data.size > noteLimit) throw IOException("Nota portátil acima de 8 MiB.")
                expected[name] = if (data === raw) hashes.getValue(path) else revision(data)
                entry(name, data)
            }
            if (manifest != null) entry(manifestName, manifest)
        }
        val verified = inspectZip(temp, emptyMap()) { _, _ -> }
        if (verified.hashes != expected || verified.folders.toSet() != folders ||
            verified.space != identities.takeIf { space }) throw IOException("ZIP incompleto.")
        if (verified.unresolvedImages != unresolved || verified.originallyPartial != (space && missing.isNotEmpty()))
            throw IOException("Divergência nas referências de imagem.")
        verifyInventory()
        if (identify(hashes) != identities) throw NoteConflict()
    }
    return ArchiveResult(missing.size, references?.warning(), unresolved)
}

internal fun exportPage(output: Path, store: NoteStore, attachments: Path, note: Note): ArchiveResult {
    val tree = store.tree
    tree?.refresh()
    val inventory = tree?.entries()
    val source = tree?.entry(note.id)?.path ?: "${note.id}.md"
    val raw = tree?.bytes(tree.entry(note.id)) ?: Markdown.encode(note).toByteArray()
    if (revision(raw) != note.revision) throw NoteConflict()
    val available = inventory?.values?.filterNot { it.directory }?.map { it.path }?.toSet()
        ?: if (Files.isDirectory(attachments)) Files.newDirectoryStream(attachments).use { files ->
            files.filter { Files.isRegularFile(it) }.map { "attachments/${it.fileName}" }.toSet()
        } else emptySet()
    val planner = PortableReferences(available + source)
    val images = planner.plan(source, raw.utf8()).filter { it.target.isImagePath() }
    val targets = images.map { it.target }.toSet()
    val page = if (tree == null) physicalTitle(note.title) + ".md" else source.substringAfterLast('/')
    val paths = targets.associateWith { it }
    val data = portableBytes(page, raw, images, paths)
    val checked = PortableReferences(targets + page).plan(page, data.utf8()).filter { it.target.isImagePath() }
    if (checked.map { it.target } != images.map { it.target }) throw NoteConflict()
    val folders = targets.flatMap { generateSequence(it.parentDir()) { p -> p.parentDir() }.takeWhile(String::isNotEmpty).toList() }.toSet()
    val result = exportCollection(output, "", CollectionFormat.Legacy, folders, targets + page, {
        identifyNotes("", listOf(page), emptyMap<String, String>(), it::getValue)
    }, {
        tree?.refresh()
        if (tree?.entries() != inventory || store.read(note.id).revision != note.revision) throw NoteConflict()
    }) { path ->
        when {
            path == page -> data
            tree != null -> tree.bytes(requireNotNull(inventory).getValue(path))
            else -> Files.newInputStream(attachments.resolve(path.substringAfterLast('/'))).use { it.boundedBytes(imageLimit) }
        }
    }
    return result.copy(warning = planner.warning())
}
