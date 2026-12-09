package com.vibrancy.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class NoteCountTest {
    @Test fun countsTextWithoutHiddenDelimitersOrGeneratedListGlyphs() {
        assertEquals(NoteCount(3, 13), NoteCount.ofVisibleBody("- **ação** abe@ ~~fim~~"))
        assertEquals(NoteCount(1, 7), NoteCount.ofVisibleBody("**abcde"))
    }

    @Test fun countsTaskDescriptionsButNotAttachmentsOrCheckboxes() {
        val id = "00000000-0000-0000-0000-000000000001"
        val body = "# Título\n![Imagem](attachments/$id.jpg)\n- [ ] tarefa aberta\n" +
            "[Nota vinculada]($id.md)\n- [x] feita\nfim"
        assertEquals(NoteCount(5, 30), NoteCount.ofVisibleBody(body))
        assertEquals(NoteCount(0, 0), NoteCount.ofVisibleBody("![Imagem](attachments/$id.jpg)"))
    }

    @Test fun wordsRequireALetterWhileSpacesAndSymbolsCountAsCharacters() {
        assertEquals(NoteCount(2, 15), NoteCount.ofVisibleBody("abe@ @@@ 123 𐐀🌿"))
    }

    @Test fun unchangedBodyReusesTheCompletedSnapshot() {
        val cached = NoteCountSnapshot.of("Café **quente**")
        assertSame(cached, cached.update(cached.body))
    }

    @Test fun updatesWholeChangedLinesWhenWordsAndMarkdownChangeAtTheBoundary() {
        var cached = NoteCountSnapshot.of("Antes\nCafé **quente\nDepois")
        for (body in listOf(
            "Antes\nCafé **quente**\nDepois",
            "Antes\nCafé**quente**\nDepois",
            "Antes\nCafé **quente**Depois",
            "Antes\nCafé 🌿 **quente**\nDepois\n",
            "",
            "Um fim",
        )) {
            cached = cached.update(body)
            assertEquals(body, NoteCount.ofVisibleBody(body), cached.count)
        }
    }

    @Test fun updatesTextAndKeepsTheExactCountWhenTasksOrAttachmentsChange() {
        val image = "![Imagem](attachments/00000000-0000-0000-0000-000000000001.jpg)"
        var cached = NoteCountSnapshot.of("$image\n**Começo**\nMais texto\n- [ ] tarefa")
        for (body in listOf(
            "$image\n**Começo**\nMais texto longo\n- [ ] tarefa",
            "$image\n**Começo**\nMais texto longo\n- [x] outra tarefa",
            "$image\n- [x] outra tarefa",
            "$image\n",
            "$image\nCafé",
            "Café",
        )) {
            cached = cached.update(body)
            assertEquals(body, NoteCount.ofVisibleBody(body), cached.count)
        }
    }
}
