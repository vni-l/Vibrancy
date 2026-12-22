package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.nio.file.attribute.FileTime
import java.util.UUID
import java.util.zip.ZipFile
import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateSafetyTest {
    @get:Rule val temp = TemporaryFolder()
    private val root get() = temp.root.toPath()
    private val store get() = NoteStore(root.resolve("notes"))
    private val drafts get() = DraftStore(root.resolve("pending-note"))
    private val photos get() = root.resolve("attachments")
    private val photo = UUID.randomUUID()
    private val reference get() = "![Imagem](attachments/$photo.jpg)"

    @Test fun staleEditCanBeRecoveredAfterInterruptionWithBothIdentities() {
        val original = store.save(Note(title = "Página", body = "inicial"))
        val newer = store.save(original.copy(body = "em disco"))
        val edit = original.copy(body = "no editor")
        assertThrows(NoteConflict::class.java) { store.save(edit) }
        val copy = drafts.fork(edit)
        assertNotEquals(original.id, copy.id)
        store.save(requireNotNull(drafts.read()))
        val saved = store.list().notes.associateBy { it.id }
        assertEquals(newer.body, saved.getValue(original.id).body)
        assertEquals(edit.body, saved.getValue(copy.id).body)
    }

    @Test fun identicalCheckpointSkipsSecondWriteAndClearInvalidatesCache() {
        val journal = drafts
        val note = Note(body = "teste")
        journal.write(note)
        val file = root.resolve("pending-note")
        Files.setLastModifiedTime(file, FileTime.fromMillis(2000))
        journal.write(note.copy())
        assertEquals(2000L, Files.getLastModifiedTime(file).toMillis())
        journal.clear()
        journal.write(note)
        assertEquals(note, journal.read())
    }

    @Test fun oldOrphanNeedsGracePeriodAndFreshScanIncludingDraftAndSharedLinks() {
        Files.createDirectories(photos)
        val file = Files.write(photos.resolve("$photo.jpg"), byteArrayOf(3))
        val marker = photos.resolve(".$photo.jpg.unreferenced")
        val first = store.save(Note(body = reference))
        val second = store.save(Note(body = "![legenda](attachments/$photo.jpg)"))
        store.delete(first)
        maintainAttachments(photos, store, drafts)
        assertFalse(Files.exists(marker))
        store.delete(second)
        maintainAttachments(photos, store, drafts)
        assertTrue(Files.exists(marker))
        maintainAttachments(photos, store, drafts)
        assertTrue(Files.exists(file))
        Files.setLastModifiedTime(marker, FileTime.fromMillis(1))
        drafts.write(Note(body = reference))
        maintainAttachments(photos, store, drafts)
        assertFalse(Files.exists(marker))
        assertTrue(Files.exists(file))
        drafts.clear()
        maintainAttachments(photos, store, drafts)
        Files.setLastModifiedTime(marker, FileTime.fromMillis(1))
        val broken = Files.write(store.directory.resolve("${UUID.randomUUID()}.md"), byteArrayOf(-1))
        assertThrows(IOException::class.java) { maintainAttachments(photos, store, drafts) }
        assertTrue(Files.exists(file))
        Files.delete(broken)
        val unknown = Files.write(photos.resolve("original.jpg"), byteArrayOf(5))
        maintainAttachments(photos, store, drafts)
        assertFalse(Files.exists(file))
        assertTrue(Files.exists(unknown))
    }

    @Test fun interruptingMaintenanceToOpenEditorKeepsExpiredCandidates() {
        Files.createDirectories(photos)
        val file = Files.write(photos.resolve("$photo.jpg"), byteArrayOf(7))
        val marker = Files.createFile(photos.resolve(".$photo.jpg.unreferenced"))
        Files.setLastModifiedTime(marker, FileTime.fromMillis(1))
        store.save(Note(body = "linha 1\nlinha 2"))
        var checks = 0
        assertThrows(kotlinx.coroutines.CancellationException::class.java) {
            maintainAttachments(photos, store, drafts) {
                if (++checks == 2) throw kotlinx.coroutines.CancellationException()
            }
        }
        assertTrue(Files.exists(file))
        assertTrue(Files.exists(marker))
    }

    @Test fun archiveRejectsUnreadableSourcesAndDeduplicatesSharedImages() {
        val first = store.save(Note(body = reference))
        val raw = "# Título\r\n\r\n![Descrição própria](attachments/$photo.jpg)\r\n"
        Files.write(store.directory.resolve("${first.id}.md"), raw.toByteArray())
        store.save(Note(title = "Outra", body = "![Outra legenda](attachments/$photo.jpg)"))
        val broken = Files.write(store.directory.resolve("${UUID.randomUUID()}.md"), byteArrayOf(-1))
        val zip = root.resolve("export.zip")
        assertThrows(java.io.IOException::class.java) {
            prepareArchive(zip, store, photos, "test", CollectionFormat.Space)
        }
        Files.createDirectories(photos)
        Files.write(photos.resolve("$photo.jpg"), byteArrayOf(7))
        Files.delete(broken)
        assertFalse(prepareArchive(zip, store, photos, "test", CollectionFormat.Space).partial)
        ZipFile(zip.toFile()).use { archive ->
            assertEquals(5, archive.size())
            assertArrayEquals(raw.toByteArray(), archive.getInputStream(archive.getEntry("${first.id}.md")).readBytes())
            assertArrayEquals(byteArrayOf(7), archive.getInputStream(archive.getEntry("attachments/$photo.jpg")).readBytes())
        }
    }

    @Test fun largeFormattedPageWithPhotoSurvivesEditingAndPortableExport() {
        val line = "Leitura **forte** e <u>sublinhada</u> com ação e 🌿.\n"
        val half = line.repeat(1400)
        val initial = half + "/" + half
        assertTrue(initial.length > 100_000)
        val parser = EditorMarkdownParser()
        parser.parse(initial)
        val updated = requireNotNull(insertEmbed(initial, half.length, NoteEmbed(EmbedKind.Image, photo))).text
        val index = EditorSectionIndex()
        assertEquals(1, index.parse(updated).count { it.attachment != null })
        for (body in listOf(updated + "a", updated + "b", updated + "\n- [ ] tarefa", updated, initial)) {
            assertEquals(editorSections(body), index.parse(body))
        }
        val marked = requireNotNull(insertMarkdown(updated + "/", updated.length, MarkdownFormat.Strike))
        val typed = marked.text.replaceRange(marked.cursor, marked.cursor, "fim")
        val spans = parser.parse(typed)
        val display = MarkdownDisplay(spans)
        val rendered = presentMarkdown(typed, spans, display, androidx.compose.material3.lightColorScheme())
        assertTrue(rendered.text.endsWith("fim"))
        assertFalse(rendered.text.contains("**"))
        val plain = requireNotNull(removeDeletedMarkup(typed, spans, typed.length, typed.length,
            typed.dropLast(1), typed.lastIndex)).text
        assertEquals(updated + "fim", plain)
        val note = store.save(Note(title = "Extensa", body = plain))
        assertEquals(plain, store.list().notes.single().body)
        Files.createDirectories(photos)
        val imageFile = photos.resolve("$photo.jpg").toFile()
        javax.imageio.ImageIO.write(java.awt.image.BufferedImage(12, 8, java.awt.image.BufferedImage.TYPE_INT_RGB), "jpg", imageFile)
        val jpeg = imageFile.readBytes()
        val zip = root.resolve("externo.zip")
        assertFalse(prepareArchive(zip, store, photos, "test", CollectionFormat.Space).partial)
        ZipFile(zip.toFile()).use { archive ->
            assertEquals("# Extensa\n\n" + plain, archive.getInputStream(archive.getEntry("${note.id}.md")).bufferedReader(Charsets.UTF_8).readText())
            assertArrayEquals(jpeg, archive.getInputStream(archive.getEntry("attachments/$photo.jpg")).readBytes())
        }
    }

    @Test fun incrementalFormattingAgreesWithFullParseAcrossLineEdits() {
        val parser = EditorMarkdownParser()
        val random = Random(707)
        var text = ("# Título **A**\r\n> Texto <u>🌿</u> e `x`\n").repeat(100)
        val ordering = compareBy(MarkdownSpan::start, MarkdownSpan::end, MarkdownSpan::format)
        val samples = listOf("\n", "", "~~novo~~", "\n**outra linha**\n", "*", "🌿")
        repeat(120) { i ->
            val spans = parser.parse(text)
            assertEquals(markdownSpans(text).sortedWith(ordering), spans.sortedWith(ordering))
            val start = when (i % 4) { 0 -> 0; 1 -> text.length; else -> random.nextInt(text.length) }
            val end = minOf(text.length, start + random.nextInt(20))
            text = text.replaceRange(start, end, samples.random(random))
        }
    }
}
