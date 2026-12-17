package com.vibrancy.android

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.AnnotatedString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import java.util.UUID
import kotlin.random.Random

class RecentPreviewTest {
    private val colors = lightColorScheme()
    private val image = "![Imagem](attachments/00000000-0000-0000-0000-000000000001.jpg)"

    @Test fun indexedPhotosMatchReaderAcrossNestedFoldersAndRepeatedLinks() {
        val refs = listOf("../attachments/a%20b.jpg", "local.png", "local.png", "x.webp", "y.jpg")
        val body = refs.joinToString("\n") { "![foto]($it)" }
        val sections = EditorSectionIndex().parse(body)
        val photos = IndexedPreview.decode(IndexedPreview.from(body).encode()).photos
        assertEquals(refs, sections.mapNotNull { it.attachment?.embed?.path })
        assertEquals(refs.distinct().take(3), photos.thumbnails.map { it.path })
        assertEquals(1, photos.remaining)
        assertEquals(listOf("attachments/a b.jpg", "p/local.png", "p/x.webp"),
            photos.thumbnails.map { resolvePath("p/nota.md", requireNotNull(it.path)) })
    }

    @Test fun previewCacheKeysInvalidateOnChangeAndSkipUnknownStamps() {
        val cache = AttachmentPreviews(java.io.File("synthetic"))
        val target = cache.target("a", 1, 2)
        assertNull(cache.target("a", 0, 2))
        assertNull(cache.target("a", 1, 0))
        assertEquals(4, setOf(target, cache.target("a", 2, 2), cache.target("a", 1, 3),
            cache.target("b", 1, 2)).size)
    }

    @Test fun normalCutoffRetainsClosingMarkupWithAnAttachmentLaterInTheNote() {
        val line = "**uma linha formatada**"
        val source = "$line\nmais texto\n$image"
        assertEquals(line, noteExcerpt(source, 12, completeLastLine = true))
        assertEquals(
            renderMarkdownInReadingMode(line, colors).subSequence(0, 12),
            renderMarkdownExcerpt(source, 12, firstLineOnly = true, colors),
        )
    }

    @Test fun earlyAttachmentAndTaskDoNotLeakIntoTheExcerpt() {
        val source = "$image\n- [ ] tarefa\n**conteúdo**\nmais texto"
        assertEquals("conteúdo", renderMarkdownExcerpt(source, 8, firstLineOnly = true, colors).text)
        assertEquals(listOf("tarefa"), latestPendingTasks(source))
    }

    @Test fun longLineKeepsFormattingThatClosesBeyondTheFastPath() {
        val plain = "palavra ".repeat(2000).trimEnd()
        val source = "**$plain**\nrestante"
        val expected = renderMarkdownInReadingMode("**$plain**", colors).subSequence(0, 160)
        assertEquals(expected, renderMarkdownExcerpt(source, 160, firstLineOnly = true, colors))
    }

    @Test fun incrementalCutoffMatchesTheFullSectionScan() {
        val random = Random(1391)
        val linkedNote = "[Nota vinculada](00000000-0000-0000-0000-000000000002.md)"
        val lines = listOf(
            image, "  $image  ", "a${image}b", "$image$image", "a\r\n$image\r", linkedNote, "- [ ] pendente", "- [x] concluída", "", " ",
            "antes do marcador", "**texto** e _emoji 😀_", "<u>formatado</u>",
            "um marcador malformado ![Imagem](arquivo)", "fim\r", "- [ ] tarefa\r",
            "texto\u2028- [ ] tarefa após separador Unicode", "x".repeat(1500),
        )
        repeat(2000) {
            val body = List(random.nextInt(1, 25)) { lines.random(random) }.joinToString("\n")
            val limit = listOf(1, 2, 6, 15, 80, 160, 640).random(random)
            assertEquals("limite=$limit corpo=${body.take(120)}", fullScanExcerpt(body, limit),
                noteExcerpt(body, limit, completeLastLine = true))
        }
    }

    private fun fullScanExcerpt(body: String, limit: Int): String = buildString {
        for (section in editorSections(body)) {
            val part = section.text
            val cutoff = minOf(part.end, part.start + limit - length)
            val newline = if (cutoff < part.end) body.indexOf('\n', cutoff) else -1
            val end = if (newline in cutoff until part.end) newline else part.end
            append(body, part.start, end)
            if (length >= limit) break
            if (section.hasBlock && isNotEmpty() && last() != '\n') append('\n')
        }
    }.trim()

    @Test fun cacheSeparatesRevisionsAndKeepsMostRecentlyUsedEntry() {
        val cache = RecentPreviewCache(capacity = 2)
        val key = RecentPreviewCache.Key(UUID.randomUUID(), "first", false, false, colors)
        val other = key.copy(id = UUID.randomUUID())
        val updated = key.copy(revision = "second")
        val original = RecentPreview(AnnotatedString("primeira versão"))
        cache[key] = original
        cache[other] = RecentPreview(AnnotatedString("outra nota"))
        assertNull(cache[updated])
        assertNull(cache[key.copy(expanded = true)])
        assertNull(cache[key.copy(includeDetails = true)])
        assertNull(cache[key.copy(colors = lightColorScheme())])
        assertSame(original, cache[key])
        cache[updated] = RecentPreview(AnnotatedString("segunda versão"))
        assertNull(cache[other])
        assertSame(original, cache[key])
        assertEquals("segunda versão", cache[updated]?.text?.text)
    }
}
