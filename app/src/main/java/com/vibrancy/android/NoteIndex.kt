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

internal data class IndexRow(val header: NoteHeader, val stamp: FileStamp,
    val path: String = "${header.id}.md", val origin: IdentityOrigin = IdentityOrigin.Filename)
// Extrair fora da transação, sem reter o Markdown inteiro por lote.
internal class PreparedRow(val row: IndexRow, val preview: IndexedPreview, markdown: String) {
    operator fun component1() = row
    operator fun component2() = preview
    operator fun component3() = edges
    val edges = references(markdown).map { ref ->
        val literal = ref.group.value
        val image = if (ref.image) ref.imageUse(row.path) else null
        val target = if (image != null) image.paths?.relative else resolvePath(row.path, literal)
        val kind = when {
            ref.image -> "image"
            ref.wiki -> "wiki"
            ref.match.groups[2] != null -> "definition"
            else -> "link"
        }
        val issue = when {
            ref.wiki -> "WikiReview"
            target == null -> image?.issue()?.name ?: "Invalid"
            else -> null
        }
        arrayOf<Any?>(
            row.header.id.toString(), ref.match.range.first, ref.match.range.last + 1,
            ref.group.range.first, ref.group.range.last + 1, literal, kind, target,
            image?.paths?.root, image?.expected ?: target?.let { expectedHash(it) ?: it.filenameId()?.toString() }, issue)
    }.toList()
}

