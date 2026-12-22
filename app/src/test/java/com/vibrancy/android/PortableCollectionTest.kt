package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PortableCollectionTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun tableRemainsPlainAcrossEditorAndPreview() {
        val text = "| Disciplina | Nota |\n| --- | --- |\n| Marketing | 9,5 |\n| Economia | 8,0 |"
        val parser = EditorMarkdownParser()
        assertTrue(parser.parse(text).isEmpty())
        val display = MarkdownDisplay(parser.parse(text), 4, 20)
        for (i in 0..text.length) assertEquals(i, display.visibleToOriginal(display.originalToVisible(i)))
        assertFalse(editorSections(text).single().hasBlock)
        assertEquals(text, IndexedPreview.from(text).expanded.text)
        assertEquals(NoteCount.of(text), NoteCount.ofVisibleBody(text))
        assertTrue(parser.parse(text.replace("8,0", "8,1")).isEmpty())
    }

    @Test fun localChangesPreserveUnknownSyntaxAndCheckpointLayout() {
        val store = DraftStore(temp.root.toPath().resolve("pending"))
        val body = "---\r\nkey: 8\r\n---\r\n\t- item\n  - **texto** ~~outro~~\n\\* <i>Olá</i> 😀\n" +
            "~~~\n![Imagem](foto.png)\n~~~\n| x |\n|---|\n[^1]: *incompleto [[nota]]\n"
        for (prefix in listOf("", "# Nome\r\n", "# Nome\n\n", "# Título\r\n\r\n")) {
            val raw = prefix + body
            val note = Markdown.sharedNote(UUID.randomUUID(), raw, 1, "base", "a b/á")
            assertEquals(raw, Markdown.sharedBytes(note).utf8())
            val next = note.copy(body = note.body.replace("item","edição"))
            store.write(next)
            assertEquals(raw.replace("item", "edição"), Markdown.sharedBytes(store.read()!!).utf8())
            assertFalse(editorSections(next.body).any { it.hasBlock })
        }
    }

    @Test fun pathsCannotEscapeAndMovesOnlyTouchRecognizedLinks() {
        val text = "![A](../foto%20azul.png) [x](nota.md#fim)\r\n"
        val literal = "`[x](nota.md)`\n~~~kt\n[x](nota.md)\n~~~\n\\[x](nota.md)\n![a](https://example.org/a.jpg)\n"
        val next = rebaseLinks(text + literal, "A/origem.md","destino.md") { it }
        assertEquals("![A](foto%20azul.png) [x](A/nota.md#fim)\r\n" + literal, next)
        assertNull(resolvePath("A/doc.md", "../../x.jpg"))
        assertNull(resolvePath("doc.md", "%2E%2E%2Ffoto.jpg"))
        assertNull(resolvePath("doc.md", "file:///a.jpg"))
        val path = "Pasta +/Olá # (1).png"
        assertEquals(path, resolvePath("A/B/c.md", relativePath("A/B/c.md",path)))
        assertEquals("../../foto.jpg", editorSections("![Exemplo](../../foto.jpg)").first().attachment!!.embed.path)
    }

    @Test fun metadataAndLiteralHtmlSurviveRelocation() {
        val raw = "---\r\nref: [x](alvo.md)\r\n---\r\n<pre>\n[x](alvo.md)\n</pre>\n<!-- [x](alvo.md) -->\n"
        assertEquals(raw, rebaseLinks(raw, "a.md", "B/a.md") { it })
        val image = "![Flor](../attachments/a.png)\r\n"
        assertEquals(image.length, editorSections(image).last().text.start)
    }

    private fun zip(vararg entries: Pair<String, String>) = temp.newFile().toPath().also { file ->
        ZipOutputStream(Files.newOutputStream(file)).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(data.toByteArray())
                zip.closeEntry()
            }
        }
    }

    @Test fun restoredLinksUseTheSameFilesInReaderAndRecentesWithoutRewritingMarkdown() {
        val ref = "![foto](attachments/foto%20azul.png)"
        val body = "antes😀${ref}depois\r\n  $ref  \r\n![outra](local.jpg)\r\n"
        val raw = "# Teste\r\n\r\n$body"
        val source = "Pasta/n.md"
        val archive = zip(source to raw, "attachments/foto azul.png" to "raiz", "Pasta/local.jpg" to "vizinha")
        val plan = inspectZip(archive, emptyMap()) { _, _ -> }
        assertEquals(0, plan.unresolvedImages)
        val files = mutableMapOf<String, String>()
        restoreZip(archive, plan, {}, { name, bytes -> files[name] = bytes.utf8() }) { _, _ -> }
        val note = Markdown.sharedNote(UUID.randomUUID(), files.getValue(source), 1, "rev", "Pasta")
        assertEquals(raw, Markdown.sharedBytes(note).utf8())
        val sections = editorSections(note.body)
        val blocks = sections.mapNotNull { it.attachment }
        assertEquals(listOf("raiz", "raiz", "vizinha"),
            blocks.map { imagePaths(source, it.embed.reference)?.find(files::get) })
        val preview = IndexedPreview.decode(IndexedPreview.from(body).encode())
        assertEquals(blocks.map { it.embed }.distinct(), preview.photos.thumbnails)
        assertFalse(preview.expanded.text.contains("!["))
        assertEquals(listOf("antes😀", "depois", "", ""), sections.map { body.substring(it.text.start, it.text.end) })
        assertEquals(body.replaceFirst(ref, ""), body.removeRange(blocks.first().start, blocks.first().end))
        assertEquals("  $ref  \r\n", body.substring(blocks[1].start, blocks[1].end))
        val edited = note.copy(body = body.replaceRange(0, sections.first().text.end, "troca"))
        assertEquals(raw.replace("antes😀", "troca"), Markdown.sharedBytes(edited).utf8())
    }

    @Test fun fallbackIsLimitedToDirectAttachmentsAndPreservesRelativePriority() {
        val source = "A/B/n.md"
        val ref = "attachments/a+b.png"
        val files = mapOf(ref to "raiz", "A/B/$ref" to "local")
        val paths = requireNotNull(imagePaths(source, ref))
        assertEquals("local", paths.find(files::get))
        assertEquals("raiz", paths.find(mapOf(ref to "raiz")::get))
        for (other in listOf("a+b.png", "./$ref", "../$ref", "attachments/../$ref",
            "attachments/x%2F..%2Fa+b.png", "../../../$ref", "/$ref", "https://host/$ref")) {
            assertNull(other, imagePaths(source, other)?.find(mapOf(ref to "raiz")::get))
        }
        val link = "![foto]($ref)"
        assertEquals("![foto](../attachments/a%2Bb.png)", rebaseLinks(link, source, "D/n.md") { it.takeIf { it == ref } })
        assertEquals(link, rebaseLinks(link, source, source) { it.takeIf { it == ref } })
    }

    @Test fun missingLinksAreReportedBeforeImportWithoutCountingLiteralExamples() {
        val link = "![foto](attachments/ausente.png)"
        val text = "antes $link depois\n\\$link\n`$link`\n    $link\n~~~\n$link\n~~~\n![url](https://host/i.jpg)"
        val archive = zip("Pasta/n.md" to text)
        assertEquals(2, inspectZip(archive, emptyMap()) { _, _ -> }.unresolvedImages)
        assertEquals(2, inspectZip(archive, mapOf("attachments/ausente.png" to false)) { _, _ -> }.unresolvedImages)
        assertEquals(2, inspectZip(archive, mapOf("Pasta/n.md" to false)) { _, _ -> }.unresolvedImages)
        assertEquals(1, editorSections(text).count { it.attachment != null })
        assertEquals(1, noteEmbeds(text).count())
    }

    @Test fun androidMarkerInManualBackupIsNotAUserFileOrConflict() {
        val marker = "Vibrancy/attachments/.nomedia"
        val note = "Vibrancy/Pasta/n.md"
        val image = "Vibrancy/attachments/a.jpg"
        val file = zip(marker to "timestamp", note to "![Foto](../attachments/a.jpg)", image to "image")
        val plan = inspectZip(file, mapOf(marker to false)) { _, _ -> }
        assertEquals(0, plan.unresolvedImages)
        assertEquals(1, plan.images)
        assertTrue(plan.conflicts.isEmpty())
        val restored = mutableListOf<String>()
        restoreZip(file, plan, {}, { path, _ -> restored.add(path) }) { _, _ -> }
        assertEquals(listOf(image, note), restored)
        for ((path, data) in listOf(".nomedia" to "", "A/.nomedia" to "", marker to "x".repeat(4097))) {
            assertThrows(IOException::class.java) { inspectZip(zip(path to data), emptyMap()) { _, _ -> } }
        }
    }

    @Test fun importSkipsExistingFilesAndCollidingSubtrees() {
        val file = zip("A/B/n.md" to "um", "outra.md" to "dois", "Livre.md" to "3", "Vazia/" to "")
        val plan = inspectZip(file,mapOf("a" to false, "OUTRA.md" to false)) { _, _ -> }
        val files = mutableListOf<String>()
        restoreZip(file,plan,{files += it},{ name, _ -> files += name }) { _, _ -> }
        assertEquals(listOf("Vazia","Livre.md"),files)
    }

    @Test fun unsafeArchivesAreRejectedBeforeRestoring() {
        for (name in listOf("../x.md","/x.md","A/../../x.md","C:/x.md","a\\b.md","a//x.md","a.apk","x.MD","e\u0301.md","x.md/a.md")) {
            val file = zip("x.md" to "", "é.md" to "", name to "")
            assertThrows(name, IOException::class.java) { inspectZip(file, emptyMap()) { _, _ -> } }
        }
        for (corruption in listOf("link","truncate","crc")) {
            val file = zip("x.md" to "conteúdo")
            val bytes = Files.readAllBytes(file)
            val central = bytes.size - 22 - 46 - 4
            when (corruption) {
                "link" -> bytes[central + 41] = 0xa0.toByte()
                "crc" -> bytes[central + 16] = bytes[central + 16].inc()
            }
            Files.write(file, if (corruption == "truncate") bytes.copyOf(bytes.size - 8) else bytes)
            assertThrows(corruption, IOException::class.java) { inspectZip(file,emptyMap()) { _, _ -> } }
        }
    }

    @Test fun oldFlatExportAndInterruptedRestore() {
        val id = UUID.randomUUID()
        val zip = zip("$id.md" to "![Imagem](attachments/$id.jpg)", "attachments/$id.jpg" to "bytes")
        val existing = mutableMapOf<String,Boolean>()
        val first = inspectZip(zip,existing) { _, _ -> }
        assertThrows(IOException::class.java) {
            restoreZip(zip,first,{existing[it]=true},{ path, _ ->
                if (path.isNotePath()) throw IOException("sem espaço")
                existing[path] = false
            }) { _, _ -> }
        }
        val second = inspectZip(zip,existing) { _, _ -> }
        assertEquals(setOf("attachments/$id.jpg"),second.conflicts)
        assertEquals(first.bytes - 5L, second.remainingBytes)
        restoreZip(zip,second,{}, { path, _ -> assertEquals("$id.md",path); existing[path] = false }) { _, _ -> }
        assertEquals(3, existing.size)
    }

    @Test fun importedRootFallbackCannotBeShadowed() {
        val root = "attachments/a.png"
        val archive = zip("A/n.md" to "![]($root)", root to "original")
        val existing = mapOf("A/$root" to false)
        val plan = inspectZip(archive, existing) { _, _ -> }
        assertEquals(0, plan.unresolvedImages)
        assertThrows(IOException::class.java) { checkRestore(plan, existing) { "outro" } }
        val retry = inspectZip(archive, existing + ("A/n.md" to false)) { _, _ -> }
        assertThrows(IOException::class.java) {
            checkRestore(retry, existing + ("A/n.md" to false)) { retry.hashes.getValue(it) }
        }
    }
}
