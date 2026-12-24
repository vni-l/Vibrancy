package com.vibrancy.android

import org.junit.Test
import org.junit.Assert.*
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.util.zip.ZipFile

class ReferenceTest {
    @get:Rule val temp = TemporaryFolder()

    private fun archive(body: String, format: CollectionFormat = CollectionFormat.Portable): Pair<ArchiveResult, Map<String,String>> {
        val files = mapOf("x.md" to body, "A/x.md" to "# Um", "y.md" to "# ausente", "z.md" to "# x")
        val out = temp.newFile().toPath()
        val result = exportCollection(out, "test", format, setOf("A"), files.keys, { hashes ->
            identifyNotes("test", files.keys.toList(), emptyMap<String,String>(), hashes::getValue)
        }, {}) { files.getValue(it).toByteArray() }
        return result to ZipFile(out.toFile()).use { zip ->
            zip.entries().asSequence().associate { it.name to zip.getInputStream(it).readBytes().utf8() }
        }
    }

    @Test fun preserveCandidatesAndAbsence() {
        val (result, files) = archive("[[x|ler]] [x](ausente.md) [y](y.md#f)")
        assertTrue(result.warning!!.contains("ambíguos: 1"))
        assertEquals("# Um", files["A/x.md"])
        assertFalse("ausente.md" in files)
        assertEquals("[[x|ler]] [x](ausente.md) [y](ausente%20%282%29.md#f)", files["x.md"])
        assertEquals("# x", files["x (2).md"])
    }

    @Test fun keepComplexSyntax() {
        for (text in listOf("[x](x.md \"título\")", "[x](a(b).md)", "[x](a\\(b\\).md)", "> ~~~\n> [y](y.md)\n> ~~~")) {
            val (result, files) = archive(text)
            assertTrue(result.partial)
            assertEquals(text, files["x.md"])
            assertEquals("# ausente", files["y.md"])
        }
    }

    @Test fun literalAndDirectLinks() {
        val prefix = "\\[exemplo](y.md) `[x](x.md)` [site](https://example.org)\r\n"
        val (result, files) = archive(prefix + "> [ler](y.md)\n- item\n  - [ler][r]\n[r]: y.md")
        assertFalse(result.partial)
        assertEquals(prefix + "> [ler](ausente.md)\n- item\n  - [ler][r]\n[r]: ausente.md", files["Sem título.md"])
    }

    @Test fun partialSpace() {
        val (result, files) = archive("![](foto.png)", CollectionFormat.Space)
        assertEquals(1, result.missingImages)
        assertTrue(files.getValue(manifestName).contains("vibrancy-space\t2\ttest\t5\t1"))
    }

    @Test fun reducedRoot() {
        val body = "![](../ação%20azul.png)\n".repeat(3) + "![](a%ZZ.png)\n![](content://a/b.png)"
        val uses = imageUses(body, "x.md").toList()
        assertEquals(ImageIssue.Outside, uses.first().issue())
        assertEquals(ImageIssue.Invalid, uses[3].issue())
        assertEquals(ImageIssue.External, uses.last().issue())
        for (format in CollectionFormat.values()) {
            val result = archive(body, format).first
            assertTrue(result.partial)
            assertEquals(5, result.unresolved)
            assertEquals(3, result.missingImages)
        }
    }

    @Test fun shadowAndFalseRecovery() {
        val paths = imagePaths("A/n.md", "attachments/a.png")!!
        val root = setOf("attachments/a.png")
        val local = setOf("A/attachments/a.png")
        assertThrows(java.io.IOException::class.java) { checkImageUnion(paths, root, local) }
        assertThrows(java.io.IOException::class.java) { checkImageUnion(paths, emptySet(), root) }
        checkImageUnion(paths, local, root)
    }

    @Test fun recoveryRequiresEvidence() {
        val ref = "../original.png"
        val body = "![](ok.png)\r\n".repeat(7) + "![]($ref)\r\n".repeat(3) + "`![]($ref)`"
        val copy = "ação 100%.png"
        val files = setOf(copy, "ok.png")
        fun resolved(text: String) = imageUses(text, "x.md").count { it.target(files) != null }
        val bytes = byteArrayOf(1, 2, 3)
        assertEquals(7, resolved(body))
        assertThrows(java.io.IOException::class.java) {
            repairedBody(body, "x.md", ref, copy, bytes, byteArrayOf(1, 2, 4))
        }
        val fixed = repairedBody(body, "x.md", ref, copy, bytes, bytes.copyOf())
        assertEquals(10, resolved(fixed))
        assertTrue(fixed.endsWith("`![]($ref)`"))
    }

    @Test fun historicalPartialAndLocalConversion() {
        assertTrue(partialManifest("vibrancy-space\t1\ttest-partial-2\t0\n".toByteArray()))
        val (result, files) = archive("![](../foto.png)")
        assertTrue(result.partial)
        assertEquals("![](../foto.png)", files["Sem título.md"])
        assertEquals("# Um", files["A/Um.md"])
    }
}
