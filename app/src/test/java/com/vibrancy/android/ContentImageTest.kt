package com.vibrancy.android

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import org.junit.Assert.*
import org.junit.Test

class ContentImageTest {
    @Test fun originalsAndTruncation() {
        for (ext in listOf("jpg", "png", "bmp", "gif")) {
            val bytes = ByteArrayOutputStream().apply {
                assertTrue(ImageIO.write(BufferedImage(7, 9, BufferedImage.TYPE_INT_RGB), ext, this))
            }.toByteArray()
            assertEquals(ext, imageExtension(bytes))
            val hash = revision(bytes)
            verifyAddress("attachments/$hash.$ext", bytes, hash)
            assertThrows(ImageMismatch::class.java) { verifyAddress("attachments/$hash.webp", bytes, hash) }
            assertThrows(InvalidImage::class.java) { imageExtension(bytes.copyOf(bytes.size - 1)) }
        }
    }

    @Test fun screenshotsWithTrailingMetadata() {
        for (ext in listOf("jpg", "png")) {
            val image = ByteArrayOutputStream().apply {
                assertTrue(ImageIO.write(BufferedImage(720, 1600, BufferedImage.TYPE_INT_RGB), ext, this))
            }.toByteArray()
            val metadata = "Screenshot_Data\u0000SEFH0123456789SEFT".toByteArray()
            val original = image + metadata
            assertEquals(ext, imageExtension(original))
            val hash = revision(original)
            verifyAddress("attachments/$hash.$ext", original, hash)
            assertThrows(InvalidImage::class.java) { imageExtension(image.copyOf(image.size - 2) + metadata) }
        }
    }

    @Test fun jpegThumbnailCannotCompleteTruncatedImage() {
        val embedded = byteArrayOf(-1, -40, -1, -31, 0, 6, -1, -40, -1, -39)
        assertThrows(InvalidImage::class.java) { imageExtension(embedded + "metadata".toByteArray()) }
    }

    @Test fun sharedDestinationsAndOffsets() {
        val prefix = "---\r\nx: ![](x.png)\r\n---\r\n\\![](x.png)\r\n`![](x.png)`\r\n"
        val ref = "ação%20100%25.png"
        val body = prefix + "![um]($ref#fim \"título\")\r\n![dois][a] ![três][a]\r\n[a]: $ref#fim\r\n"
        val uses = imageUses(body, "x.md").toList()
        assertEquals(3, uses.size)
        assertEquals(3, uses.map { it.range }.distinct().size)
        assertEquals(List(3) { "ação 100%.png" }, uses.map { it.paths?.relative })
        assertEquals(uses.map { it.group.value }, noteEmbeds(body).map { it.reference }.toList())
        assertEquals(noteEmbeds(body).toList(), editorSections(body).mapNotNull { it.attachment?.embed })
        assertEquals(ref, featuredPhotoSummary(body).thumbnails.single().reference)
        assertEquals(body.replace(ref, "../a%C3%A7%C3%A3o%20100%25.png"), rebaseLinks(body,"x.md","b/x.md") { it })
        assertEquals(2, PortableReferences(setOf("ação 100%.png")).plan("x.md",body).size)
    }

    @Test fun untrustedDestinations() {
        val hash = "a".repeat(64)
        val use = imageUses("![](../../attachments/$hash.png)", "n.md").single()
        assertNull(use.paths)
        assertEquals(hash, use.expected)
        assertEquals(ImageIssue.Outside, use.issue())
        assertNull(expectedHash("private/$hash.png"))
        assertTrue(noteEmbeds("![foto][a]\n[a]: x.png\n[a]: y.png").none())
        assertThrows(ImageMismatch::class.java) {
            repairedBody("![](attachments/$hash.png)", "n.md","attachments/$hash.png",
                "b.png", byteArrayOf(1), byteArrayOf(1))
        }
    }
}