/** Somente o banco em cacheDir é descartável. Nenhum método recebe caminhos de arquivos de notas. */
internal class NoteIndex(context: Context, suffix: String = "") : SQLiteOpenHelper(
    context, context.cacheDir.resolve("recent-notes$suffix.db").absolutePath, null, 5,
), CatalogIndex {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE notes (id TEXT PRIMARY KEY, title TEXT NOT NULL, updated INTEGER NOT NULL,
            created INTEGER, revision TEXT NOT NULL, size INTEGER NOT NULL, modified INTEGER NOT NULL,
            dateModified INTEGER, high INTEGER NOT NULL, low INTEGER NOT NULL, preview BLOB NOT NULL, path TEXT NOT NULL, origin TEXT NOT NULL)""")
        db.execSQL("CREATE INDEX notePath ON notes(path)")
        db.execSQL("""CREATE TABLE edges (source TEXT NOT NULL, start INTEGER, stop INTEGER,
            a INTEGER, b INTEGER, literal TEXT, kind TEXT, target TEXT, fallback TEXT,
            expected TEXT, issue TEXT, PRIMARY KEY(source,start))""")
        db.execSQL("CREATE INDEX incoming ON edges(target)")
        db.execSQL("CREATE INDEX alternate ON edges(fallback)")
        db.execSQL("CREATE INDEX identityTarget ON edges(expected)")
        db.execSQL("""CREATE TABLE assets (path TEXT PRIMARY KEY, collision TEXT, uri TEXT,
            size INTEGER, modified INTEGER, digest TEXT, format TEXT, verified TEXT)""")
        db.execSQL("CREATE INDEX byHash ON assets(digest)")
        db.execSQL("CREATE INDEX recent ON notes(updated DESC, high, low)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS edges")
        db.execSQL("DROP TABLE IF EXISTS assets")
        db.execSQL("DROP TABLE IF EXISTS notes")
        onCreate(db)
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        onUpgrade(db, oldVersion, newVersion)

    private val headerAndStampColumns = "id,title,updated,created,revision,size,modified,dateModified,path,origin"

    // Column positions match headerAndStampColumns in each query that calls this function.
    private fun Cursor.readIndexRow(): IndexRow {
        val header = NoteHeader(
            id = UUID.fromString(getString(0)),
            title = getString(1),
            updatedAt = getLong(2),
            createdAt = if (isNull(3)) null else getLong(3),
            revision = getString(4),
            directory = getString(8).parentDir(),
        )
        val stamp = FileStamp(
            size = getLong(5),
            modified = getLong(6),
            dateModified = if (isNull(7)) null else getLong(7),
        )
        return IndexRow(header, stamp, getString(8), IdentityOrigin.valueOf(getString(9)))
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
        readableDatabase.rawQuery("SELECT preview FROM notes WHERE id=? AND revision=? AND title=?",
            arrayOf(note.id.toString(), note.revision, note.title)).use {
            if (it.moveToFirst()) IndexedPreview.decode(it.getBlob(0)) else null
        }
    }

    override fun put(entries: List<PreparedRow>): Boolean = cached(false) {
        val db = writableDatabase
        db.transaction {
            for ((row, preview, edges) in entries) {
                val (header, stamp) = row
                val values = ContentValues().apply {
                    put("id", header.id.toString())
                    put("path", row.path)
                    put("origin", row.origin.name)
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
                db.delete("edges", "source=?", arrayOf(header.id.toString()))
                for (edge in edges) db.execSQL("INSERT INTO edges VALUES(?,?,?,?,?,?,?,?,?,?,?)", edge)
            }
        }
        true
    }

    override fun remove(id: UUID) {
        cached(Unit) {
            writableDatabase.transaction {
                delete("edges", "source=?", arrayOf(id.toString()))
                delete("notes", "id=?", arrayOf(id.toString()))
            }
        }
    }

    // Cada inventário completo torna verificações anteriores apenas pistas de busca.
    @Volatile private var generation = UUID.randomUUID().toString()

    fun invalidateObservations() {
        generation = UUID.randomUUID().toString()
    }

    fun inventory(files: Collection<TreeEntry>): Boolean = cached(false) {
        writableDatabase.transaction {
            val remaining = files.filterNot { it.directory || it.path.isNotePath() }.associateBy { it.path }.toMutableMap()
            val removed = mutableListOf<String>()
            rawQuery("SELECT path,uri,size,modified FROM assets", null).use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0)
                    val file = remaining[path]
                    if (file == null) removed += path
                    else if (file.uri.toString() == c.getString(1) && file.stamp.size == c.getLong(2) &&
                        file.stamp.modified == c.getLong(3)) remaining.remove(path)
                }
            }
            for (path in removed) delete("assets", "path=?", arrayOf(path))
            for (file in remaining.values) record(file)
        }
        true
    }

    private fun SQLiteDatabase.record(file: TreeEntry, hash: String? = null, format: String? = null) {
        execSQL("INSERT OR REPLACE INTO assets VALUES(?,?,?,?,?,?,?,?)", arrayOf<Any?>(
            file.path, file.path.pathKey(), file.uri.toString(), file.stamp.size, file.stamp.modified,
            hash, format, if (hash == null) null else generation))
    }

    fun forgetObservation(file: TreeEntry) {
        cached(Unit) { writableDatabase.record(file) }
    }

    fun observe(file: TreeEntry, hash: String, format: String) {
        cached(Unit) { writableDatabase.record(file, hash, format) }
    }

    fun collisions(path: String): List<String>? = cached(null) {
        buildList {
            readableDatabase.rawQuery("SELECT path FROM assets WHERE collision=?", arrayOf(path.pathKey())).use {
                while (it.moveToNext()) add(it.getString(0))
            }
        }
    }

    fun candidates(hash: String): List<String> = cached(emptyList()) {
        buildList {
            readableDatabase.rawQuery("SELECT path FROM assets WHERE digest=? ORDER BY path", arrayOf(hash)).use {
                while (it.moveToNext()) add(it.getString(0))
            }
        }
    }

    // null indica indisponibilidade, nunca ausência comprovada de dependências.
    fun outgoing(id: UUID, revision: String) =
        dependencies("e.source=? AND n.revision=?", id.toString(), revision)

    fun incoming(path: String) = dependencies("e.target=? OR e.fallback=?", path, path)
    fun expecting(identity: String) = dependencies("e.expected=?", identity)
    fun pending() = dependencies("e.issue IS NOT NULL OR (t.id IS NULL AND (f.path IS NULL OR f.path<>e.target))")

    private fun dependencies(filter: String, vararg args: String): List<Dependency>? = cached(null) {
        val sql = """SELECT e.source,n.revision,e.start,e.stop,e.a,e.b,e.literal,e.kind,e.target,e.fallback,
            e.expected,e.issue,t.id,f.path,f.digest,f.verified
            FROM edges e JOIN notes n ON n.id=e.source
            LEFT JOIN notes t ON t.path=e.target
            LEFT JOIN assets f ON f.path=COALESCE((SELECT path FROM assets WHERE path=e.target),e.fallback)
            WHERE ($filter) ORDER BY e.source,e.start"""
        buildList {
            readableDatabase.rawQuery(sql, args).use { c ->
                while (c.moveToNext()) {
                    val note: String? = c.getString(12)
                    val asset: String? = c.getString(13)
                    val digest: String? = c.getString(14)
                    val expected: String? = c.getString(10)
                    val reason = c.getString(11) ?: when {
                        note == null && asset == null -> "Missing"
                        asset != null && c.getString(15) != generation -> "Unverified"
                        expected != null && expected != (note ?: digest) -> "Mismatch"
                        else -> "Observed"
                    }
                    add(Dependency(UUID.fromString(c.getString(0)), c.getString(1),
                        c.getInt(2) until c.getInt(3), c.getInt(4) until c.getInt(5), c.getString(6),
                        c.getString(7), c.getString(8), c.getString(9), expected,
                        if (note != null) c.getString(8) else asset, note ?: digest, reason))
                }
            }
        }
    }

    private inline fun <T> cached(fallback: T, action: () -> T): T = try {
        action()
    } catch (_: SQLiteException) { fallback }
      catch (_: IOException) { fallback }
      catch (_: IllegalArgumentException) { fallback }
      catch (_: IndexOutOfBoundsException) { fallback }
}

internal data class Dependency(
    val source: UUID, val revision: String, val occurrence: IntRange, val destination: IntRange,
    val literal: String, val kind: String, val target: String?, val fallback: String?,
    val expected: String?, val observedPath: String?, val observedIdentity: String?, val state: String,
) {
    val evidence get() = when (expected?.length) {
        64 -> "Address"
        36 -> "Filename"
        else -> "None"
    }
}
