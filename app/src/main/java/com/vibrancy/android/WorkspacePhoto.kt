package com.vibrancy.android

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path

internal fun storeWorkspacePhoto(resolver: ContentResolver, uri: Uri, target: Path, maxSize: Int = 384): Bitmap {
    val bitmap = if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            val side = maxOf(info.size.width, info.size.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            if (side > maxSize) {
                decoder.setTargetSize(
                    (info.size.width.toLong() * maxSize / side).toInt().coerceAtLeast(1),
                    (info.size.height.toLong() * maxSize / side).toInt().coerceAtLeast(1),
                )
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        if (side <= 0) throw IOException("Imagem inválida.")
        var sample = 1
        while (side / sample > maxSize) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw IOException("Imagem inválida.")
    }
    replaceAtomically(target) { temporary ->
        Files.newOutputStream(temporary).use {
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) throw IOException("Não foi possível salvar a foto.")
        }
    }
    return bitmap
}
