package com.vibrancy.android

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class RecentPreview(
    val text: AnnotatedString,
    val photos: PhotoSummary = PhotoSummary(),
    val tasks: List<String> = emptyList(),
)

internal class RecentPreviewCache(
    private val capacity: Int = 48,
    private val load: suspend (NoteHeader) -> IndexedPreview? = { null },
) {
    data class Key(val id: UUID, val revision: String, val expanded: Boolean, val includeDetails: Boolean, val colors: ColorScheme, val title: String = "", val directory: String = "")

    private val previews = LinkedHashMap<Key, RecentPreview>(capacity, 0.75f, true)
    private val preparationLocks = Array(16) { Mutex() }

    suspend fun prepare(note: NoteHeader, expanded: Boolean, includeDetails: Boolean, colors: ColorScheme): RecentPreview? {
        val key = Key(note.id, note.revision, expanded, includeDetails, colors, note.title, note.directory)
        get(key)?.let { return it }
        return preparationLocks[Math.floorMod(key.id.hashCode(), preparationLocks.size)].withLock {
            get(key) ?: load(note)?.let { semantics ->
                withContext(Dispatchers.Default) { semantics.render(expanded, includeDetails, colors) }.also { set(key, it) }
            }
        }
    }

    @Synchronized operator fun get(key: Key): RecentPreview? = previews[key]

    @Synchronized operator fun set(key: Key, preview: RecentPreview) {
        previews[key] = preview
        if (previews.size > capacity) previews.remove(previews.entries.iterator().next().key)
    }
}

@Composable
internal fun rememberRecentPreview(
    note: NoteHeader, expanded: Boolean, includeDetails: Boolean, cache: RecentPreviewCache,
): RecentPreview? {
    val colors = MaterialTheme.colorScheme
    val key = RecentPreviewCache.Key(note.id, note.revision, expanded, includeDetails, colors, note.title, note.directory)
    var preview by remember(cache, key) { mutableStateOf(cache[key]) }
    LaunchedEffect(cache, key) {
        if (preview == null) preview = cache.prepare(note, expanded, includeDetails, colors)
    }
    return preview
}

@Composable
internal fun rememberIndexedExcerpt(header: NoteHeader?, model: NotesViewModel): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return key(header, colors) {
        val excerpt by produceState(AnnotatedString(""), header, colors) {
            if (header != null) model.loadPreview(header)?.let { value = it.linked.render(colors) }
        }
        excerpt
    }
}
