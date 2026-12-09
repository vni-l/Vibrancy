package com.vibrancy.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class EmbeddedEditorTest {
    @Test fun sectionsKeepSourceRangesAndPlaceCursorAfterInsertion() {
        val image = NoteEmbed(EmbedKind.Image, UUID.randomUUID())
        val insertion = requireNotNull(insertEmbed("Acima /Abaixo", 6, image))
        val sections = editorSections(insertion.text)
        assertEquals(listOf("Acima ", "Abaixo"), sections.map { insertion.text.substring(it.text.start, it.text.end) })
        val attachment = requireNotNull(sections.first().attachment)
        assertEquals(image, attachment.embed)
        assertEquals(insertion.cursor, sections.last().text.start)
        assertEquals(insertion.cursor, attachment.end)
        assertEquals("Acima \nAbaixo", noteExcerpt(insertion.text, 100))
        assertEquals("Acima \nAbaixo", insertion.text.removeRange(attachment.start, attachment.end))
    }

    @Test fun repeatedReferencesHaveUniqueKeysAndEndWithAnEditableSection() {
        val note = NoteEmbed(EmbedKind.Note, UUID.randomUUID())
        val ref = requireNotNull(insertEmbed("/", 0, note)).text
        val sections = editorSections(ref + ref.trimEnd())
        assertEquals(3, sections.size)
        assertEquals(3, sections.map { it.text.key }.distinct().size)
        assertEquals(2, sections.mapNotNull { it.attachment?.key }.distinct().size)
        assertEquals(sections.last().text.start, sections.last().text.end)
        assertNull(editorSections("Literal: ${ref.trimEnd()}").single().attachment)
    }

    @Test fun firstThreePhotosAndOverflowAreDistinctAndIgnoreNoteLinks() {
        val photos = (1..5).map { NoteEmbed(EmbedKind.Image, UUID.randomUUID()) }
        val link = NoteEmbed(EmbedKind.Note, UUID.randomUUID())
        val body = (photos + link + photos[1]).joinToString("") { requireNotNull(insertEmbed("/", 0, it)).text }
        assertEquals(PhotoSummary(photos.take(3), remaining = 2), featuredPhotoSummary(body))
        assertEquals(PhotoSummary(), featuredPhotoSummary("Sem fotos"))
    }
}
