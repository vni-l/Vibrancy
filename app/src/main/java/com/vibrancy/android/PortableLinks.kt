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
    if (value.isBlank() || value.startsWith('/') || value.any { it == ':' || it == '\\' || it.isISOControl() }) return null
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

// Apenas destinos inline locais e inequívocos. Não interpretar código como um vínculo.
private val link = Regex(
    """(?<![\\!])!?\[[^\r\n\[\]]*]\(([^()\r\n?#]+)(?:#[^()\r\n]*)?\)""" +
        """|^ {0,3}\[(?!\^)[^\[\]\\\r\n]+]:[ \t]+([^\s<>\\?#()]+)(?:#[^\s]*)?[ \t]*$""",
    RegexOption.MULTILINE,
)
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

internal fun localLinks(text: String, source: String): Sequence<Pair<MatchGroup, String>> {
    if ("](" !in text && "]:" !in text) return emptySequence()
    val literals = literalRanges(text)
    return link.findAll(text).mapNotNull { match ->
        val group = match.groups[1] ?: match.groups[2] ?: return@mapNotNull null
        if (literals.literalAt(match.range.first)) return@mapNotNull null
        val target = resolvePath(source, group.value) ?: return@mapNotNull null
        if (target.isImagePath() || target.isNotePath()) group to target else null
    }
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
