package com.vibrancy.android

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import kotlin.math.roundToInt

internal fun Bitmap.fitPreview(limit: Int): Bitmap {
    val longest = maxOf(width, height)
    if (longest <= limit) return this
    val scale = limit.toFloat() / longest
    return Bitmap.createScaledBitmap(this, (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1), true)
}

// Only derived previews live here. A missing or evicted file always falls back to the document.
internal class AttachmentPreviews(private val directory: File) {
    fun decode(full: Boolean, open: () -> InputStream): Bitmap? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, options) }
        val longest = maxOf(options.outWidth, options.outHeight)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        val limit = if (full) 2048 else 1024
        options.inSampleSize = 1
        while (longest / options.inSampleSize > limit) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        val decoded = open().use { BitmapFactory.decodeStream(it, null, options) } ?: return null
        return if (full) decoded else decoded.fitPreview(640)
    }

    fun target(identity: String, modified: Long, length: Long): File? {
        if (modified <= 0 || length <= 0) return null
        val key = UUID.nameUUIDFromBytes("1:$identity:$modified:$length".toByteArray())
        return directory.resolve("$key.preview")
    }

    fun read(file: File, thumbnail: Boolean): Bitmap? {
        if (!file.isFile) return null
        val options = BitmapFactory.Options().apply { inSampleSize = if (thumbnail) 4 else 1 }
        return BitmapFactory.decodeFile(file.path, options)
    }

    @Synchronized fun write(file: File, bitmap: Bitmap) {
        try {
            directory.mkdirs()
            val temp = File.createTempFile("photo", ".tmp", directory)
            try {
                val format = if (bitmap.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                if (!temp.outputStream().buffered().use { bitmap.compress(format, 92, it) }) return
                if (!temp.renameTo(file)) return
            } finally {
                temp.delete()
            }
            val files = directory.listFiles() ?: return
            var total = files.sumOf { it.length() }
            val budget = 48L * 1024 * 1024
            if (total > budget || files.size > 512) {
                var count = files.size
                for (old in files.sortedBy { it.lastModified() }) {
                    val size = old.length()
                    if (old.delete()) {
                        total -= size
                        count--
                    }
                    if (total <= budget * 3 / 4 && count <= 384) break
                }
            }
        } catch (_: IOException) {
            // Cache writes are optional, including on low storage.
        }
    }
}
