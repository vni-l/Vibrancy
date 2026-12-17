package com.vibrancy.android

import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

internal const val noteLimit = 8 * 1024 * 1024
internal const val imageLimit = 16 * 1024 * 1024
private const val collectionLimit = 1024L * 1024 * 1024
private const val entryLimit = 20000

internal fun ByteArray.utf8() = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(this)).toString()
internal fun InputStream.boundedBytes(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(32768)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) throw IOException("Arquivo excede o limite de ${limit / 1048576} MiB.")
        output.write(buffer, 0, count)
    }
}

internal fun InputStream.verifiedBytes(limit: Int, expected: Long): ByteArray {
    if (expected > limit) throw IOException("Arquivo acima do limite de leitura.")
    val data = boundedBytes(limit)
    if (expected >= 0 && data.size.toLong() != expected)
        throw IOException("Leitura incompleta. Confira o armazenamento e tente novamente.")
    return data
}

internal fun cacheZip(input: InputStream, path: Path, check: () -> Unit) {
    val limit = minOf(collectionLimit, path.parent.toFile().usableSpace - 32L * 1024 * 1024)
    Files.newOutputStream(path).use { output ->
        val buffer = ByteArray(65536)
        var size = 0L
        while (true) {
            check()
            val n = input.read(buffer)
            if (n < 0) break
            size += n
            if (size > limit) throw IOException("Espaço insuficiente ou ZIP acima de 1 GiB.")
            output.write(buffer, 0, n)
        }
    }
}

private fun valid(condition: Boolean) {
    if (!condition) throw IOException("ZIP incompatível, corrompido ou fora dos limites de segurança.")
}

// Um ZIP feito pelo gerenciador de arquivos pode conter este marcador.
// Ele será validado e ignorado, pois pertence à indexação do aparelho.
private fun String.isMediaMarker() = substringAfterLast('/') == ".nomedia" &&
    parentDir().substringAfterLast('/').equals("attachments", true)

// ZipFile não expõe o modo Unix. Inspecionar o diretório central antes de alocar as entradas.
private fun inspectCentral(path: Path): Int = RandomAccessFile(path.toFile(), "r").use { file ->
    val length = file.length()
    valid(length in 22..collectionLimit)
    val tail = ByteArray(minOf(length, 65557L).toInt())
    file.seek(length - tail.size)
    file.readFully(tail)
    val buffer = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
    fun ByteBuffer.u16(index: Int) = getShort(index).toInt() and 65535
    val end = (tail.size - 22 downTo 0).firstOrNull {
        buffer.getInt(it) == 0x06054b50 && it + 22 + buffer.u16(it + 20) == tail.size
    } ?: throw IOException("Fim do ZIP ausente.")
    val count = buffer.u16(end + 10)
    val start = buffer.getInt(end + 16).toLong()
    val size = buffer.getInt(end + 12)
    valid(count in 1..entryLimit && buffer.getInt(end + 4) == 0 && buffer.u16(end + 8) == count)
    valid(start >= 0 && size in 46..(16 * 1024 * 1024) && start + size == length - tail.size + end)
    file.seek(start)
    val header = ByteBuffer.allocate(46).order(ByteOrder.LITTLE_ENDIAN)
    repeat(count) {
        file.readFully(header.array())
        val mode = header.u16(40) and 0xf000
        valid(header.getInt(0) == 0x02014b50 && header.u16(8) and 1 == 0)
        valid(mode == 0 || mode == 0x8000 || mode == 0x4000)
        val name = header.u16(28)
        valid(name in 1..4096)
        file.seek(file.filePointer + name + header.u16(30) + header.u16(32))
    }
    valid(file.filePointer == start + size)
    count
}

private fun validatePath(name: String) {
    valid(name.toByteArray().size <= 4096)
    for (part in name.split('/')) {
        valid(part.isNotBlank() && part != "." && part != ".." && part.toByteArray().size <= 255 &&
            !part.endsWith('.') && !part.endsWith(' ') && part.none { it in "/\\:*?\"<>|" || it.isISOControl() })
    }
}

internal data class ZipPlan(
    val folders: List<String>, val hashes: Map<String, String>, val conflicts: Set<String>, val bytes: Long,
    val unresolvedImages: Int,
    val remainingBytes: Long = bytes,
) {
    val notes get() = hashes.keys.count { it.isNotePath() }
    val images get() = hashes.size - notes
}

private fun ZipFile.payload(entry: ZipEntry): ByteArray {
    val limit = if (entry.name.isNotePath()) noteLimit else imageLimit
    valid(entry.size in 0..limit.toLong() && entry.compressedSize >= 0 &&
        entry.size <= maxOf(1048576L, entry.compressedSize * 1500))
    val raw = getInputStream(entry).use { it.boundedBytes(limit) }
    valid(raw.size.toLong() == entry.size && CRC32().apply { update(raw) }.value == entry.crc)
    return raw
}

