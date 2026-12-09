package com.local.notedesk.android

import java.util.UUID

internal enum class EmbedKind { Image, Note }
internal data class NoteEmbed(val kind: EmbedKind, val id: UUID)

private const val UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private val embedPattern = Regex("!\\[Imagem]\\(attachments/($UUID_PATTERN)\\.jpg\\)|\\[Nota vinculada]\\(($UUID_PATTERN)\\.md\\)")

internal fun noteEmbeds(text: String): Sequence<NoteEmbed> = embedPattern.findAll(text).map {
    val image = it.groups[1]?.value
    NoteEmbed(if (image != null) EmbedKind.Image else EmbedKind.Note, UUID.fromString(image ?: it.groupValues[2]))
}

internal fun insertEmbed(text: String, slash: Int, embed: NoteEmbed): MarkdownInsertion? {
    if (text.getOrNull(slash) != '/') return null
    val reference = when (embed.kind) {
        EmbedKind.Image -> "![Imagem](attachments/${embed.id}.jpg)"
        EmbedKind.Note -> "[Nota vinculada](${embed.id}.md)"
    }
    val prefix = if (slash > 0 && text[slash - 1] != '\n') "\n" else ""
    val inserted = "$prefix$reference\n"
    return MarkdownInsertion(text.replaceRange(slash, slash + 1, inserted), slash + inserted.length)
}

private val taskPattern = """- \[([ xX])\] ([^\r\n]*)"""
private val editorBlock = Regex("^(?:${embedPattern.pattern}|$taskPattern)(?=\n|$)", RegexOption.MULTILINE)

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
            body.indexOf("![Imagem](", tail.start) < 0 && body.indexOf("[Nota vinculada](", tail.start) < 0 &&
            body.indexOf("- [", tail.start) < 0
        ) {
            if (body.length == previous.length) sections else
                sections.dropLast(1) + EditorSection(tail.copy(end = body.length))
        } else editorSections(body)
        previous = body
        return sections
    }
}

internal fun editorSections(body: String): List<EditorSection> {
    if (!body.contains("![Imagem](") && !body.contains("[Nota vinculada](") && !body.contains("- [")) {
        return listOf(EditorSection(EditorText("start", 0, body.length)))
    }
    val occurrences = mutableMapOf<NoteEmbed, Int>()
    val sections = mutableListOf<EditorSection>()
    var taskIndex = 0
    var start = 0
    var textKey = "start"
    for (match in editorBlock.findAll(body)) {
        val from = match.range.first
        val to = match.range.last + 1
        val end = if (body.getOrNull(to) == '\n') to + 1 else to
        val textEnd = if (from > start) from - 1 else from
        val precedingText = EditorText(textKey, start, textEnd)
        val marker = match.groups[3]
        if (marker != null) {
            sections += EditorSection(precedingText, task = EditorTask(from, end, from + 6, to, marker.value != " "))
            textKey = "after-task-${taskIndex++}"
        } else {
            val image = match.groups[1]?.value
            val embed = NoteEmbed(if (image != null) EmbedKind.Image else EmbedKind.Note, UUID.fromString(image ?: match.groupValues[2]))
            val occurrence = (occurrences[embed] ?: 0) + 1
            occurrences[embed] = occurrence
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
    for (match in editorBlock.findAll(body)) {
        if (match.groups[3]?.value != " ") continue
        val text = body.substring(match.range.first + 6, match.range.last + 1).trim()
        if (text.isEmpty()) continue
        if (latest.size == 3) latest.removeFirst()
        latest.addLast(text)
    }
    return latest.reversed()
}

internal fun noteExcerpt(body: String, limit: Int, completeLastLine: Boolean = false): String {
    // With no embedded block through the cutoff, the rest of the note cannot affect this excerpt.
    // Keep the complete cutoff line so its Markdown delimiters can still be interpreted.
    if (completeLastLine && limit > 0 && limit < body.length) {
        val boundary = (limit until limit + minOf(body.length - limit, 1024)).firstOrNull { body[it] == '\n' }
        if (boundary != null) {
            val prefix = body.substring(0, boundary)
            if (!prefix.contains("![Imagem](") && !prefix.contains("[Nota vinculada](") && !prefix.contains("- [")) {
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
    // Keep real line anchors and allow the lookahead to see the newline just outside the region.
    val blocks = editorBlock.toPattern().matcher(body)
        .useAnchoringBounds(false)
        .useTransparentBounds(true)
    var start = 0
    var lineEnd = -1
    while (start < body.length) {
        val cutoff = start + minOf(limit - length, body.length - start)
        if (cutoff > lineEnd) {
            lineEnd = body.indexOf('\n', cutoff).takeIf { it >= 0 } ?: body.length
        }
        var candidate = start
        while (candidate < lineEnd) {
            val first = body[candidate]
            if ((first == '!' || first == '[' || first == '-') &&
                blocks.region(candidate, lineEnd).lookingAt()
            ) break
            // The multiline regex also recognizes Unicode line separators and CR.
            do {
                val char = body[candidate++]
            } while (candidate < lineEnd && char != '\n' && char != '\r' &&
                char != '\u0085' && char != '\u2028' && char != '\u2029')
        }
        if (candidate == lineEnd) {
            append(body, start, lineEnd)
            break
        }

        val blockStart = blocks.start()
        val textEnd = if (blockStart > start) blockStart - 1 else blockStart
        if (cutoff < textEnd) {
            val newline = body.indexOf('\n', cutoff)
            append(body, start, if (newline in cutoff until textEnd) newline else textEnd)
            break
        }
        append(body, start, textEnd)
        if (length >= limit) break
        if (isNotEmpty() && last() != '\n') append('\n')
        start = blocks.end()
        if (body.getOrNull(start) == '\n') start++
    }
}.trim()

private fun excerptAcrossSections(body: String, limit: Int, completeLastLine: Boolean): String = buildString {
    for (section in editorSections(body)) {
        val part = section.text
        val cutoff = minOf(part.end, part.start + (limit - length))
        val end = if (completeLastLine && cutoff < part.end) {
            // Markdown spans in the editor are line-local. Keep the closing delimiter for parsing.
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
    if ("![Imagem](" !in body) return PhotoSummary()
    val seen = mutableSetOf<UUID>()
    val thumbnails = mutableListOf<NoteEmbed>()
    for (embed in noteEmbeds(body)) {
        if (embed.kind == EmbedKind.Image && seen.add(embed.id) && thumbnails.size < 3) thumbnails += embed
    }
    return PhotoSummary(thumbnails, seen.size - thumbnails.size)
}
