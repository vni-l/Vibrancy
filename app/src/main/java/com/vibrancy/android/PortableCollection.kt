package com.vibrancy.android

import java.io.IOException
import java.text.Normalizer

private val reserved = Regex("""(?i)(CON|PRN|AUX|NUL|CONIN\$|CONOUT\$|(?:COM|LPT)[1-9¹²³])""")
private val invalid = Regex("""[\p{Cc}/\\:*?"<>|]""")
internal fun deviceName(name: String) = reserved.matches(name.substringBefore('.').trimEnd())

internal class PortableNames(fixed: Collection<String>, private val blocked: Set<String> = emptySet()) {
    private val used = mutableSetOf<String>()
    private val next = mutableMapOf<String, Int>()
    private fun key(path: String) = path.uppercase().pathKey()

    init {
        for (path in fixed) {
            if (deviceName(path.substringAfterLast('/')) || !used.add(key(path)))
                throw IOException("Pasta ou imagem incompatível com a exportação portátil em $path.")
        }
    }

    fun allocate(source: String, title: String): String {
        var stem = invalid.replace(Normalizer.normalize(title.take(512).dropLastWhile { it.isHighSurrogate() },
            Normalizer.Form.NFC), "_").trim().trimEnd('.', ' ')
        while (stem.endsWith(".md", true)) stem = stem.dropLast(3).trimEnd('.', ' ')
        stem = stem.trimStart('.').trim().ifBlank { "Sem título" }
        if (deviceName(stem)) stem = "_$stem"
        // Reservar margem para sufixos. Avançar somente por pontos de código completos.
        var end = 0
        var bytes = 0
        while (end < stem.length) {
            val point = stem.codePointAt(end)
            bytes += when { point < 128 -> 1; point < 2048 -> 2; point <= 65535 -> 3; else -> 4 }
            if (bytes > 240) break
            end += Character.charCount(point)
        }
        val base = source.parentDir().child(stem.take(end).trimEnd('.', ' '))
        val key = key(base)
        var n = next[key] ?: 1
        while (true) {
            val path = if (n == 1) "$base.md" else "$base ($n).md"
            n++
            if (path.substringAfterLast('/').uppercase().pathKey() !in blocked && used.add(key(path))) {
                next[key] = n
                validatePath(path)
                return path
            }
        }
    }
}

private val suspicious = Regex("""\]\s*\(|\[\[|^ {0,3}\[[^\r\n]+?]:|(?i:<(?:a|img)\s|^[ \t]*(?:>[ \t]*|(?:[-+*]|\d+[.)])[ \t]++)++(?:~~~|`{3}))""", RegexOption.MULTILINE)
private val escapedLink = Regex("""(?<!\\)\\!?\[[^\[\]\r\n]*]\([^()\r\n]*\)|(?<!\\)\\\[\[[^\[\]\r\n]*]]""")
private val scheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:")

internal data class ExportLink(val range: IntRange, val target: String, val wiki: Boolean)

internal class PortableReferences(private val files: Set<String>) {
    private val byName = files.groupBy { it.substringAfterLast('/').pathKey() }
    private val canonical = files.filter { it.filenameId() != null }.associateBy { it.filenameId() }
    private var count = 0

    private val reservedNames = mutableSetOf<String>()
    private val affected = mutableSetOf<String>()
    private val examples = mutableListOf<String>()
    private var missing = 0
    private var ambiguous = 0
    private var unsupported = 0
    var keepPaths = false
        private set

    fun warning(): String? {
        if (affected.isEmpty()) return null
        return "Notas afetadas: ${affected.size}. Destinos ausentes: $missing. Vínculos ambíguos: $ambiguous. " +
            "Trechos sem conversão segura: $unsupported. " +
            (if (keepPaths) "Todos os nomes e textos serão mantidos." else "Os vínculos incertos serão mantidos.") +
            examples.joinToString("\n", prefix = "\n")
    }

    private fun report(source: String, ref: String, reason: String) {
        affected += source
        if (examples.size < 3) examples += "${source.takeLast(48)} · ${ref.take(48)} ($reason)"
    }

    private fun unsupported(source: String, ref: String) {
        keepPaths = true
        unsupported++
        report(source, ref, "conversão limitada")
    }

    private fun protect(path: String) = path.substringAfterLast('/').uppercase().pathKey() in reservedNames

    private fun pathHasTraversal(ref: String) =
        !ref.startsWith("./") && !ref.startsWith("../") && ("/../" in ref || "/./" in ref)

    private fun reserve(path: String) {
        reservedNames += path.substringAfterLast('/').uppercase().pathKey()
    }

