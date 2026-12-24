package com.vibrancy.android

import java.net.URLDecoder
import java.net.URLEncoder
import java.text.Normalizer

internal fun String.parentDir() = substringBeforeLast('/', "")
internal fun String.child(name: String) = if (isEmpty()) name else "$this/$name"
internal fun String.pathKey() = Normalizer.normalize(this, Normalizer.Form.NFC).lowercase()
internal fun String.under(prefix: String) = this == prefix || startsWith("$prefix/")
internal fun String.isImagePath() = substringAfterLast('.', "").lowercase() in
    setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
internal fun String.isNotePath() = endsWith(".md", true)

internal fun resolvePath(source: String, reference: String): String? {
    val value = try { URLDecoder.decode(reference.replace("+", "%2B"), "UTF-8") }
        catch (_: IllegalArgumentException) { return null }
    if ('\uFFFD' in value || value.isBlank() || value.startsWith('/') || value.any { it == ':' || it == '\\' || it.isISOControl() }) return null
    val parts = source.parentDir().split('/').filter(String::isNotEmpty).toMutableList()
    for (part in value.split('/')) when (part) {
        "", "." -> Unit
        ".." -> if (parts.isEmpty()) return null else parts.removeAt(parts.lastIndex)
        else -> parts += part
    }
    return parts.joinToString("/").ifEmpty { null }
}

// Algumas coleções antigas usam attachments/nome a partir da raiz mesmo em subpastas.
// Um destino relativo existente sempre vence. Nunca procurar pelo nome na árvore inteira.
internal data class ImagePaths(val relative: String, val root: String? = null) {
    fun <T : Any> find(lookup: (String) -> T?): T? = lookup(relative) ?: root?.let(lookup)
}

internal fun imagePaths(source: String, reference: String): ImagePaths? {
    val relative = resolvePath(source, reference) ?: return null
    if (!relative.isImagePath()) return null
    val root = if ('/' in source && reference.startsWith("attachments/") &&
        '/' !in reference.substringAfter('/') && !reference.contains("%2f", ignoreCase = true)
    ) "attachments/" + relative.substringAfterLast('/') else null
    return ImagePaths(relative, root)
}

internal fun relativePath(source: String, destination: String): String {
    val from = source.parentDir().split('/').filter(String::isNotEmpty)
    val to = destination.split('/')
    var common = 0
    while (common < minOf(from.size, to.lastIndex) && from[common] == to[common]) common++
    return "../".repeat(from.size - common) + to.drop(common).joinToString("/") {
        URLEncoder.encode(it, "UTF-8").replace("+", "%20").replace("*", "%2A")
    }
}

// Grupos 1 e 2 são destinos, 3 é wiki e 4 é uma ocorrência por definição.
private val link = Regex(
    """(?<![\\!])!?\[[^\r\n\[\]]*]\(([^()\r\n?#]*?)(?:#[^()\r\n"]*)?(?:[ \t]+(?:"[^"\r\n]*"|'[^'\r\n]*'))?\)""" +
        """|^ {0,3}\[(?!\^)[^\[\]\\\r\n]+]:[ \t]+([^\s<>\\?#()]+)(?:#[^\s]*)?(?:[ \t]+"[^"\r\n]*")?[ \t]*$""" +
        """|(?<!\\)\[\[([^\[\]#|\r\n]+)(?:[#|][^\[\]\r\n]*)?]]""" +
        """|(?<!\\)!\[[^\r\n\[\]]*]\[([^\[\]\r\n]+)]""", RegexOption.MULTILINE)

internal data class Reference(val match: MatchResult, val group: MatchGroup) {
    val image get() = match.value.startsWith("![")
    val wiki get() = match.groups[3] != null
    val indirect get() = match.groups[4] != null
    val unresolved get() = indirect && group == match.groups[4]
}

internal fun references(text: String, ranges: List<IntRange> = literalRanges(text)): Sequence<Reference> {
    if (']' !in text) return emptySequence()
    val matches = link.findAll(text).filterNot { ranges.literalAt(it.range.first) }
    val definitions = if ("]:" in text) matches.filter { it.groups[2] != null }
        .groupBy { it.value.substringAfter('[').substringBefore(']').lowercase() } else emptyMap()
    return matches.mapNotNull { m ->
        if (m.groups[2] != null && definitions[m.value.substringAfter('[').substringBefore(']').lowercase()]?.size != 1)
            return@mapNotNull null
        val group = m.groups[1] ?: m.groups[2] ?: m.groups[3] ?:
            definitions[m.groupValues[4].lowercase()]?.singleOrNull()?.groups?.get(2) ?: m.groups[4]!!
        Reference(m, group)
    }
}

