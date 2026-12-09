package com.vibrancy.android

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer

internal fun readImportedNote(input: InputStream, name: String?): Note {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = input.read(buffer)
        if (count == -1) break
        if (output.size() + count > 4 * 1024 * 1024) throw IOException("Limite de 4 MiB por página.")
        output.write(buffer, 0, count)
    }
    val content = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(output.toByteArray())).toString()
        .removePrefix("\uFEFF")
    val note = Note(title = name?.substringBeforeLast('.')?.takeIf { it.isNotBlank() } ?: "Página importada")
    return if (content.startsWith("# ")) {
        Markdown.decode(note.id, content, 0, "").copy(revision = null)
    } else {
        note.copy(body = content)
    }
}
