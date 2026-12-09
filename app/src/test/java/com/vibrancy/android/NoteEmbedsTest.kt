package com.vibrancy.android

import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class NoteEmbedsTest {
    @Test fun insertsDurableRelativeReferencesWithoutLosingText() {
        val id = UUID.randomUUID()
        val image = NoteEmbed(EmbedKind.Image, id)
        val edit = requireNotNull(insertEmbed("Antes /depois", 6, image))
        assertEquals("Antes \n![Imagem](attachments/$id.jpg)\ndepois", edit.text)
        assertEquals("depois", edit.text.substring(edit.cursor))
        assertEquals(listOf(image), noteEmbeds(edit.text).toList())
    }

    @Test fun recognizesLocalNoteLinkAndIgnoresExternalImage() {
        val note = NoteEmbed(EmbedKind.Note, UUID.randomUUID())
        val text = requireNotNull(insertEmbed("/", 0, note)).text
        assertEquals(listOf(note), noteEmbeds("$text![Imagem](https://example.com/photo.jpg)").toList())
        assertNull(insertEmbed("texto", 0, note))
    }
}