internal fun inspectZip(path: Path, existing: Map<String, Boolean>, progress: (Int, Int) -> Unit): ZipPlan {
    val count = inspectCentral(path)
    val folders = linkedSetOf<String>()
    val hashes = linkedMapOf<String, String>()
    val seen = mutableSetOf<String>()
    val keys = mutableMapOf<String, Pair<String, Boolean>>()
    val occupied = existing.keys.groupBy { it.pathKey() }
    val conflicts = linkedSetOf<String>()
    var size = 0L
    var unresolved = 0
    var remaining = 0L
    fun register(name: String, directory: Boolean) {
        val key = name.pathKey()
        val before = keys.putIfAbsent(key, name to directory)
        valid(before == null || before == (name to directory))
        valid(keys.size <= entryLimit)
        if (!directory && name.isMediaMarker()) return
        if (occupied[key]?.any { it != name || !directory || existing[it] != true } == true ||
            name.parentDir() in conflicts) conflicts += name
        if (directory) folders += name
    }
    ZipFile(path.toFile()).use { zip ->
        valid(zip.size() == count)
        // Conhecer todos os destinos antes de verificar links, inclusive conflitos em pastas.
        for (entry in zip.entries()) {
            val name = entry.name.removeSuffix("/")
            validatePath(name)
            valid(seen.add(name.pathKey()))
            var parent = ""
            for (part in name.split('/').dropLast(1)) {
                parent = parent.child(part)
                register(parent, true)
            }
            register(name, entry.isDirectory)
            if (entry.isDirectory) valid(entry.size == 0L)
            else {
                valid(name.isNotePath() || name.isImagePath() || (name.isMediaMarker() && entry.size in 0..4096L))
                size += entry.size
                valid(size in 0..collectionLimit)
            }
        }
        fun available(path: String): String? = path.takeIf {
            existing[it] == false || (it !in conflicts && it !in folders && keys[it.pathKey()]?.first == it)
        }
        zip.entries().asSequence().forEachIndexed { index, entry ->
            progress(index, count)
            if (entry.isDirectory) return@forEachIndexed
            val name = entry.name
            val raw = zip.payload(entry)
            if (name.isMediaMarker()) return@forEachIndexed
            if (name.isNotePath()) {
                val text = raw.utf8()
                if (name !in conflicts && "![" in text) {
                    for (embed in noteEmbeds(text)) {
                        if (embed.kind != EmbedKind.Image) continue
                        if (imagePaths(name, embed.reference)?.find(::available) == null) unresolved++
                    }
                }
            }
            if (name !in conflicts) remaining += raw.size
            hashes[name] = revision(raw)
        }
    }
    return ZipPlan(folders.toList(), hashes, conflicts, size, unresolved, remaining)
}

// Reabrir um ZIP interrompido só reutiliza destinos exatos, com os mesmos bytes.
internal fun checkRestore(plan: ZipPlan, existing: Map<String, Boolean>, hash: (String) -> String) {
    val occupied = existing.keys.groupBy { it.pathKey() }
    for (name in plan.folders + plan.hashes.keys) {
        val matches = occupied[name.pathKey()].orEmpty()
        val folder = name !in plan.hashes
        if (matches.isEmpty() && name !in plan.conflicts) continue
        if (matches.singleOrNull() != name || existing[name] != folder ||
            (!folder && (name !in plan.conflicts || hash(name) != plan.hashes[name])))
            throw IOException("Conflito em $name. Confira o destino ou escolha uma pasta vazia.")
    }
}

internal fun restoreZip(path: Path, plan: ZipPlan, create: (String) -> Unit,
                        write: (String, ByteArray) -> Unit, progress: (Int, Int) -> Unit) {
    val total = plan.folders.size + plan.hashes.size
    var i = 0
    ZipFile(path.toFile()).use { zip ->
        for (folder in plan.folders) {
            progress(i++, total)
            if (folder !in plan.conflicts) create(folder)
        }
        // Imagens antes das notas. Cada arquivo passa pelo staging verificado do SAF.
        for ((name, hash) in plan.hashes.entries.sortedBy { it.key.isNotePath() }) {
            progress(i++, total)
            if (name in plan.conflicts) continue
            val raw = zip.payload(zip.getEntry(name) ?: throw IOException("Entrada ausente."))
            valid(revision(raw) == hash)
            write(name, raw)
        }
    }
}

internal fun exportTree(output: Path, tree: TreeStorage): ArchiveResult {
    tree.refresh()
    val files = tree.entries()
    val selected = files.filter { (name, file) -> file.directory || name.isNotePath() || name.isImagePath() }
    val missing = mutableSetOf<String>()
    val expected = mutableMapOf<String, String>()
    var failed = 0
    replaceAtomically(output) { temp ->
        ZipOutputStream(Files.newOutputStream(temp).buffered()).use { zip ->
            for ((name, file) in selected) {
                val raw = if (file.directory) null else try {
                    tree.bytes(file).also { data ->
                        if (name.isNotePath()) for ((group, target) in localLinks(data.utf8(), name)) {
                            if (target.isImagePath() && imagePaths(name, group.value)?.find(files::get)?.directory != false)
                                missing += target
                        }
                    }
                } catch (_: IOException) {
                    if (name.isNotePath()) failed++ else missing += name
                    continue
                }
                zip.putNextEntry(ZipEntry(if (file.directory) "$name/" else name))
                if (raw != null) {
                    expected[name] = revision(raw)
                    zip.write(raw)
                }
                zip.closeEntry()
            }
        }
        tree.refresh()
        if (tree.entries() != files) throw IOException("A coleção mudou durante a exportação.")
        // O próprio leitor deve aceitar a cópia antes de oferecê-la ao usuário.
        val verified = inspectZip(temp, emptyMap()) { _, _ -> }
        if (verified.hashes != expected || !verified.folders.containsAll(selected.filterValues { it.directory }.keys))
            throw IOException("ZIP incompleto.")
    }
    return ArchiveResult(failed, missing.size)
}
