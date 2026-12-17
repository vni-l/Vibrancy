package com.vibrancy.android

import java.util.UUID

internal enum class EmbedKind { Image, Note }
internal data class NoteEmbed(val kind: EmbedKind, val id: UUID, val path: String? = null, val owner: UUID? = null)

private const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private const val imagePattern = """(?<!\\)!\[[^\r\n\[\]]*]\(((?!/)[^()\r\n:?#\\]{1,4096}\.(?i:jpg|jpeg|png|webp|gif|bmp|heic|heif|avif))\)"""
private const val notePattern = """(?<![\\!])\[Nota vinculada]\(((?!/)[^()\r\n:?#\\]{1,4096}\.(?i:md))\)"""
private val embedPattern = Regex("$imagePattern|$notePattern")

internal val NoteEmbed.reference: String
    get() = path ?: if (kind == EmbedKind.Image) "attachments/$id.jpg" else "$id.md"

private fun MatchResult.asEmbed(): NoteEmbed {
    val image = groups[1]?.value
    val path = image ?: groupValues[2]
    val kind = if (image == null) EmbedKind.Note else EmbedKind.Image
    val stem = path.substringAfterLast('/').substringBeforeLast('.')
    val id = if (stem.matches(uuidPattern)) UUID.fromString(stem) else UUID.nameUUIDFromBytes(path.toByteArray())
    val legacy = if (image == null) "$id.md" else "attachments/$id.jpg"
    return NoteEmbed(kind, id, path.takeUnless { it == legacy })
}

internal val uuidPattern = Regex(UUID_PATTERN)
internal fun noteEmbeds(text: String): Sequence<NoteEmbed> {
    val literals = literalRanges(text)
    return embedPattern.findAll(text).filterNot { literals.literalAt(it.range.first) }.map { it.asEmbed() }
}

internal fun insertEmbed(text: String, slash: Int, embed: NoteEmbed): MarkdownInsertion? {
    if (text.getOrNull(slash) != '/') return null
    val reference = when (embed.kind) {
        EmbedKind.Image -> "![Imagem](${embed.reference})"
        EmbedKind.Note -> "[Nota vinculada](${embed.reference})"
    }
    val prefix = if (slash > 0 && text[slash - 1] != '\n') "\n" else ""
    val inserted = "$prefix$reference\n"
    return MarkdownInsertion(text.replaceRange(slash, slash + 1, inserted), slash + inserted.length)
}

private val taskPattern = """- \[([ xX])\] ([^\r\n]*)"""
private val editorBlock = Regex("$imagePattern|^(?:$notePattern|$taskPattern)(?=\n|$)", RegexOption.MULTILINE)

internal fun insertTask(text: String, slash: Int): MarkdownInsertion? {
    if (text.getOrNull(slash) != '/') return null
    val prefix = if (slash > 0 && text[slash - 1] != '\n') "\n" else ""
    val marker = "$prefix- [ ] "
    return MarkdownInsertion(text.replaceRange(slash, slash + 1, "$marker\n"), slash + marker.length)
}

internal data class EditorTask(
    val start: Int,
    val end: Int,
    val textStart: Int,
    val textEnd: Int,
    val checked: Boolean,
) {
    val checkOffset get() = start + 3
}

internal data class EditorText(val key: String, val start: Int, val end: Int)
internal data class EditorAttachment(val key: String, val start: Int, val end: Int, val embed: NoteEmbed)
internal data class EditorSection(
    val text: EditorText,
    val attachment: EditorAttachment? = null,
    val task: EditorTask? = null,
) {
    val hasBlock get() = attachment != null || task != null
}

/** Text after the last embedded block can grow without reparsing all previous attachments. */
internal class EditorSectionIndex {
    private var previous = ""
    private var sections = emptyList<EditorSection>()

    fun parse(body: String): List<EditorSection> {
        val tail = sections.lastOrNull()?.text
        sections = if (tail != null && tail.start > 0 && body.length >= tail.start &&
            body[tail.start - 1] == '\n' && previous.regionMatches(0, body, 0, tail.start) &&
            body.indexOf("![", tail.start) < 0 && body.indexOf("[Nota vinculada](", tail.start) < 0 &&
            body.indexOf("- [", tail.start) < 0
        ) {
            if (body.length == previous.length) sections else
                sections.dropLast(1) + EditorSection(tail.copy(end = body.length))
        } else editorSections(body)
        previous = body
        return sections
    }
}

private fun afterBlock(body: String, offset: Int) = when {
    body.startsWith("\r\n", offset) -> offset + 2
    body.getOrNull(offset) == '\n' -> offset + 1
    else -> offset
}

// Uma linha exclusiva inclui os espaços e a quebra. Dentro de um parágrafo,
// o cartão ocupa somente o Markdown da imagem, inclusive ao removê-lo.
private fun blockRange(body: String, from: Int, to: Int): IntRange {
    var start = from
    while (start > 0 && body[start - 1] == ' ') start--
    if (start > 0 && body[start - 1] !in "\n\r\u0085\u2028\u2029") return from until to
    var end = to
    while (end < body.length && (body[end] == ' ' || body[end] == '\t')) end++
    if (end < body.length && body[end] !in "\n\r\u0085\u2028\u2029") return from until to
    return start until afterBlock(body, end)
}

private fun textBefore(body: String, start: Int, from: Int): Int = when {
    from <= start || body[from - 1] !in "\n\r\u0085\u2028\u2029" -> from
    from - start >= 2 && body.startsWith("\r\n", from - 2) -> from - 2
    else -> from - 1
}

