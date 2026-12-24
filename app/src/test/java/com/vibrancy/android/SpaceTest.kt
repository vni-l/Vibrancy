package com.vibrancy.android

import java.io.IOException
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipFile
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SpaceTest {
    @get:Rule val temp = TemporaryFolder()
    private val id = UUID.randomUUID()
    private val binding = UUID.randomUUID()
    private val source = "A/B/livre.md"
    private val target = "A/$id.md"
    private val literal = "---\r\na: [x](x.md)\r\n---\r\n~~~\r\n[x](x.md)\r\n~~~\r\n`[y](y.md)`\r\n"
    private val files = linkedMapOf(
        source to (literal + "[x](../$id.md#fim)\r\n[ref]: ../$id.md\r\n![](attachments/f%20a.jpg)\n" +
            "[[$id|ler]] [web](https://example.org/x.md)"),
        target to "# Olá mundo\r\n\r\n![](../attachments/f%20a.jpg)",
        "attachments/f a.jpg" to "img",
    )
    private val dirs = setOf("A", "A/B", "A/B/vazia", "attachments")
    private fun export(portable: Boolean, read: (String) -> ByteArray = { files.getValue(it).toByteArray() }) =
        temp.newFile().toPath().also { output ->
            exportCollection(output, "test", if (portable) CollectionFormat.Portable else CollectionFormat.Space, dirs, files.keys, { hashes ->
                identifyNotes("origem", listOf(source, target), mapOf(source to binding.toString(),
                    "/hash/$source" to hashes.getValue(source)), hashes::getValue)
            }, {}, read = read)
        }

    @Test fun largeCompressedImagesKeepOriginalBytesWithoutDeflate() {
        val large = kotlin.random.Random(73).nextBytes(64 * 1024)
        val small = large.copyOf(large.size - 1)
        val data = mapOf("attachments/a.PNG" to large, "attachments/b.jpg" to small,
            "attachments/c.bmp" to large)
        val output = temp.newFile().toPath()
        exportCollection(output, "test", CollectionFormat.Legacy, setOf("attachments"),
            data.keys, { emptyMap() }, {}, read = data::getValue)
        ZipFile(output.toFile()).use { zip ->
            for ((name, raw) in data) {
                val entry = zip.getEntry(name)
                assertEquals(if (name.endsWith(".PNG")) java.util.zip.ZipEntry.STORED
                    else java.util.zip.ZipEntry.DEFLATED, entry.method)
                assertArrayEquals(raw, zip.getInputStream(entry).use { it.readBytes() })
            }
        }
        assertEquals(data.mapValues { revision(it.value) }, inspectZip(output, emptyMap()) { _, _ -> }.hashes)
    }

    @Test fun portablePreservesBytesAndRewritesOnlyTargets() {
        val before = files.mapValues { revision(it.value.toByteArray()) }
        val output = export(true)
        val plan = inspectZip(output, emptyMap()) { _, _ -> }
        assertNull(plan.space)
        assertEquals(dirs, plan.folders.toSet())
        assertEquals(before[target], plan.hashes["A/Olá mundo.md"])
        ZipFile(output.toFile()).use { zip ->
            val text = zip.getInputStream(zip.getEntry("A/B/Sem título.md")).readBytes().utf8()
            assertEquals(literal + "[x](../Ol%C3%A1%20mundo.md#fim)\r\n[ref]: ../Ol%C3%A1%20mundo.md\r\n" +
                "![](../../attachments/f%20a.jpg)\n[[A/Olá mundo.md|ler]] [web](https://example.org/x.md)", text)
        }
        assertEquals(before, files.mapValues { revision(it.value.toByteArray()) })
    }

    @Test fun interruptedRestoreChecksExistingContentAndRecoversIdentity() {
        val output = export(false)
        val restored = mutableMapOf<String, String>()
        fun inspect() = inspectZip(output, restored.mapValues { false }) { _, _ -> }
        val plan = inspect()
        assertEquals(id, plan.space!![target]?.id)
        assertEquals(binding, plan.space!![source]?.id)
        assertThrows(IOException::class.java) {
            restoreZip(output, plan, {}, { name, raw ->
                if (restored.isNotEmpty()) throw IOException("interrupção")
                restored[name] = raw.utf8()
            }) { _, _ -> }
        }
        val retry = inspect()
        checkRestore(retry, restored.mapValues { false }) { revision(restored.getValue(it).toByteArray()) }
        assertThrows(IOException::class.java) { checkRestore(retry, restored.mapValues { false }) { "divergente" } }
        restoreZip(output, retry, {}, { name, raw -> assertNull(restored.put(name, raw.utf8())) }) { _, _ -> }
        assertEquals(files, restored)
        val raw = ZipFile(output.toFile()).use { it.getInputStream(it.getEntry(manifestName)).readBytes().utf8() }
        for (invalid in listOf(raw.dropLast(2), raw.replace("test", ""), raw.replace("test", "a\tb"),
            raw.replace("D\tA/B\n", "D\tA\n"), raw.replace("\t1\t", "\t2\t"),
            raw.replace(binding.toString(), id.toString()), raw.replace(plan.hashes.getValue(target), "0"),
            raw.replace("Binding", "Filename"), raw + "D\textra\n")) {
            assertThrows(IOException::class.java) { verifySpace(invalid.toByteArray(), dirs, plan.hashes) }
        }
    }

    @Test fun stopOnMutationAndReadFailure() {
        var n = 0
        assertThrows(IOException::class.java) {
            export(true) { if (++n > files.size) byteArrayOf() else files.getValue(it).toByteArray() }
        }
        assertThrows(IOException::class.java) { export(false) { throw IOException("sem espaço") } }
        for (link in listOf("[x](ausente.md)", "[x](<alvo.md>)", "[[livre]]", "![x](a.png)")) {
            files[source] = link
            val output = export(true)
            assertEquals(files.size, inspectZip(output, emptyMap()) { _, _ -> }.hashes.size)
        }
    }

    @Test fun safeDeterministicNames() {
        val names = PortableNames(listOf("A/ação.md"))
        assertEquals("A/AÇÃO (2).md", names.allocate("A/1.md", "AÇÃO.md.MD. "))
        assertEquals("B/ação.md", names.allocate("B/2.md", "ação"))
        assertEquals("_CON.md", names.allocate("3.md", "CON"))
        assertEquals("a_b.md", names.allocate("4.md", "a:b"))
        assertEquals("Sem título.md", names.allocate("5.md", ""))
        repeat(25) {
            val name = names.allocate("6.md", "😀".repeat(1000))
            assertTrue(name.toByteArray().size <= 255)
            assertEquals(name, name.toByteArray().utf8())
        }
    }

    @Test fun corruptedContentAndDisagreeingHeadersAreRejected() {
        val output = export(false)
        val data = Files.readAllBytes(output)
        data[30] = 'Z'.code.toByte()
        Files.write(output, data)
        assertThrows(IOException::class.java) { inspectZip(output, emptyMap()) { _, _ -> } }
        val clean = export(false)
        val raw = ZipFile(clean.toFile()).use { it.getInputStream(it.getEntry(manifestName)).readBytes() }
        val hashes = files.mapValues { revision(it.value.toByteArray()) }.toMutableMap()
        hashes[source] = revision("mudou".toByteArray())
        assertThrows(IOException::class.java) { verifySpace(raw, dirs, hashes) }
    }

    @Test fun failureDuringWriteKeepsPreviousDestinationAndActiveFiles() {
        val saved = temp.newFile().toPath()
        Files.write(saved, "anterior".toByteArray())
        val before = files.toMap()
        var reads = 0
        assertThrows(IOException::class.java) {
            exportCollection(saved, "test", CollectionFormat.Portable, dirs, files.keys, { hashes ->
                identifyNotes("test", listOf(source, target), emptyMap<String, String>(), hashes::getValue)
            }, {}) { name ->
                if (++reads == files.size + 2) throw IOException("interrupção")
                files.getValue(name).toByteArray()
            }
        }
        assertEquals("anterior", Files.readAllBytes(saved).utf8())
        assertEquals(before, files)
    }

    @Test fun pathIdentityIsLocalAndLegacyHasNoManifest() {
        val local = identifyNotes("origem", listOf(source), emptyMap<String, String>()) { "" }
        val hashes = mapOf(source to revision("x".toByteArray()))
        val raw = spaceManifest("test", dirs, hashes, local)
        assertEquals(IdentityOrigin.Path, verifySpace(raw, dirs, hashes).getValue(source).origin)
        assertNotEquals(local, identifyNotes("destino", listOf(source), emptyMap<String, String>()) { "" })
        val roundTrip = temp.newFile().toPath()
        exportCollection(roundTrip, "test", CollectionFormat.Legacy, dirs, setOf(source), { local }, {}) { "x".toByteArray() }
        val inspected = inspectZip(roundTrip, emptyMap()) { _, _ -> }
        assertNull(inspected.space)
        assertEquals(hashes, inspected.hashes)
        val legacy = temp.newFile("Vibrancy.zip").toPath()
        java.util.zip.ZipOutputStream(Files.newOutputStream(legacy)).use {
            it.putNextEntry(java.util.zip.ZipEntry(source))
            it.write("x".toByteArray())
            it.closeEntry()
        }
        val plan = inspectZip(legacy, emptyMap()) { _, _ -> }
        assertNull(plan.space)
        assertEquals(hashes, plan.hashes)
    }
}
