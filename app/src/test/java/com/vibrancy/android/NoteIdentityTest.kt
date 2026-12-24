package com.vibrancy.android

import java.io.IOException
import java.util.Properties
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class NoteIdentityTest {
    private val id = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private fun scan(paths: List<String>, bindings: Map<String, String> = emptyMap(), bytes: String = "same") =
        identifyNotes("tree", paths, bindings) { revision(bytes.toByteArray()) }

    @Test fun noWinnerEvenAfterRestartOrReverseOrder() {
        val paths = listOf("b/$id.md", "$other.md", "a/$id.md", "c/$id.md")
        val result = scan(paths)
        assertEquals(result, scan(paths.reversed(), bytes = "changed"))
        assertEquals(3, result.values.count { it.origin == IdentityOrigin.Conflict })
        assertEquals(other, result.getValue("$other.md").id)
        assertThrows(IOException::class.java) { checkIdentities(result) }
    }

    @Test fun bindingsNeedEvidenceAndCannotOverrideCanonicalNames() {
        val old = scan(listOf("a.md")).getValue("a.md")
        assertEquals(IdentityOrigin.Path, old.origin)
        val path = "folder/a.md"
        assertNotEquals(old.id, scan(listOf(path)).getValue(path).id)
        val alias = mapOf(path to old.id.toString())
        val confirmed = alias + ("/hash/$path" to revision("same".toByteArray()))
        assertEquals(Identity(old.id, IdentityOrigin.Binding), scan(listOf(path), confirmed)[path])
        assertEquals(IdentityOrigin.Conflict, scan(listOf(path), alias)[path]?.origin)
        assertEquals(IdentityOrigin.Conflict, scan(listOf(path), confirmed, "changed")[path]?.origin)
        assertEquals(IdentityOrigin.Conflict, scan(listOf("a.md"), mapOf("/retired/a.md" to old.id.toString()))["a.md"]?.origin)
        assertTrue(scan(listOf("$id.md", "$other.md"), mapOf("$id.md" to other.toString()))
            .values.all { it.origin == IdentityOrigin.Conflict })
    }

    @Test fun ordinaryInventoryDoesNotReadMarkdown() {
        for (size in listOf(25, 200, 1000)) {
            val paths = List(size) { "a/$it.md" }
            val first = identifyNotes("tree", paths, emptyMap<String, String>()) { error("unexpected read") }
            assertEquals(size, first.values.map { it.id }.distinct().size)
            assertEquals(first, scan(paths.reversed()))
        }
    }

    @Test fun interruptedMovementNeedsExactlyOneCompleteTree() {
        val plan = Properties().apply {
            setProperty("from", "old")
            setProperty("to", "new")
            setProperty("dir/old", "")
            setProperty("file/old/a.png", "bytes")
            setProperty("id/old/a.md", id.toString())
            setProperty("old/old/a.md", "hash")
        }
        fun files(root: String) = setOf(root, "$root/a.md", "$root/a.png")
        assertEquals("old", moveLocation(plan, files("old")))
        assertEquals("new", moveLocation(plan, files("new")))
        for (partial in listOf(emptySet(), files("old") + files("new"),
                files("new") - "new/a.png", files("new") + "new/b.md")) {
            assertThrows(IOException::class.java) { moveLocation(plan, partial) }
        }
        plan.remove("old/old/a.md")
        assertThrows(IOException::class.java) { moveLocation(plan, files("new")) }
    }

    @Test fun recoveryRequiresSourceEvenWithoutRewrites() {
        val plan = Properties()
        assertThrows(IOException::class.java) { checkMoveRevision(plan, "a", "new") }
        plan.setProperty("old/a", "old")
        assertFalse(checkMoveRevision(plan, "a", "old"))
        assertThrows(IOException::class.java) { checkMoveRevision(plan, "a", "changed") }
        plan.setProperty("new/a", "new")
        assertTrue(checkMoveRevision(plan, "a", "old"))
        assertFalse(checkMoveRevision(plan, "a", "new"))
    }

    @Test fun pathDoesNotOverrideDirectIdentity() {
        val direct = NoteEmbed(EmbedKind.Note, id)
        assertNull(linkedNote("a.md", direct, mapOf("$id.md" to other), mapOf(id to "b/$id.md")))
        assertEquals(id, linkedNote("a.md", direct, emptyMap(), mapOf(id to "b/$id.md")))
        assertNull(linkedNote("a.md", direct.copy(path = "missing.md"), emptyMap(), mapOf(id to "b/$id.md")))
        val literal = "[a]: old.md\n[[old]]\n`[a](old.md)`"
        assertEquals(literal.replace("[a]: old.md", "[a]: ../new.md"), rebaseLinks(literal, "a.md", "b/a.md") { "new.md" })
    }

    @Test fun resumeChecksBytesAndRejectsNewOccupants() {
        val plan = ZipPlan(emptyList(), mapOf("a.md" to "1", "b.md" to "2"), setOf("a.md"), 2, 0)
        val existing = mapOf("a.md" to false)
        checkRestore(plan, existing) { "1" }
        assertThrows(IOException::class.java) { checkRestore(plan, existing) { "changed" } }
        assertThrows(IOException::class.java) { checkRestore(plan, emptyMap()) { "1" } }
        assertThrows(IOException::class.java) { checkRestore(plan, existing + ("B.md" to false)) { "1" } }
    }

    @Test fun reviewRequiresMissingSourceAndUniqueBinding() {
        val before = "old/a.md"
        val after = "new/a.md"
        val prefs = mapOf(before to id.toString(), "/hash/$before" to "rev")
        val identities = scan(listOf(after))
        val target = reviewTargets(identities, prefs, setOf(after)).single()
        assertTrue(ReviewedNote(target,"rev","").canReconnect)
        assertFalse(ReviewedNote(target,"other","").canReconnect)
        assertTrue(reviewTargets(identities, prefs, setOf(before,after)).isEmpty())
        val duplicates = scan(listOf("$id.md","b/$id.md"))
        assertTrue(reviewTargets(duplicates,prefs,duplicates.keys).all { it.id == null })
        val changed = scan(listOf(before),prefs,"changed")
        assertEquals(id,reviewTargets(changed,prefs,changed.keys).single().id)
    }

    @Test fun definitionsKeepFragmentsAndIgnoreCodeFootnotesAndEscapes() {
        val literal = "\\[Nota vinculada](a.md)\n```\n[f]: a.md\n```\n[^1]: a.md"
        val raw = "[f]: a.md#fim\r\n" + literal
        assertEquals("[f]: folder/a.md#fim\r\n" + literal, rebaseLinks(raw,"x.md","x.md") { "folder/$it" })
        assertFalse(noteEmbeds(literal).any())
    }

    @Test fun declaredFileLengthIsChecked() {
        val data = byteArrayOf(1,2,3)
        assertThrows(IOException::class.java) { data.inputStream().verifiedBytes(10,4) }
        assertArrayEquals(data,data.inputStream().verifiedBytes(10,-1))
        assertArrayEquals(data,data.inputStream().verifiedBytes(10,3))
    }
}