    fun plan(source: String, text: String, ranges: List<IntRange>? = null): List<ExportLink> {
        if (']' !in text && '<' !in text) return emptyList()
        val literals = ranges ?: literalRanges(text)
        val escaped = escapedLink.findAll(text).map { it.range }.toList()
        val covered = mutableListOf<IntRange>()
        val links = mutableListOf<ExportLink>()
        for (occurrence in references(text, literals)) {
            val match = occurrence.match
            if (literals.literalAt(match.range.first) || escaped.literalAt(match.range.first)) continue
            if (++count > 100000) throw IOException("Limite de referências excedido.")
            covered += match.range
            if (occurrence.unresolved) unsupported(source, occurrence.group.value)
            if (occurrence.indirect) continue
            val wiki = occurrence.wiki
            val group = occurrence.group
            val ref = group.value
            if (ref.isEmpty() && match.value.contains("](#")) continue
            if (scheme.containsMatchIn(ref) || ref.startsWith("//")) continue
            if ((!occurrence.image && match.value.contains('"')) || match.value.contains('\\') || match.value.contains('`') ||
                ref.any { it in "<>\"[]" } || ref.trim() != ref || " '" in ref ||
                wiki && (ref.any { it in "%^" } || pathHasTraversal(ref))) {
                unsupported(source, ref)
                continue
            }
            val path = if (wiki && !ref.isImagePath() && !ref.isNotePath()) "$ref.md" else ref
            val relative = resolvePath(source, path)
            if (relative == null && match.value.startsWith("![") && ref.isImagePath() &&
                imageIssue(source, ref) == ImageIssue.Outside) {
                // O diretório da nota e os nomes das imagens são invariantes na cópia portátil.
                missing++
                report(source, ref, "fora do espaço")
                continue
            }
            if (relative == null) {
                unsupported(source, ref)
                continue
            }
            val target = when {
                wiki && relative.isImagePath() -> relative
                wiki && '/' !in path -> {
                    val candidates = byName[path.pathKey()].orEmpty()
                    if (candidates.size > 1) {
                        ambiguous++
                        report(source, ref, "ambíguo")
                        reserve(path)
                        continue
                    }
                    candidates.singleOrNull()
                }
                wiki && !path.startsWith("./") && !path.startsWith("../") -> path
                relative in files -> relative
                !wiki && relative.isImagePath() -> imagePaths(source, ref)?.root
                !wiki && match.value.startsWith("[Nota vinculada](") && '/' !in ref -> canonical[ref.filenameId()]
                else -> null
            }
            if (target == null || target !in files) {
                missing++
                report(source, ref, "ausente")
                reserve(relative)
                continue
            }
            links += ExportLink(group.range, target, wiki)
        }
        for (token in suspicious.findAll(text)) {
            val index = token.range.first
            if (!literals.literalAt(index) && !escaped.literalAt(index) && !covered.literalAt(index) && !text.startsWith("](#", index))
                unsupported(source, token.value)
        }
        return links
    }

    fun allocate(folders: Set<String>, names: MutableMap<String, String>, titles: Map<String, String>,
                 links: MutableMap<String, List<ExportLink>>) {
        val fixed = names.keys.filter { !it.isNotePath() || protect(it) || keepPaths }
        val allocator = PortableNames(folders + fixed, reservedNames)
        if (!keepPaths) {
            for ((path, title) in titles) if (!protect(path)) names[path] = allocator.allocate(path, title)
            for ((source, refs) in links) for (link in refs) {
                val destination = names.getValue(link.target)
                if (link.wiki && (destination.any { it in "#|[]^%`" } || " '" in destination))
                    unsupported(source, link.target)
            }
        }
        if (keepPaths) {
            PortableNames(folders + names.keys)
            names.keys.forEach { names[it] = it }
            links.clear()
        }
    }
}

internal fun portableBytes(source: String, raw: ByteArray, links: List<ExportLink>, names: Map<String, String>): ByteArray {
    if (links.isEmpty()) return raw
    val text = raw.utf8()
    val out = StringBuilder()
    var start = 0
    for ((range, target, wiki) in links) {
        val path = names.getValue(target)
        val replacement = if (wiki) {
            if (path.any { it in "#|[]^%" }) throw IOException("Destino de wikilink ambíguo em $source.")
            if ('/' in path) path else if ('/' !in source) "./$path"
            else "../".repeat(source.count { it == '/' }) + path
        } else {
            if (resolvePath(source, text.substring(range)) == path) continue
            relativePath(source, path)
        }
        out.append(text, start, range.first).append(replacement)
        if (out.length > noteLimit) throw IOException("Nota portátil grande demais.")
        start = range.last + 1
    }
    return if (start == 0) raw else out.append(text, start, text.length).toString().toByteArray()
}
