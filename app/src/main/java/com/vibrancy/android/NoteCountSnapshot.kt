package com.vibrancy.android

/** Last completed reading count. Build snapshots off the UI thread. */
internal class NoteCountSnapshot private constructor(
    val body: String,
    val count: NoteCount,
    private val sections: List<EditorSection>,
) {
    fun update(next: String): NoteCountSnapshot {
        if (body == next) return this
        val nextSections = editorSections(next)
        val updated = countChangedLines(next, nextSections) ?: NoteCount.ofVisibleBody(next, nextSections)
        return NoteCountSnapshot(next, updated, nextSections)
    }

    private fun countChangedLines(next: String, nextSections: List<EditorSection>): NoteCount? {
        val shared = minOf(body.length, next.length)
        var prefix = 0
        while (prefix < shared && body[prefix] == next[prefix]) prefix++
        var suffix = 0
        while (suffix < shared - prefix && body[body.lastIndex - suffix] == next[next.lastIndex - suffix]) suffix++

        val oldChangeEnd = body.length - suffix
        val newChangeEnd = next.length - suffix
        val oldText = sections.firstOrNull { it.text.start <= prefix && oldChangeEnd <= it.text.end }?.text
            ?: return null
        val newText = nextSections.firstOrNull { it.text.start <= prefix && newChangeEnd <= it.text.end }?.text
            ?: return null
        val shift = next.length - body.length
        // Matching nonempty text blocks preserve the separators around tasks and attachments.
        // If an edit changes those boundaries, fall back to the full visible-body rules.
        if (oldText.start != newText.start || oldText.end + shift != newText.end ||
            oldText.start == oldText.end || newText.start == newText.end
        ) return null

        // Styles cannot cross LF. Recount complete lines so joining/splitting words and toggling
        // Markdown delimiters change the totals on both sides of the edit.
        val start = maxOf(newText.start, next.lastIndexOf('\n', prefix - 1) + 1)
        val nextLine = next.indexOf('\n', newChangeEnd)
        val end = if (nextLine in newChangeEnd until newText.end) nextLine + 1 else newText.end
        val removed = NoteCount.ofVisibleText(body.substring(start, end - shift))
        val added = NoteCount.ofVisibleText(next.substring(start, end))
        return NoteCount(
            words = count.words - removed.words + added.words,
            characters = count.characters - removed.characters + added.characters,
        )
    }

    companion object {
        fun of(body: String): NoteCountSnapshot {
            val sections = editorSections(body)
            return NoteCountSnapshot(body, NoteCount.ofVisibleBody(body, sections), sections)
        }
    }
}
