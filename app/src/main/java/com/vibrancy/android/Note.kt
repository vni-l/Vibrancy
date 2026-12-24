package com.vibrancy.android

import java.util.UUID

/** Chave técnica local. O nome confirmado identifica a localização no espaço físico. */
data class Note @JvmOverloads constructor(
    val id: UUID = UUID.randomUUID(),
    val title: String = "",
    val body: String = "",
    val updatedAt: Long = 0,
    val revision: String? = null,
    val createdAt: Long? = null,
    val directory: String = "",
    val headingBreak: String? = "\n\n",
    val confirmedName: String? = null,
) {
    val hasContent get() = title.isNotBlank() || body.isNotBlank()
    val displayTitle get() = title.trim().ifEmpty { "Sem título" }
    val exportName get() = displayTitle.replace(Regex("""[\p{Cntrl}/\\:*?"<>|]"""), "_").take(80) + ".md"
}

// Na b.5 o UUID identifica o arquivo e o primeiro H1 guarda o título.
internal val Note.hasLegacyHeading: Boolean
    get() = headingBreak != null && confirmedName?.filenameId() != null

object Markdown {
    internal fun physicalNote(id: UUID, name: String, text: String, time: Long, hash: String, directory: String): Note {
        if (name.filenameId() != null && text.startsWith("# "))
            return sharedNote(id, text, time, hash, directory).copy(confirmedName = name)
        return Note(id, name.dropLast(3), text, time, hash, null, directory, null, name)
    }

    private val breaks = Regex("[\\r\\n]")
    fun encode(note: Note): String = "# ${note.title.replace(breaks, " ")}\n\n${note.body}"

    internal fun sharedBytes(note: Note): ByteArray {
        if (note.confirmedName != null && !note.hasLegacyHeading) return note.body.toByteArray()
        if (note.headingBreak == null && note.title.isEmpty()) return note.body.toByteArray()
        val separator = note.headingBreak?.takeUnless { it.isEmpty() && note.body.isNotEmpty() } ?: "\n\n"
        return ("# " + note.title.replace(breaks, " ") + separator + note.body).toByteArray()
    }

    internal fun sharedNote(id: UUID, text: String, time: Long, hash: String, directory: String): Note {
        if (!text.startsWith("# ")) return Note(id, "", text, time, hash, time, directory, null)
        val note = decode(id, text, time, hash)
        val separator = text.substring(2 + note.title.length, text.length - note.body.length)
        return note.copy(createdAt = time, directory = directory, headingBreak = separator)
    }

    fun decode(id: UUID, text: String, updatedAt: Long, revision: String): Note {
        val newline = text.indexOf('\n')
        val heading = text.substring(0, if (newline < 0) text.length else newline).removeSuffix("\r")
        return Note(id, heading.removePrefix("# "), body(text, newline), updatedAt, revision)
    }

    internal fun body(text: String, newline: Int = text.indexOf('\n')): String {
        var start = if (newline < 0) text.length else newline + 1
        if (text.startsWith("\r\n", start)) start += 2 else if (text.getOrNull(start) == '\n') start++
        return text.substring(start)
    }
}

data class NoteCount(val words: Int, val characters: Int) {
    companion object {
        fun of(body: String): NoteCount {
            var words = 0
            var characters = 0
            var hasLetter = false
            var index = 0
            while (index < body.length) {
                val codePoint = body.codePointAt(index)
                if (Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint)) {
                    if (hasLetter) words++
                    hasLetter = false
                } else if (!hasLetter && Character.isLetter(codePoint)) {
                    hasLetter = true
                }
                characters++
                index += Character.charCount(codePoint)
            }
            return NoteCount(words + if (hasLetter) 1 else 0, characters)
        }

        /** Conta o texto da nota, incluindo tarefas e sem os controles ou cartões da interface. */
        fun ofVisibleBody(body: String): NoteCount = ofVisibleBody(body, editorSections(body))

        internal fun ofVisibleBody(body: String, sections: List<EditorSection>): NoteCount = of(buildString(body.length) {
            fun separateBlocks() {
                if (isNotEmpty()) append('\n')
            }
            for (section in sections) {
                val text = body.substring(section.text.start, section.text.end)
                if (text.isNotEmpty()) {
                    separateBlocks()
                    appendVisibleText(text)
                }
                val task = section.task
                if (task != null && task.textStart < task.textEnd) {
                    separateBlocks()
                    append(body, task.textStart, task.textEnd)
                }
            }
        })

        internal fun ofVisibleText(text: String): NoteCount = of(buildString(text.length) {
            appendVisibleText(text)
        })

        private fun StringBuilder.appendVisibleText(text: String) {
            val display = MarkdownDisplay(markdownSpans(text))
            var start = 0
            for (marker in display.markers) {
                append(text, start, marker.start)
                start = marker.end
            }
            append(text, start, text.length)
        }
    }
}
