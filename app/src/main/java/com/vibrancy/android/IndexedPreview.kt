package com.vibrancy.android

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.text.AnnotatedString
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.UUID

internal data class PreviewStyle(val format: MarkdownFormat?, val start: Int, val end: Int)

internal data class PreviewText(val text: String, val styles: List<PreviewStyle>) {
    fun render(colors: ColorScheme) = AnnotatedString(text, styles.map {
        AnnotatedString.Range(it.format?.let { format -> emphasisStyle(format, colors) } ?: markerStyle(colors),
            it.start, it.end)
    })

    fun prefix(limit: Int): PreviewText {
        if (text.length <= limit) return this
        val clipped = text.prefix(limit)
        return PreviewText(clipped, styles.mapNotNull {
            if (it.start >= clipped.length) null else it.copy(end = minOf(it.end, clipped.length))
        })
    }

    companion object {
        fun extract(source: String, limit: Int): PreviewText {
            val spans = markdownSpans(source)
            val display = MarkdownDisplay(spans)
            val text = visibleMarkdown(source, display).prefix(limit)
            val styles = buildList {
                forEachVisibleStyle(spans, display) { format, start, end ->
                    if (start < text.length) add(PreviewStyle(format, start, minOf(end, text.length)))
                }
            }
            return PreviewText(text, styles)
        }
    }
}

private fun String.prefix(limit: Int): String {
    if (length <= limit) return this
    val end = if (this[limit].isLowSurrogate() && this[limit - 1].isHighSurrogate()) limit - 1 else limit
    return substring(0, end)
}

internal data class IndexedPreview(
    val compact: PreviewText, val expanded: PreviewText, val linked: PreviewText, val photos: PhotoSummary, val tasks: List<String>,
) {
    fun render(large: Boolean, details: Boolean, colors: ColorScheme): RecentPreview {
        val text = (if (large) expanded else compact).render(colors)
        return if (details) RecentPreview(text, photos, tasks) else RecentPreview(text)
    }

    fun encode(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            for (excerpt in listOf(compact, expanded, linked)) {
                out.writeUTF(excerpt.text)
                out.writeInt(excerpt.styles.size)
                for (style in excerpt.styles) {
                    out.writeByte(style.format?.ordinal ?: -1)
                    out.writeInt(style.start)
                    out.writeInt(style.end)
                }
            }
            out.writeInt(photos.remaining)
            out.writeByte(photos.thumbnails.size)
            for (image in photos.thumbnails) {
                out.writeLong(image.id.mostSignificantBits)
                out.writeLong(image.id.leastSignificantBits)
                out.writeUTF(image.path.orEmpty())
            }
            out.writeByte(tasks.size)
            for (task in tasks) out.writeUTF(task)
        }
    }.toByteArray()

    companion object {
        fun from(body: String): IndexedPreview {
            val largeSource = noteExcerpt(body, 640, completeLastLine = true)
            val large = PreviewText.extract(largeSource, 640)
            val linkedSource = noteExcerpt(body, 240, completeLastLine = true)
            val linked = if (linkedSource == largeSource) large.prefix(240) else PreviewText.extract(linkedSource, 240)
            val smallSource = noteExcerpt(body, 160, completeLastLine = true).substringBefore('\n')
            val small = when (smallSource) {
                linkedSource -> linked.prefix(160)
                largeSource -> large.prefix(160)
                else -> PreviewText.extract(smallSource, 160)
            }
            return IndexedPreview(small, large, linked, featuredPhotoSummary(body),
                latestPendingTasks(body).map { it.prefix(1024) })
        }

        fun decode(bytes: ByteArray): IndexedPreview = DataInputStream(ByteArrayInputStream(bytes)).use { input ->
            fun excerpt(limit: Int): PreviewText {
                val text = input.readUTF().also { require(it.length <= limit) }
                val count = input.readInt().also { require(it in 0..input.available() / 9) }
                val styles = List(count) {
                    val code = input.readByte().toInt()
                    val format = if (code == -1) null else MarkdownFormat.entries[code]
                    val start = input.readInt()
                    val end = input.readInt()
                    require(start in 0 until end && end <= text.length)
                    PreviewStyle(format, start, end)
                }
                return PreviewText(text, styles)
            }
            val compact = excerpt(160)
            val expanded = excerpt(640)
            val linked = excerpt(240)
            val remaining = input.readInt().also { require(it >= 0) }
            val photos = List(input.readUnsignedByte().also { require(it <= 3) }) {
                NoteEmbed(EmbedKind.Image, UUID(input.readLong(), input.readLong()), input.readUTF().ifEmpty { null })
            }
            val tasks = List(input.readUnsignedByte().also { require(it <= 3) }) { input.readUTF() }
            require(input.available() == 0)
            IndexedPreview(compact, expanded, linked, PhotoSummary(photos, remaining), tasks)
        }
    }
}
