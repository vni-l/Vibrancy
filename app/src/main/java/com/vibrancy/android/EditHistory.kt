package com.vibrancy.android

internal data class NoteEdit(val title: String, val body: String) {
    companion object {
        fun of(note: Note) = NoteEdit(note.title, note.body)
    }
}

data class EditCaret(val inTitle: Boolean, val offset: Int)

// A posição registrada pertence ao texto restaurado, inclusive em edições no meio da nota.
internal data class NoteRedo(val text: NoteEdit, val caret: EditCaret?)

/** Five editing actions for the current page. Disk revisions never enter the history. */
internal class EditHistory {
    private data class Step(val before: NoteEdit, val redoCaret: EditCaret?)
    private val past = ArrayDeque<Step>()
    private val future = ArrayDeque<NoteRedo>()
    private var lastAfter: NoteEdit? = null
    private var lastKind: String? = null
    private var lastAt: Long = 0
    private var lastEdge: Int = -1
    val canUndo get() = past.isNotEmpty()
    val canRedo get() = future.isNotEmpty()

    fun clear() {
        past.clear()
        future.clear()
        endGroup()
    }

    fun endGroup() {
        lastAfter = null
        lastKind = null
        lastEdge = -1
    }

    fun record(before: NoteEdit, after: NoteEdit, now: Long, caret: EditCaret? = null) {
        if (before == after) return
        val titleChanged = before.title != after.title
        val bodyChanged = before.body != after.body
        val old = if (titleChanged) before.title else before.body
        val new = if (titleChanged) after.title else after.body
        val common = minOf(old.length, new.length)
        var start = 0
        while (start < common && old[start] == new[start]) start++
        var suffix = 0
        while (suffix < common - start && old[old.lastIndex - suffix] == new[new.lastIndex - suffix]) suffix++
        val removed = old.length - start - suffix
        val inserted = new.length - start - suffix
        val kind = when {
            titleChanged && bodyChanged -> null
            removed == 0 && inserted in 1..2 -> if (titleChanged) "title-insert" else "body-insert"
            inserted == 0 && removed in 1..2 -> if (titleChanged) "title-delete" else "body-delete"
            else -> null
        }
        val changed = if (inserted > 0) new.substring(start, start + inserted) else old.substring(start, start + removed)
        // A horizontal separator ends a word but never takes one of the five undo slots.
        // Leave the snapshots intact so undo/redo can still restore exact text.
        val horizontalSpaceOnly = !(titleChanged && bodyChanged) &&
            (removed == 0 || old.substring(start, start + removed).all(::isHorizontalSpace)) &&
            (inserted == 0 || changed.all(::isHorizontalSpace))
        if (horizontalSpaceOnly) {
            val previous = past.lastOrNull()
            val previousCaret = previous?.redoCaret
            if (previousCaret != null && caret != null && previousCaret.inTitle == caret.inTitle &&
                previousCaret.offset in start..(start + removed)
            ) {
                past.removeLast()
                past.addLast(previous.copy(redoCaret = caret))
            }
            future.clear()
            endGroup()
            return
        }
        val boundary = changed.any { it.isWhitespace() }
        val adjacent = if (inserted > 0) start == lastEdge else start == lastEdge || start + removed == lastEdge
        val extend = !boundary && kind != null && kind == lastKind && before == lastAfter &&
            now - lastAt in 0..750 && adjacent && future.isEmpty()
        if (extend) {
            val step = past.removeLast()
            past.addLast(step.copy(redoCaret = caret))
        } else {
            if (past.size == 5) past.removeFirst()
            past.addLast(Step(before, caret))
        }
        future.clear()
        lastAfter = after
        lastKind = if (boundary) null else kind
        lastAt = now
        lastEdge = start + inserted
    }

    fun undo(current: NoteEdit): NoteEdit? {
        if (past.isEmpty()) return null
        val step = past.removeLast()
        future.addLast(NoteRedo(current, step.redoCaret))
        endGroup()
        return step.before
    }

    fun redo(current: NoteEdit): NoteRedo? {
        if (future.isEmpty()) return null
        val step = future.removeLast()
        past.addLast(Step(current, step.caret))
        endGroup()
        return step
    }
}

private fun isHorizontalSpace(character: Char): Boolean =
    character == '\t' || Character.getType(character) == Character.SPACE_SEPARATOR.toInt()
