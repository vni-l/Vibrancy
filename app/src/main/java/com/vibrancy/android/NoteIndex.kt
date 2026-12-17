package com.vibrancy.android

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteOpenHelper
import androidx.core.database.sqlite.transaction
import java.io.IOException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.attribute.BasicFileAttributes
import java.util.UUID
import java.util.concurrent.TimeUnit

internal data class FileStamp(val size: Long, val modified: Long, val dateModified: Long?) {
    val updatedAt get() = TimeUnit.NANOSECONDS.toMillis(modified)
}

internal fun NoteStore.stamp(id: UUID): FileStamp {
    tree?.let { return it.entry(id).stamp }
    val attributes = Files.readAttributes(directory.resolve("$id.md"), BasicFileAttributes::class.java)
    val date = try {
        Files.getLastModifiedTime(directory.resolve(".$id.created")).to(TimeUnit.NANOSECONDS)
    } catch (_: NoSuchFileException) {
        null
    }
    return FileStamp(attributes.size(), attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS), date)
}

internal data class IndexRow(val header: NoteHeader, val stamp: FileStamp)
internal data class PreparedRow(val row: IndexRow, val preview: IndexedPreview)

/** Somente o banco em cacheDir é descartável. Nenhum método recebe caminhos de arquivos de notas. */
internal class NoteIndex(context: Context, suffix: String = "") : SQLiteOpenHelper(
    context, context.cacheDir.resolve("recent-notes$suffix.db").absolutePath, null, 3,
), CatalogIndex {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated INTEGER NOT NULL,
            created INTEGER, revision TEXT NOT NULL, size INTEGER NOT NULL, modified INTEGER NOT NULL,
            dateModified INTEGER, high INTEGER NOT NULL, low INTEGER NOT NULL, preview BLOB NOT NULL)""")
        db.execSQL("CREATE INDEX recent ON notes(updated DESC, high, low)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS notes")
        onCreate(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        onUpgrade(db, oldVersion, newVersion)

    private val headerAndStampColumns = "id,title,updated,created,revision,size,modified,dateModified"

    // Column positions match headerAndStampColumns in each query that calls this function.
    private fun Cursor.readIndexRow(): IndexRow {
        val header = NoteHeader(
            id = UUID.fromString(getString(0)),
            title = getString(1),
            updatedAt = getLong(2),
            createdAt = if (isNull(3)) null else getLong(3),
            revision = getString(4),
        )
        val stamp = FileStamp(
            size = getLong(5),
            modified = getLong(6),
            dateModified = if (isNull(7)) null else getLong(7),
        )
        return IndexRow(header, stamp)
    }

    fun firstPage(pin: UUID?): List<IndexRow> = cached(emptyList()) {
        val first = buildList {
            val query = "SELECT $headerAndStampColumns FROM notes ORDER BY updated DESC,high,low LIMIT $homePageSize"
            readableDatabase.rawQuery(query, null).use { cursor ->
                while (cursor.moveToNext()) add(cursor.readIndexRow())
            }
        }
        if (pin == null || first.any { it.header.id == pin }) {
            first
        } else {
            val query = "SELECT $headerAndStampColumns FROM notes WHERE id=?"
            val pinned = readableDatabase.rawQuery(query, arrayOf(pin.toString())).use { cursor ->
                if (cursor.moveToFirst()) cursor.readIndexRow() else null
            }
            first + listOfNotNull(pinned)
        }
    }

    fun pageAfter(last: NoteHeader): List<IndexRow> = cached(emptyList()) {
        val sql = """SELECT $headerAndStampColumns FROM notes WHERE updated <= ?
            AND (updated < ? OR (high,low) > (?,?))
            ORDER BY updated DESC,high,low LIMIT $homePageSize"""
        val time = last.updatedAt.toString()
        val args = arrayOf(time, time, last.id.mostSignificantBits.toString(), last.id.leastSignificantBits.toString())
        buildList {
            readableDatabase.rawQuery(sql, args).use { cursor ->
                while (cursor.moveToNext()) add(cursor.readIndexRow())
            }
        }
    }

    override fun catalog(): Map<UUID, IndexRow> = cached(emptyMap()) {
        buildMap {
            val query = "SELECT $headerAndStampColumns FROM notes"
            readableDatabase.rawQuery(query, null).use { cursor ->
                while (cursor.moveToNext()) {
                    val entry = cursor.readIndexRow()
                    put(entry.header.id, entry)
                }
            }
        }
    }

    fun preview(note: NoteHeader): IndexedPreview? = cached(null) {
        readableDatabase.rawQuery("SELECT preview FROM notes WHERE id=? AND revision=?",
            arrayOf(note.id.toString(), note.revision)).use {
            if (it.moveToFirst()) IndexedPreview.decode(it.getBlob(0)) else null
        }
    }

    override fun put(entries: List<PreparedRow>): Boolean = cached(false) {
        val db = writableDatabase
        db.transaction {
            for ((row, preview) in entries) {
                val (header, stamp) = row
                val values = ContentValues().apply {
                    put("id", header.id.toString())
                    put("title", header.title)
                    put("updated", header.updatedAt)
                    put("created", header.createdAt)
                    put("revision", header.revision)
                    put("size", stamp.size)
                    put("modified", stamp.modified)
                    put("dateModified", stamp.dateModified)
                    put("high", header.id.mostSignificantBits)
                    put("low", header.id.leastSignificantBits)
                    put("preview", preview.encode())
                }
                db.replaceOrThrow("notes", null, values)
            }
        }
        true
    }

    override fun remove(id: UUID) {
        cached(0) { writableDatabase.delete("notes", "id=?", arrayOf(id.toString())) }
    }

    private inline fun <T> cached(fallback: T, action: () -> T): T = try {
        action()
    } catch (_: SQLiteException) { fallback }
      catch (_: IOException) { fallback }
      catch (_: IllegalArgumentException) { fallback }
      catch (_: IndexOutOfBoundsException) { fallback }
}
