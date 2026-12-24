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

class SpaceRootTest {
    @get:Rule val temp = TemporaryFolder()
    private val id = UUID.randomUUID()

    @Test fun minimalMarkerHasOneCanonicalUuidAndNoLocation() {
        val raw = markerBytes(id)
        assertEquals("""{"format":1,"spaceId":"$id","attachments":"attachments"}""", raw.utf8())
        assertEquals(id, parseMarker(raw))
        assertEquals(id, parseMarker("""{
            "attachments" : "attachments",
            "spaceId": "$id", "format": 1
        }""".toByteArray()))
    }

    @Test fun rejectUnknownAmbiguousOrMalformedMetadata() {
        val raw = markerBytes(id).utf8()
        for (bad in listOf("{}", raw.dropLast(1), raw + "x", raw + raw,
            raw.replace("1,", "01,"), raw.replace("1,", "\"1\","),
            raw.replace(id.toString(), UUID(0, 0).toString()), raw.replace(id.toString(), "1-1-1-1-1"),
            raw.replace("}", ""","format":1}"""), raw.replace("}", ""","path":"data"}"""),
            raw.replace("}", ",}"), raw.replace("attachments", "../a"), raw + " ".repeat(markerLimit))) {
            assertThrows(IOException::class.java) { parseMarker(bad.toByteArray()) }
        }
        val future = assertThrows(SpaceProblem::class.java) {
            parseMarker(raw.replace("1,", "2,").toByteArray())
        }
        assertTrue(future.message!!.contains("mais recente"))
    }

    @Test fun sameGrantOrDirectReopenButNeverShareBetweenCopies() {
        val a = locationKey("local", "primary:lab/a")
        val b = locationKey("local", "primary:lab/b")
        assertEquals(a, instanceKey(a, null, false))
        assertEquals(a, instanceKey(a, id, true))
        assertEquals(instanceKey(a, id, false), instanceKey(locationKey("local", "primary:lab/a"), id, false))
        assertNotEquals(instanceKey(a, id, false), instanceKey(b, id, false))
        assertNotEquals(instanceKey(a, id, false), instanceKey(a, UUID.randomUUID(), false))
    }

    @Test fun interruptedPublicationDoesNotPublishOrReplaceAnUnknownDirectory() {
        val root = temp.newFolder().toPath()
        val target = root.resolve(controlDirectory)
        val original = Files.write(root.resolve("livre.md"), "texto".toByteArray())
        fun read(): UUID? = if (Files.notExists(target)) null else parseMarker(Files.readAllBytes(target.resolve(markerName)))
        fun create(fault: () -> Unit): UUID = publishMarker(::read) { raw ->
            val stage = Files.createDirectory(root.resolve(".vibrancy-${UUID.randomUUID()}.tmp"))
            assertTrue(stage.fileName.toString().isMarkerStage())
            Files.write(stage.resolve(markerName), raw)
            assertArrayEquals(raw, Files.readAllBytes(stage.resolve(markerName)))
            fault()
            val publish: () -> Unit = { Files.move(stage, target) }
            publish
        }
        assertThrows(IOException::class.java) { create { throw IOException("interrupção") } }
        assertNull(read())
        assertThrows(IOException::class.java) { create { Files.createDirectory(target) } }
        assertTrue(Files.notExists(target.resolve(markerName)))
        assertEquals("texto", Files.readAllBytes(original).utf8())
        assertThrows(IOException::class.java) { create { fail() } }
    }

    @Test fun permissionAndReadbackFailuresNeverReportSuccess() {
        assertThrows(IOException::class.java) {
            documentIO { publishMarker({ throw SecurityException() }) { error("não deve preparar") } }
        }
        assertThrows(IOException::class.java) { publishMarker({ null }) { {} } }
        var published: UUID? = null
        val first = publishMarker({ published }) { raw -> { published = parseMarker(raw) } }
        assertEquals(first, published)
        assertThrows(IOException::class.java) { publishMarker({ published }) { error("não deve substituir") } }
    }

    @Test fun auditHandlesDepthEncodedTraversalLinksAndLiterals() {
        for (depth in listOf(0,1,2,5)) {
            val source = "d/".repeat(depth) + "livre.md"
            val path = relativePath(source, "attachments/foto.png")
            assertEquals("attachments/foto.png", resolvePath(source, path))
            assertFalse(crossesRoot("![ok]($path)", source))
            assertTrue(crossesRoot("![](../$path)", source))
            assertTrue(crossesRoot("[ref]: %2e%2e/$path", source))
            assertNull(imagePaths(source, "../$path"))
            assertFalse(crossesRoot("`![](../$path)`\n[site](https://host/foto.png)", source))
        }
    }

    @Test fun controlAndNestedPathsCannotEnterTheArchiveOrStorage() {
        for (name in listOf(".vibrancy", "folder/.VIBRANCY/a.md", "../x", "/root", "a//b")) {
            assertThrows(IOException::class.java) { checkSpacePaths(name, emptySet()) }
        }
        assertThrows(IOException::class.java) { checkSpacePaths("a/B/nota.md", setOf("A/b")) }
        checkSpacePaths("a/bb/nota.md", setOf("A/b"))
        val zip = temp.newFile().toPath()
        ZipOutputStream(Files.newOutputStream(zip)).use {
            it.putNextEntry(ZipEntry("a/.vibrancy/nota.md"))
            it.write("texto".toByteArray())
        }
        assertThrows(IOException::class.java) { inspectZip(zip, emptyMap()) { _, _ -> } }
    }
}
