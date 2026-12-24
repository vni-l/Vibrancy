package com.vibrancy.android

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

private val address = Regex("""(?:^|/)attachments/([0-9a-f]{64})\.([a-z0-9]+)$""")
internal fun expectedHash(path: String) = address.find(path)?.groupValues?.get(1)

internal class ImageMismatch : IOException("Conteúdo divergente no endereço da imagem.")
internal class InvalidImage : IOException("Imagem incompleta ou formato incompatível.")

// Capturas podem ter metadados após EOI. Pule os segmentos pelo comprimento
// para não confundir o fim de uma miniatura EXIF com o da imagem principal.
private fun completeJpeg(raw: ByteArray): Boolean {
    fun byte(i: Int) = raw[i].toInt() and 0xff
    var pos = 2
    var scanning = false
    var sawScan = false
    while (pos < raw.size) {
        if (scanning) while (pos < raw.size && byte(pos) != 0xff) pos++
        if (pos == raw.size || byte(pos) != 0xff) return false
        while (pos < raw.size && byte(pos) == 0xff) pos++
        if (pos == raw.size) return false
        val marker = byte(pos++)
        when (marker) {
            0xd9 -> return sawScan
            0xd8 -> return false
            0x00, in 0xd0..0xd7 -> if (scanning) continue else return false
            0x01 -> continue
        }
        if (pos > raw.size - 2) return false
        val length = byte(pos) * 256 + byte(pos + 1)
        if (length !in 2..raw.size - pos) return false
        pos += length
        scanning = marker == 0xda
        if (scanning) sawScan = true
    }
    return false
}

// O seletor também exige decodificação no Android. Aqui conferimos o contêiner original.
internal fun imageExtension(raw: ByteArray): String {
    if (raw.size !in 12..imageLimit) throw InvalidImage()
    val input = ByteBuffer.wrap(raw)
    fun tag(at: Int, size: Int = 4) = String(raw, at, size, Charsets.ISO_8859_1)
    fun little(at: Int) = input.order(ByteOrder.LITTLE_ENDIAN).getInt(at)
    return when {
        input.getLong(0) == -8552249625308161526L -> {
            var offset = 8
            var data = false
            while (offset <= raw.size - 12) {
                val length = input.getInt(offset)
                if (length !in 0..raw.size - offset - 12) throw InvalidImage()
                val kind = tag(offset + 4)
                if (offset == 8 && (kind != "IHDR" || length != 13)) throw InvalidImage()
                val crc = CRC32().apply { update(raw, offset + 4, length + 4) }
                offset += length + 12
                if (crc.value.toInt() != input.getInt(offset - 4)) throw InvalidImage()
                if (kind == "IDAT" && length > 0) data = true
                if (kind == "IEND") {
                    if (!data || length != 0) throw InvalidImage()
                    return "png"
                }
            }
            throw InvalidImage()
        }
        input.getShort(0).toInt() == -40 && completeJpeg(raw) -> "jpg"
        tag(0, 6) in listOf("GIF87a", "GIF89a") && raw.last().toInt() == 59 -> "gif"
        tag(0) == "RIFF" && tag(8) == "WEBP" && little(4) == raw.size - 8 -> "webp"
        tag(0, 2) == "BM" && little(2) == raw.size -> "bmp"
        tag(4) == "ftyp" -> {
            var pos = 0
            while (pos <= raw.size - 8) {
                val length = input.getInt(pos)
                if (length !in 8..raw.size - pos) throw InvalidImage()
                pos += length
            }
            if (pos != raw.size) throw InvalidImage()
            when (tag(8)) {
                "avif", "avis" -> "avif"
                "heic", "heix", "hevc", "hevx" -> "heic"
                "mif1", "msf1" -> "heif"
                else -> throw InvalidImage()
            }
        }
        else -> throw InvalidImage()
    }
}

internal fun verifyAddress(path: String, raw: ByteArray, digest: String) {
    val expected = expectedHash(path) ?: return
    if (digest != expected || imageExtension(raw) != path.substringAfterLast('.')) throw ImageMismatch()
}