internal fun editorSections(body: String): List<EditorSection> {
    if (!body.contains("![") && !body.contains("[Nota vinculada](") && !body.contains("- [")) {
        return listOf(EditorSection(EditorText("start", 0, body.length)))
    }
    val occurrences = mutableMapOf<UUID, Int>()
    val sections = mutableListOf<EditorSection>()
    var taskIndex = 0
    var start = 0
    var textKey = "start"
    val literals = literalRanges(body)
    for (match in editorBlock.findAll(body)) {
        if (literals.literalAt(match.range.first)) continue
        val to = match.range.last + 1
        val range = blockRange(body, match.range.first, to)
        val from = range.first
        val end = range.last + 1
        val textEnd = textBefore(body, start, from)
        val precedingText = EditorText(textKey, start, textEnd)
        val marker = match.groups[3]
        if (marker != null) {
            sections += EditorSection(precedingText, task = EditorTask(from, end, from + 6, to, marker.value != " "))
            textKey = "after-task-${taskIndex++}"
        } else {
            val embed = match.asEmbed()
            val occurrence = (occurrences[embed.id] ?: 0) + 1
            occurrences[embed.id] = occurrence
            val key = "${embed.kind}-${embed.id}-$occurrence"
            sections += EditorSection(precedingText, EditorAttachment(key, from, end, embed))
            textKey = "after-$key"
        }
        start = end
    }
    sections += EditorSection(EditorText(textKey, start, body.length))
    return sections
}

internal fun latestPendingTasks(body: String): List<String> {
    if (!body.contains("- [ ] ")) return emptyList()
    val latest = ArrayDeque<String>(3)
    val literals = literalRanges(body)
    for (match in editorBlock.findAll(body)) {
        if (literals.literalAt(match.range.first)) continue
        if (match.groups[3]?.value != " ") continue
        val text = body.substring(match.range.first + 6, match.range.last + 1).trim()
        if (text.isEmpty()) continue
        if (latest.size == 3) latest.removeFirst()
        latest.addLast(text)
    }
    return latest.reversed()
}

internal fun noteExcerpt(body: String, limit: Int, completeLastLine: Boolean = false): String {
    // Sem blocos no prefixo, conserve a última linha inteira para interpretar a formatação.
    if (completeLastLine && limit > 0 && limit < body.length && !body.startsWith("\r\n", limit - 1)) {
        val boundary = (limit until limit + minOf(body.length - limit, 1024)).firstOrNull { body[it] == '\n' }
        if (boundary != null) {
            val prefix = body.substring(0, boundary)
            if (!prefix.contains("![") && !prefix.contains("[Nota vinculada](") && !prefix.contains("- [")) {
                return prefix.trim()
            }
        }
    }
    return if (completeLastLine && limit > 0) {
        previewExcerptAcrossBlocks(body, limit)
    } else {
        excerptAcrossSections(body, limit, completeLastLine)
    }
}

private fun previewExcerptAcrossBlocks(body: String, limit: Int): String = buildString {
    // Preserve as âncoras da linha e permita que a expressão veja a quebra fora da região.
    val blocks = editorBlock.toPattern().matcher(body)
        .useAnchoringBounds(false)
        .useTransparentBounds(true)
    var start = 0
    val literals by lazy(LazyThreadSafetyMode.NONE) { literalRanges(body) }
    var lineEnd = -1
    while (start < body.length) {
        val cutoff = start + minOf(limit - length, body.length - start)
        // Se o corte divide CRLF, confira se a próxima linha é um cartão.
        val splitBreak = cutoff > 0 && body.startsWith("\r\n", cutoff - 1)
        if (cutoff > lineEnd || splitBreak) {
            val searchFrom = if (splitBreak) cutoff + 1 else cutoff
            lineEnd = body.indexOf('\n', searchFrom).takeIf { it >= 0 } ?: body.length
        }
        blocks.region(start, lineEnd)
        var found = blocks.find()
        while (found && literals.literalAt(blocks.start())) found = blocks.find()
        if (!found) {
            append(body, start, if (splitBreak) cutoff else lineEnd)
            break
        }

        val range = blockRange(body, blocks.start(), blocks.end())
        val textEnd = textBefore(body, start, range.first)
        if (cutoff < textEnd) {
            val newline = body.indexOf('\n', cutoff)
            append(body, start, if (newline in cutoff until textEnd) newline else textEnd)
            break
        }
        append(body, start, textEnd)
        if (length >= limit) break
        if (isNotEmpty() && last() != '\n') append('\n')
        start = range.last + 1
    }
}.trim()

private fun excerptAcrossSections(body: String, limit: Int, completeLastLine: Boolean): String = buildString {
    for (section in editorSections(body)) {
        val part = section.text
        val cutoff = minOf(part.end, part.start + (limit - length))
        val end = if (completeLastLine && cutoff < part.end) {
            // A formatação é limitada à linha. Inclua o delimitador de fechamento.
            val newline = body.indexOf('\n', cutoff)
            if (newline in cutoff until part.end) newline else part.end
        } else cutoff
        append(body, part.start, end)
        if (length >= limit) break
        if (section.hasBlock && isNotEmpty() && last() != '\n') append('\n')
    }
}.trim()

internal data class PhotoSummary(val thumbnails: List<NoteEmbed> = emptyList(), val remaining: Int = 0)

internal fun featuredPhotoSummary(body: String): PhotoSummary {
    if ("![" !in body) return PhotoSummary()
    val seen = mutableSetOf<NoteEmbed>()
    val thumbnails = mutableListOf<NoteEmbed>()
    for (embed in noteEmbeds(body)) {
        if (embed.kind == EmbedKind.Image && seen.add(embed) && thumbnails.size < 3) thumbnails += embed
    }
    return PhotoSummary(thumbnails, seen.size - thumbnails.size)
}