private val fence = Regex("""^ {0,3}(`{3,}|~{3,})(.*)$""")
internal fun literalRanges(text: String): List<IntRange> {
    val metadata = text.startsWith("---\n") || text.startsWith("---\r\n")
    if (!metadata && '<' !in text && '`' !in text && "~~~" !in text && "    " !in text && '\t' !in text) return emptyList()
    val result = mutableListOf<IntRange>()
    var open = ""
    var offset = 0
    var frontmatter = metadata
    var htmlEnd: String? = null
    for (line in text.lineSequence()) {
        val end = offset + line.length
        if (frontmatter) {
            result += offset until end
            if (offset > 0 && (line == "---" || line == "...")) frontmatter = false
            offset = end + if (text.startsWith("\r\n", end)) 2 else 1
            continue
        }
        if (open.isEmpty() && htmlEnd == null) {
            htmlEnd = when {
                "<!--" in line -> "-->"
                line.contains("<pre", true) -> "</pre>"
                line.contains("<code", true) -> "</code>"
                else -> null
            }
        }
        if (htmlEnd != null) {
            result += offset until end
            if (line.contains(htmlEnd, true)) htmlEnd = null
            offset = end + if (text.startsWith("\r\n", end)) 2 else 1
            continue
        }
        val match = fence.matchEntire(line)
        val marker = match?.groupValues?.get(1).orEmpty()
        if (open.isNotEmpty() || match != null || line.startsWith("    ") || line.startsWith('\t')) {
            result += offset until end
            if (open.isEmpty()) open = marker
            else if (marker.startsWith(open) && match?.groupValues?.get(2)?.isBlank() == true) open = ""
        } else {
            var pos = line.indexOf('`')
            while (pos >= 0) {
                var next = pos + 1
                while (line.getOrNull(next) == '`') next++
                val stop = line.indexOf(line.substring(pos, next), next)
                val limit = if (stop < 0) line.length else stop + next - pos
                result += offset + pos until offset + limit
                pos = line.indexOf('`', limit)
            }
        }
        offset = end + if (text.startsWith("\r\n", end)) 2 else 1
    }
    return result
}

internal fun List<IntRange>.literalAt(index: Int) = binarySearch {
    when { index < it.first -> 1; index > it.last -> -1; else -> 0 }
} >= 0

private fun destinations(text: String) = references(text).filterNot { it.wiki || it.indirect }.map { it.group }

internal fun crossesRoot(text: String, source: String) =
    destinations(text).any { imageIssue(source, it.value) == ImageIssue.Outside }

internal fun localLinks(text: String, source: String): Sequence<Pair<MatchGroup, String>> =
    destinations(text).mapNotNull { group ->
        val target = resolvePath(source, group.value) ?: return@mapNotNull null
        if (target.isImagePath() || target.isNotePath()) group to target else null
    }

internal fun rebaseLinks(text: String, before: String, after: String, relocate: (String) -> String?): String {
    val result = StringBuilder()
    var offset = 0
    for ((group, target) in localLinks(text, before)) {
        val newTarget = relocate(target) ?: run {
            if (!target.isImagePath() || before == after) return@run null
            imagePaths(before, group.value)?.root?.let(relocate)
        } ?: continue
        if (resolvePath(after, group.value) == newTarget) continue
        result.append(text, offset, group.range.first).append(relativePath(after, newTarget))
        offset = group.range.last + 1
    }
    return if (offset == 0) text else result.append(text, offset, text.length).toString()
}

internal enum class ImageIssue { Outside, Invalid, External, Unsupported, Missing }
internal data class ImageUse(val source: String, val group: MatchGroup, val paths: ImagePaths?, val range: IntRange, val unresolved: Boolean) {
    val expected get() = if (unresolved || (paths == null && issue() != ImageIssue.Outside)) null
        else expectedHash(paths?.relative ?: group.value)

    fun target(files: Set<String>) = paths?.find { it.takeIf(files::contains) }
    fun issue() = if (unresolved) ImageIssue.Unsupported else if (paths != null) ImageIssue.Missing else imageIssue(source, group.value)
}

internal fun imageIssue(source: String, ref: String): ImageIssue {
    if (ref.startsWith("//") || Regex("^[A-Za-z][A-Za-z0-9+.-]*:").containsMatchIn(ref)) return ImageIssue.External
    val decoded = try { URLDecoder.decode(ref.replace("+", "%2B"), "UTF-8") }
        catch (_: IllegalArgumentException) { return ImageIssue.Invalid }
    if (decoded.startsWith('/') || decoded.any { it == ':' || it == '\\' || it.isISOControl() }) return ImageIssue.Invalid
    var depth = source.count { it == '/' }
    for (part in decoded.split('/')) when (part) {
        "", "." -> Unit
        ".." -> if (--depth < 0) return ImageIssue.Outside
        else -> depth++
    }
    return ImageIssue.Unsupported
}

internal fun Reference.imageUse(source: String) =
    ImageUse(source, group, if (unresolved) null else imagePaths(source, group.value), match.range, unresolved)

internal fun imageUses(text: String, source: String, ranges: List<IntRange>? = null): Sequence<ImageUse> {
    if ("![" !in text) return emptySequence()
    return references(text, ranges ?: literalRanges(text)).filter { it.image }.map {
        it.imageUse(source)
    }
}

internal fun checkImageUnion(paths: ImagePaths, original: Set<String>, added: Set<String>) {
    val before = paths.find { it.takeIf(original::contains) }
    val after = paths.find { it.takeIf { p -> p in original || p in added } }
    if (before != after) throw java.io.IOException("A integração mudaria o destino de uma imagem. Escolha uma pasta vazia.")
}

internal fun repairedBody(body: String, source: String, reference: String, target: String,
                          original: ByteArray, candidate: ByteArray): String {
    if (original.isEmpty() || original.size != candidate.size || revision(original) != revision(candidate))
        throw java.io.IOException("A imagem não corresponde ao original.")
    val replacement = relativePath(source, target)
    if (imagePaths(source, replacement)?.relative != target) throw NoteConflict()
    val result = StringBuilder()
    var offset = 0
    for (use in imageUses(body, source).distinctBy { it.group.range }.sortedBy { it.group.range.first }) {
        if (use.unresolved || use.group.value != reference) continue
        if (use.expected?.let { it != revision(original) } == true) throw ImageMismatch()
        result.append(body, offset, use.group.range.first).append(replacement)
        offset = use.group.range.last + 1
    }
    if (offset == 0) throw NoteConflict()
    return result.append(body, offset, body.length).toString()
}
