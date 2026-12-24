package com.vibrancy.android

import java.io.IOException
import java.text.Normalizer

internal const val nameWarning = "nome já utilizado nesta pasta"

private fun forbidden(c: Char) = c.isISOControl() || c in "/\\:*?\"<>|"

internal fun physicalTitle(input: String): String {
    val name = Normalizer.normalize(input.trim(), Normalizer.Form.NFC)
    if (input.any(::forbidden) || name.isEmpty() || name.endsWith('.') ||
        name.isNotePath() || deviceName(name) ||
        name.toByteArray().size > 240 || !Charsets.UTF_8.newEncoder().canEncode(name))
        throw IOException("Escolha um título válido, sem extensão .md, com até 240 bytes.")
    return name
}

internal fun Note.cardBody(): String {
    if (confirmedName == null) return body
    var content = body
    if (content.startsWith("---\n") || content.startsWith("---\r\n")) {
        val end = Regex("""(?m)^(---|\.\.\.)\r?$""").find(content, 4) ?: return ""
        content = content.substring(end.range.last + 1).trimStart('\r','\n')
    }
    val line = content.substringBefore('\n').trimEnd()
    return if (line.startsWith("# ") && line.drop(2).trim().pathKey() == title.pathKey())
        content.substringAfter('\n', "").trimStart('\r','\n') else content
}

internal class LinkMove(private val mapping: Map<String, String>) {
    private val before = PortableReferences(mapping.keys)
    private val after = PortableReferences(mapping.values.toSet())
    fun rewrite(source: String, raw: ByteArray): ByteArray {
        val target = mapping.getValue(source)
        val links = before.plan(source, raw.utf8())
        before.warning()?.let { throw IOException(it) }
        val changed = portableBytes(target, raw, links.filter {
            mapping[it.target] != it.target || source.parentDir() != target.parentDir()
        }, mapping)
        val result = after.plan(target, changed.utf8())
        after.warning()?.let { throw IOException(it) }
        if (result.map { it.target } != links.map { mapping[it.target] }) throw NoteConflict()
        return changed
    }
}
