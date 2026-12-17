package com.vibrancy.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract as Documents
import android.provider.DocumentsContract.Document as D
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.util.Properties
import java.util.UUID
import java.util.concurrent.TimeUnit

private const val localProvider = "com.android.externalstorage.documents"
private const val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

internal inline fun <T> documentIO(block: () -> T): T = try {
    block()
} catch (e: SecurityException) {
    throw IOException("Autorize a pasta novamente.", e)
} catch (e: RuntimeException) {
    if (e is java.util.concurrent.CancellationException) throw e
    throw IOException("Pasta indisponível. Confira o armazenamento e tente novamente.", e)
}

internal data class TreeEntry(
    val uri: Uri, val parent: Uri, val name: String, val directory: Boolean,
    val flags: Int, val stamp: FileStamp, val path: String,
)

/** Uma consulta por diretório. Publica o inventário apenas após uma travessia completa. */
internal class TreeStorage(private val context: Context, val tree: Uri) {
    private val resolver = context.contentResolver
    private val root get() = document(Documents.getTreeDocumentId(tree))
    private val journal get() = context.filesDir.resolve("replace-$scope").toPath()
    private val projection = arrayOf(D.COLUMN_DOCUMENT_ID, D.COLUMN_DISPLAY_NAME, D.COLUMN_MIME_TYPE,
        D.COLUMN_FLAGS, D.COLUMN_SIZE, D.COLUMN_LAST_MODIFIED)
    private fun document(id: String) = Documents.buildDocumentUriUsingTree(tree, id)
    private val notes = mutableMapOf<UUID, TreeEntry>()
    private var identities = mutableMapOf<String, Identity>()
    @Volatile var identityWarning: String? = null
        private set

    @Volatile var paths = emptyMap<UUID, String>()
        private set
    @Volatile var ids = emptyMap<String, UUID>()
        private set
    private fun publishPaths() {
        paths = notes.mapValues { it.value.path }
        ids = paths.entries.associate { it.value to it.key }
    }
    @Synchronized fun entries() = names.toMap()
    @Synchronized fun lookup(path: String) = names[path]

    // Outra instalação pode publicar a foto e o Markdown depois do inventário.
    // Consulte apenas os filhos do caminho solicitado, sempre dentro da concessão.
    private fun discover(path: String): TreeEntry? {
        names[path]?.let { return it }
        var parentPath = ""
        for (part in path.split('/')) {
            val target = parentPath.child(part)
            val parent = folders[parentPath] ?: return null
            if (target !in names) {
                val prefix = if (parentPath.isEmpty()) "" else "$parentPath/"
                val entry = children(parent, prefix).singleOrNull { it.name == part } ?: return null
                names[target] = entry
                if (entry.directory) folders[target] = entry.uri
            }
            parentPath = target
        }
        return names[path]
    }

    @Synchronized fun image(paths: ImagePaths): TreeEntry? = documentIO {
        paths.find(::discover)?.takeUnless { it.directory }
    }
    private val folders = mutableMapOf<String, Uri>()
    private val names = mutableMapOf<String, TreeEntry>()
    var label = ""
        private set

    private fun query(uri: Uri, parent: Uri, prefix: String = ""): List<TreeEntry> = documentIO {
        val cursor = resolver.query(uri, projection, null, null, null) ?: throw IOException("Pasta inacessível.")
        cursor.use {
            val result = mutableListOf<TreeEntry>()
            while (it.moveToNext()) {
                val name = it.getString(1) ?: throw IOException("Documento sem nome.")
                val modified = it.getLong(5)
                val stamp = FileStamp(it.getLong(4), TimeUnit.MILLISECONDS.toNanos(modified), null)
                result += TreeEntry(document(it.getString(0)), parent, name,
                    it.getString(2) == D.MIME_TYPE_DIR, it.getInt(3), stamp, prefix + name)
            }
            if (it.extras.getBoolean(Documents.EXTRA_LOADING) || it.extras.getString(Documents.EXTRA_ERROR) != null)
                throw IOException("Listagem incompleta. Tente novamente.")
            result
        }
    }

    private fun children(parent: Uri, prefix: String = "") =
        query(Documents.buildChildDocumentsUriUsingTree(tree, Documents.getDocumentId(parent)), parent, prefix)

    private fun stat(uri: Uri, parent: Uri) = query(uri, parent).singleOrNull()
        ?: throw IOException("Documento indisponível.")

    private fun checkRoot() {
        if (tree.authority != localProvider) throw IOException("Escolha o armazenamento interno ou um cartão SD local.")
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission })
            throw IOException("Permita leitura e gravação na pasta.")
        val dir = stat(root, root)
        if (!dir.directory || dir.flags and D.FLAG_DIR_SUPPORTS_CREATE == 0) throw IOException("Pasta sem escrita.")
        label = dir.name
    }

    fun authorize(flags: Int, folder: String?): TreeStorage = documentIO {
        if (tree.authority != localProvider) throw IOException("Escolha uma pasta no aparelho ou cartão SD.")
        if (flags and access != access) throw IOException("É necessário permitir leitura e gravação.")
        resolver.takePersistableUriPermission(tree, flags and access)
        checkRoot()
        val selected = if (folder == null) this else {
            validateName(folder)
            if (children(root).any { it.name.equals(folder, true) }) throw IOException("Nome em uso. Escolha outro ou selecione a pasta existente.")
            val child = create(root, folder, D.MIME_TYPE_DIR)
            // A concessão continua sendo da árvore pai. A subpasta é o limite da coleção.
            TreeStorage(context, tree).apply { baseId = Documents.getDocumentId(child.uri) }
        }
        selected.probe()
        selected
    }

    var baseId: String? = null
    private val base get() = baseId?.let(::document) ?: root
    val scope get() = UUID.nameUUIDFromBytes("${tree.authority}|${baseId ?: Documents.getTreeDocumentId(tree)}".toByteArray()).toString()
    private val movedIds get() = context.getSharedPreferences("moved-$scope", 0)

    fun release() {
        try { resolver.releasePersistableUriPermission(tree, access) } catch (_: SecurityException) { }
    }

    private fun probe() {
        var test = create(base, "vibrancy-${UUID.randomUUID()}.tmp")
        try {
            put(test, "Vibrancy".toByteArray())
            test = rename(test, "vibrancy-${UUID.randomUUID()}.tmp")
        } finally { remove(test) }
    }

    @Synchronized
    fun refresh() = documentIO {
        // Uma recuperação ou consulta falha não deve deixar endereços antigos utilizáveis.
        notes.clear()
        publishPaths()
        checkRoot()
        if (baseId != null) {
            val dir = stat(base, root)
            if (!dir.directory || dir.flags and D.FLAG_DIR_SUPPORTS_CREATE == 0) throw IOException("Pasta indisponível.")
            label = dir.name
        }
        recover()
        val files = mutableMapOf<String, TreeEntry>()
        val dirs = mutableMapOf("" to base)
        val queue = ArrayDeque<Pair<String, Uri>>()
        queue.add("" to base)
        while (queue.isNotEmpty()) {
            val (prefix, parent) = queue.removeFirst()
            for (entry in children(parent, prefix)) {
                if (files.put(entry.path, entry) != null) throw IOException("Caminho ambíguo: ${entry.path}")
                if (entry.directory) {
                    dirs[entry.path] = entry.uri
                    queue.add(entry.path + "/" to entry.uri)
                }
            }
        }
        finishRelocation(files)
        val markdown = files.values.filter { !it.directory && it.path.isNotePath() }
        // O desaparecimento observado quebra a continuidade de um nome livre.
        val retired = identities.filter { (path, identity) ->
            (identity.origin == IdentityOrigin.Path || identity.origin == IdentityOrigin.Binding) &&
                files[path]?.directory != false && !movedIds.contains("/retired/$path")
        }
        if (retired.isNotEmpty()) {
            val edit = movedIds.edit()
            for ((path, identity) in retired) edit.putString("/retired/$path", identity.id.toString())
            if (!edit.commit()) throw IOException("Falha ao registrar caminhos desocupados.")
        }
        val bindings = movedIds.all
        identities = identifyNotes(scope, markdown.map { it.path }, bindings) { path ->
            val file = files.getValue(path)
            val previous = identities[path]
            // Somente o inventário pode reutilizar um vínculo conferido nesta sessão.
            // A abertura valida os bytes mesmo se tamanho e data não mudaram.
            if (previous?.origin == IdentityOrigin.Binding && file.stamp.modified > 0 &&
                names[path] == file && bindings[path] == previous.id.toString())
                bindings["/hash/$path"] as String
            else revision(bytes(file))
        }.toMutableMap()
        identityWarning = try { checkIdentities(identities); null } catch (e: IOException) { e.message }
        for (file in markdown) {
            val identity = identities.getValue(file.path)
            if (identity.origin != IdentityOrigin.Conflict) notes[identity.id] = file
        }
        names.clear(); names.putAll(files)
        folders.clear(); folders.putAll(dirs)
        publishPaths()
    }

    @Synchronized fun reviews() = reviewTargets(identities, movedIds.all, names.keys)

    @Synchronized fun inspectReview(target: ReviewTarget): ReviewedNote {
        if (target !in reviews()) throw NoteConflict()
        val data = bytes(names[target.path] ?: throw NoteConflict())
        return ReviewedNote(target, revision(data), data.utf8().take(600))
    }

    @Synchronized fun resolveReview(review: ReviewedNote, reconnect: Boolean) = documentIO {
        refresh()
        val target = review.target
        if (target !in reviews()) throw NoteConflict()
        val raw = bytes(names[target.path] ?: throw NoteConflict())
        if (revision(raw) != review.hash) throw NoteConflict()
        if (reconnect) {
            val previous = target.previous ?: throw NoteConflict()
            if (!review.canReconnect) throw NoteConflict()
            val edit = movedIds.edit()
            if (previous != target.path) {
                edit.remove(previous).remove("/hash/$previous")
                    .putString("/retired/$previous", target.id.toString())
            }
            if (!edit.putString(target.path, target.id.toString())
                    .putString("/hash/${target.path}", review.hash).commit())
                throw IOException("Não foi possível confirmar o vínculo.")
        } else {
            // Mesma pasta para manter os destinos relativos. Não modificar nenhum candidato.
            addFile(target.path.parentDir().child("${UUID.randomUUID()}.md"), raw)
        }
        refresh()
        if (reconnect && ids[target.path] != target.id) throw NoteConflict()
    }

    @Synchronized fun validateRestore(plan: ZipPlan) {
        checkIdentities(identities)
        checkRestore(plan, names.mapValues { it.value.directory }) { revision(bytes(names.getValue(it))) }
        val paths = identities.keys + plan.hashes.keys.filter { it.isNotePath() }
        val bindings = movedIds.all
        for (path in paths) {
            if (path !in identities && path in bindings) throw IOException("Vínculo anterior em $path.")
        }
        checkIdentities(identifyNotes(scope, paths, bindings) { revision(bytes(names.getValue(it))) })
    }

    @Synchronized fun initialLibrary(): NoteLibrary {
        val groups = folders.keys.filter(::isLibraryFolder)
            .associateBy { UUID.nameUUIDFromBytes(it.toByteArray()) }
        val ids = groups.entries.associate { it.value to it.key }
        val assignments = notes.mapNotNull { (id, entry) ->
            ids[entry.path.substringBeforeLast('/', "")]?.let { id to it }
        }.toMap()
        return NoteLibrary(groups, assignments)
    }

    @Synchronized fun inventory() = notes.mapValues { it.value.stamp }
    @Synchronized fun entry(id: UUID) = notes[id] ?: throw NoSuchFileException("$id.md")
    fun stream(entry: TreeEntry) = documentIO {
        resolver.openInputStream(entry.uri) ?: throw IOException("Falha ao ler documento.")
    }
    fun bytes(entry: TreeEntry): ByteArray = documentIO {
        val limit = if (entry.path.isNotePath()) noteLimit else imageLimit
        val descriptor = resolver.openAssetFileDescriptor(entry.uri, "r")
            ?: throw IOException("Falha ao ler documento.")
        descriptor.use { fd ->
            val expected = fd.length
            fd.createInputStream().use { it.verifiedBytes(limit, expected) }
        }
    }
    fun read(id: UUID): Note {
        val file = entry(id)
        val raw = bytes(file)
        val hash = revision(raw)
        val bound = synchronized(this) {
            if (notes[id] != file) throw NoteConflict()
            identities[file.path]?.origin == IdentityOrigin.Binding
        }
        if (bound && movedIds.getString("/hash/${file.path}", null) != hash) {
            synchronized(this) {
                if (notes[id] == file) {
                    identities[file.path] = Identity(id, IdentityOrigin.Conflict)
                    notes.remove(id)
                    publishPaths()
                    identityWarning = "Identidade incerta. Confira ${file.path} no gerenciador de arquivos."
                }
            }
            throw NoteConflict()
        }
        val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(raw)).toString()
        val time = file.stamp.updatedAt
        return Markdown.sharedNote(id, text, time, hash, file.path.parentDir())
    }

    private fun validateName(name: String) {
        if (name.isBlank() || name == "." || name == ".." || name.any { it in "/\\:*?\"<>|" || it.isISOControl() })
            throw IOException("Escolha um nome válido para a pasta.")
    }

    private fun create(parent: Uri, name: String, mime: String = "application/octet-stream"): TreeEntry {
        val uri = Documents.createDocument(resolver, parent, mime, name) ?: throw IOException("Não foi possível criar $name.")
        val created = stat(uri, parent)
        if (created.name != name) {
            remove(created)
            throw IOException("Nome indisponível: $name.")
        }
        return created
    }

    private fun remove(entry: TreeEntry) {
        if (!Documents.deleteDocument(resolver, entry.uri)) throw IOException("Não foi possível remover ${entry.name}.")
    }

    private fun rename(entry: TreeEntry, name: String): TreeEntry {
        val uri = Documents.renameDocument(resolver, entry.uri, name) ?: throw IOException("Falha ao renomear.")
        val result = stat(uri, entry.parent)
        if (result.name != name) throw IOException("Conflito de nome ao renomear.")
        return result
    }

    private fun put(entry: TreeEntry, raw: ByteArray) {
        val output = resolver.openOutputStream(entry.uri, "wt") ?: throw IOException("Sem acesso para gravação.")
        output.use { it.write(raw) }
        if (!bytes(entry).contentEquals(raw)) throw IOException("Falha ao conferir gravação.")
    }

    // O original permanece intacto até a conferência do temporário. A troca SAF não é atômica.
    private fun replace(old: TreeEntry?, parent: Uri, name: String, raw: ByteArray, expected: String?): TreeEntry {
        recover()
        val token = UUID.randomUUID()
        val tmp = "vibrancy-$token.tmp"
        val backup = "vibrancy-$token.bak"
        val log = Properties().apply {
            setProperty("parent", parent.toString())
            setProperty("name", name)
            setProperty("temp", tmp)
            setProperty("backup", backup)
            setProperty("old", expected.orEmpty())
            setProperty("new", revision(raw))
            if (old != null && old.path.filenameId() == null && movedIds.contains(old.path))
                setProperty("binding", old.path)
        }
        replaceAtomically(journal) { path -> Files.newOutputStream(path).use { log.store(it, null) } }
        try {
            val stage = create(parent, tmp)
            put(stage, raw)
            var moved: TreeEntry? = null
            if (old != null) {
                if (revision(bytes(old)) != expected) throw NoteConflict()
                moved = rename(old, backup)
                if (revision(bytes(moved)) != expected) throw NoteConflict()
            } else if (children(parent).any { it.name.pathKey() == name.pathKey() }) throw NoteConflict()
            val result = rename(stage, name)
            if (!bytes(result).contentEquals(raw)) throw IOException("Conteúdo divergente após substituição.")
            if (moved != null) {
                if (revision(bytes(moved)) != expected) throw NoteConflict()
                remove(moved)
            }
            confirmBinding(log)
            Files.deleteIfExists(journal)
            return result
        } catch (error: Exception) {
            recover()
            throw error
        }
    }

    private fun confirmBinding(log: Properties) {
        val path = log.getProperty("binding") ?: return
        if (!movedIds.edit().putString("/hash/$path", log.getProperty("new")).commit())
            throw IOException("Falha ao confirmar o vínculo de $path.")
    }

    private fun recover() {
        if (!Files.exists(journal)) return
        val log = Properties().apply { Files.newInputStream(journal).use { load(it) } }
        val parent = Uri.parse(log.getProperty("parent"))
        val items = children(parent).associateBy { it.name }
        val name = log.getProperty("name")
        val original = items[name]
        val backup = items[log.getProperty("backup")]
        if (original == null && backup == null && log.getProperty("old").isNotEmpty())
            throw IOException("Original e backup ausentes em $name. Preserve o temporário e confira a pasta.")
        if (backup != null) {
            if (original == null) {
                if (revision(bytes(backup)) != log.getProperty("old")) throw NoteConflict()
                rename(backup, name)
            } else if (revision(bytes(original)) == log.getProperty("new") && revision(bytes(backup)) == log.getProperty("old")) remove(backup)
            else throw IOException("Conflito em $name. Preserve ${backup.name} em outra pasta e tente novamente.")
        }
        if (original != null && log.containsKey("binding") && revision(bytes(original)) == log.getProperty("new"))
            confirmBinding(log)
        items[log.getProperty("temp")]?.let(::remove)
        Files.deleteIfExists(journal)
    }

    @Synchronized fun save(note: Note): Note = documentIO {
        if (Files.exists(relocation)) throw IOException("Reabra a pasta para concluir a movimentação.")
        val old = notes[note.id]
        if ((old == null) != (note.revision == null)) throw NoteConflict()
        if (old == null && identities.values.any { it.id == note.id }) throw NoteConflict()
        val raw = Markdown.sharedBytes(note)
        if (raw.size > noteLimit) throw IOException("Nota grande demais para editar neste aparelho.")
        val name = old?.name ?: "${note.id}.md"
        val parent = old?.parent ?: existingFolder(note.directory)
        val path = old?.path ?: note.directory.child(name)
        val result = replace(old, parent, name, raw, note.revision).copy(path = path)
        notes[note.id] = result
        names[path] = result
        if (old == null) {
            identities[path] = Identity(note.id, IdentityOrigin.Assigned)
            publishPaths()
        }
        note.copy(updatedAt = result.stamp.updatedAt, revision = revision(raw))
    }

    @Synchronized fun delete(note: Note) = documentIO {
        val old = entry(note.id)
        if (revision(bytes(old)) != note.revision) throw NoteConflict()
        if (old.path.filenameId() == null &&
            !movedIds.edit().putString("/retired/${old.path}", note.id.toString()).commit())
            throw IOException("Falha ao proteger o caminho antes da exclusão.")
        remove(old)
        identities.remove(old.path)
        movedIds.edit().remove(old.path).remove("/hash/${old.path}").apply()
        notes.remove(note.id)
        names.remove(old.path)
        publishPaths()
        Unit
    }

    private fun existingFolder(path: String): Uri =
        folders[path] ?: throw IOException("A pasta não está mais disponível.")

    private fun checkName(parent: Uri, name: String) {
        validateName(name)
        if (children(parent).any { it.name.pathKey() == name.pathKey() }) throw IOException("Nome já utilizado.")
    }

    @Synchronized fun newFolder(path: String): Unit = documentIO {
        val parent = existingFolder(path.parentDir())
        val name = path.substringAfterLast('/')
        checkName(parent, name)
        val created = create(parent, name, D.MIME_TYPE_DIR).copy(path = path)
        names[path] = created
        folders[path] = created.uri
    }

    @Synchronized fun removeEmpty(path: String): Unit = documentIO {
        val source = names[path]?.takeIf { it.directory } ?: throw IOException("Pasta indisponível.")
        if (source.flags and D.FLAG_SUPPORTS_DELETE == 0 || children(source.uri).isNotEmpty())
            throw IOException("Mova o conteúdo antes de excluir uma pasta. Só pastas vazias podem ser removidas.")
        remove(source)
        folders.remove(path)
        names.remove(path)
    }

    private val relocation get() = context.filesDir.resolve("move-$scope").toPath()

    // Um movimento nativo. O plano privado permite terminar os ajustes após interrupção.
    @Synchronized fun relocate(from: String, to: String, header: NoteHeader? = null): Unit = documentIO {
        if (to == from) return@documentIO
        val snapshot = names.filterKeys { it.under(from) }
        if (to.pathKey().under(from.pathKey())) throw IOException("Destino dentro da própria pasta.")
        refresh()
        checkIdentities(identities)
        if (snapshot != names.filterKeys { it.under(from) }) throw NoteConflict()
        val source = names[from] ?: throw IOException("Origem indisponível.")
        if (source.directory != (header == null)) throw IOException("A origem mudou.")
        val target = existingFolder(to.parentDir())
        val name = to.substringAfterLast('/')
        checkName(target, name)
        if (stat(target, target).flags and D.FLAG_DIR_SUPPORTS_CREATE == 0)
            throw IOException("Destino sem permissão para criar arquivos.")
        val renameOnly = source.parent == target
        val capability = if (renameOnly) D.FLAG_SUPPORTS_RENAME else D.FLAG_SUPPORTS_MOVE
        if (source.flags and capability == 0 || (!renameOnly && name != source.name))
            throw IOException("Operação indisponível neste armazenamento.")
        val plan = Properties()
        plan.setProperty("from", from)
        plan.setProperty("to", to)
        fun destination(path: String) = if (path.under(from)) to + path.removePrefix(from) else path
        plan.setProperty("kind", if (source.directory) "directory" else "note")
        for ((path, file) in snapshot) {
            if (file.directory) plan.setProperty("dir/$path", "")
            else if (!path.isNotePath()) plan.setProperty("file/$path", streamRevision(stream(file)))
        }
        val bindings = movedIds.all
        for ((id, file) in notes) {
            val next = destination(file.path)
            if (file.path != next) plan.setProperty("id/${file.path}", id.toString())
            val raw = bytes(file)
            val boundHash = bindings["/hash/${file.path}"] as? String
            if (boundHash != null && revision(raw) != boundHash) throw NoteConflict()
            if (file.path != next) {
                if (bindings["/retired/$next"]?.let { it != id.toString() } == true || next in bindings) throw IOException("Vínculo anterior em $next.")
                plan.setProperty("old/${file.path}", boundHash ?: revision(raw))
            }
            val text = raw.utf8()
            val changed = rebaseLinks(text, file.path, next) { if (it in names) destination(it) else null }
            if (changed != text) {
                if (changed.toByteArray().size > noteLimit) throw IOException("Nota muito grande após ajuste de links.")
                if (file.path == next) plan.setProperty("old/${file.path}", boundHash ?: revision(raw))
                plan.setProperty("new/${file.path}", revision(changed.toByteArray()))
            }
        }
        if (header != null && (paths[header.id] != from || plan.getProperty("old/$from") != header.revision ||
                revision(bytes(source)) != header.revision)) throw NoteConflict()
        checkName(target, name)
        replaceAtomically(relocation) { path -> Files.newOutputStream(path).use { plan.store(it, null) } }
        notes.clear()
        publishPaths()
        val returned = if (renameOnly) rename(source, name)
            else stat(Documents.moveDocument(resolver, source.uri, source.parent, target)
                ?: throw IOException("O armazenamento recusou a movimentação."), target)
        if (returned.name != name || returned.directory != source.directory ||
            children(target).singleOrNull { it.name == name }?.uri != returned.uri)
            throw IOException("Destino inesperado. Confira $to.")
        refresh()
        if (from in names || to !in names) throw IOException("Confira a pasta de destino.")
    }

    private fun finishRelocation(files: MutableMap<String, TreeEntry>) {
        if (!Files.exists(relocation)) return
        val plan = Properties().apply { Files.newInputStream(relocation).use { load(it) } }
        val from = plan.getProperty("from")
        val to = plan.getProperty("to")
        val location = moveLocation(plan, files.keys)
        val fromSource = location == from
        for (key in plan.stringPropertyNames()) {
            if (!key.startsWith("dir/") && !key.startsWith("file/")) continue
            val path = location + key.substringAfter('/').removePrefix(from)
            val file = files.getValue(path)
            if (file.directory != key.startsWith("dir/") ||
                (!file.directory && streamRevision(stream(file)) != plan.getProperty(key)))
                throw IOException("Conteúdo alterado em $path. Confira a movimentação.")
        }
        if (fromSource) {
            for (key in plan.stringPropertyNames().filter { it.startsWith("id/") }) {
                val path = key.drop(3)
                val file = files[path] ?: throw NoteConflict()
                if (revision(bytes(file)) != plan.getProperty("old/$path")) throw NoteConflict()
            }
            Files.delete(relocation)
            return
        }
        fun destination(path: String) = if (path.under(from)) to + path.removePrefix(from) else path
        val keys = plan.stringPropertyNames()
        val moved = keys.filter { it.startsWith("id/") }.map { it.drop(3) }
        if (plan.getProperty("kind") != (if (files.getValue(to).directory) "directory" else "note"))
            throw IOException("Plano incompleto. Confira $from e $to.")
        val actual = files.values.filter { !it.directory && it.path.isNotePath() }.map { it.path }
        if (moved.any { files.getValue(destination(it)).directory }) throw NoteConflict()
        val bindings = movedIds.all.toMutableMap<String, Any?>()
        val aliases = movedIds.edit()
        for (previous in moved) {
            val path = destination(previous)
            val id = plan.getProperty("id/$previous")
            val hash = plan.getProperty("new/$previous") ?: plan.getProperty("old/$previous") ?: throw NoteConflict()
            bindings.remove(previous)
            aliases.remove(previous).remove("/hash/$previous")
            if (path.filenameId() == null) {
                aliases.putString("/retired/$previous", id).remove("/retired/$path")
                    .putString(path, id).putString("/hash/$path", hash)
                bindings.remove("/retired/$path")
                bindings[path] = id
                bindings["/hash/$path"] = hash
            } else if (path.filenameId().toString() != id) throw NoteConflict()
        }
        val affected = keys.filter { it.startsWith("old/") }.map { it.drop(4) }
        val expected = moved.map(::destination).toSet()
        checkIdentities(identifyNotes(scope, actual, bindings) { path ->
            if (path in expected) bindings["/hash/$path"] as? String ?: throw NoteConflict()
            else revision(bytes(files.getValue(path)))
        })
        // Validar todos os participantes antes do primeiro ajuste. Revalidar na troca.
        for (previous in affected) {
            val path = destination(previous)
            val file = files[path] ?: throw IOException("Falta $path para concluir a movimentação.")
            checkMoveRevision(plan, previous, revision(bytes(file)))
        }
        for (previous in affected) {
            if (!plan.containsKey("new/$previous")) continue
            val path = destination(previous)
            val file = files.getValue(path)
            val raw = bytes(file)
            val hash = revision(raw)
            if (!checkMoveRevision(plan, previous, hash)) continue
            val adjusted = rebaseLinks(raw.utf8(), previous, path) {
                destination(it).takeIf { dest -> dest in files }
            }.toByteArray()
            if (revision(adjusted) != plan.getProperty("new/$previous")) throw NoteConflict()
            files[path] = replace(file, file.parent, file.name, adjusted, hash).copy(path = path)
        }
        if (!aliases.commit()) throw IOException("Falha ao confirmar a movimentação.")
        Files.delete(relocation)
    }

    private fun folder(path: String): Uri {
        if (path.isEmpty()) return existingFolder(path)
        if (path !in folders) {
            folder(path.parentDir())
            newFolder(path)
        }
        return existingFolder(path)
    }

    // Em coleções existentes, limite o marcador à pasta reservada da raiz
    // que contenha pelo menos uma imagem com nome no formato usado pelo app.
    @Synchronized fun protectExistingAttachments() {
        if ("attachments" !in folders || "attachments/.nomedia" in names) return
        val managed = names.values.any { file ->
            !file.directory && file.path.parentDir() == "attachments" && file.name.isImagePath() &&
                file.name.substringBeforeLast('.').matches(uuidPattern)
        }
        if (managed) protectAttachments("attachments")
    }

    private fun protectAttachments(directory: String) {
        val path = directory.child(".nomedia")
        if (path in names) return
        // Alguns provedores recusam arquivos ocultos. A leitura e a recuperação
        // da coleção devem continuar disponíveis mesmo nesses casos.
        try {
            names[path] = documentIO { create(existingFolder(directory), ".nomedia").copy(path = path) }
        } catch (_: IOException) {
            android.util.Log.w("Vibrancy", "Não foi possível criar .nomedia nos anexos.")
        }
    }

    @Synchronized fun addFile(path: String, raw: ByteArray): Unit = documentIO {
        val parent = existingFolder(path.parentDir())
        val name = path.substringAfterLast('/')
        validateName(name)
        if (path in names) throw IOException("Conflito em $path.")
        if (path.isImagePath()) {
            val parts = path.parentDir().split('/')
            val index = parts.indexOfFirst { it.equals("attachments", true) }
            if (index >= 0) protectAttachments(parts.take(index + 1).joinToString("/"))
        }
        names[path] = replace(null, parent, name, raw, null).copy(path = path)
    }

    @Synchronized fun addImage(extension: String, raw: ByteArray): String = documentIO {
        discover("attachments")
        folder("attachments")
        // O hash gera apenas um nome candidato. Confira os bytes antes de
        // reutilizar e preserve um arquivo que tenha sido alterado externamente.
        val candidate = "${UUID.nameUUIDFromBytes(revision(raw).toByteArray())}.$extension"
        val existing = discover("attachments/$candidate")
        if (existing != null && !existing.directory && existing.stamp.size == raw.size.toLong() &&
            bytes(existing).contentEquals(raw)) return@documentIO candidate
        val name = if (existing == null) candidate else "${UUID.randomUUID()}.$extension"
        addFile("attachments/$name", raw)
        name
    }

    /** A mesma origem e destino podem ser reapresentados após interrupção. */
    fun migrate(notesDir: Path, attachments: Path, library: NoteLibrary): Int = documentIO {
        checkIdentities(identities)
        val sources = linkedMapOf<String, Path>()
        for (dir in listOf(notesDir, attachments)) {
            if (!Files.exists(dir)) continue
            Files.walk(dir).use { paths ->
                paths.filter { Files.isRegularFile(it) }.forEach { file ->
                    val relative = dir.relativize(file).toString()
                    if (dir == attachments) {
                        if (relative.isImagePath()) sources["attachments/$relative"] = file
                    }
                    else if (relative.endsWith(".md", true)) {
                        val id = runCatching { UUID.fromString(relative.removeSuffix(".md")) }.getOrNull()
                        val group = id?.let(library::folderFor)?.let(library.folders::get)
                        group?.let(::validateName)
                        sources[if (group == null) relative else "$group/$relative"] = file
                    }
                }
            }
        }
        val destinations = sources.keys.associateBy { if (it.startsWith("attachments/")) it else it.substringAfterLast('/') }
        fun payload(path: String, file: Path): ByteArray {
            val data = Files.newInputStream(file).use { it.boundedBytes(if (path.isNotePath()) noteLimit else imageLimit) }
            if (!path.isNotePath()) return data
            return rebaseLinks(data.utf8(), path.substringAfterLast('/'), path, destinations::get).toByteArray()
        }
        for ((path, file) in sources) {
            val existing = names[path]
            if (existing != null && (existing.directory || !bytes(existing).contentEquals(payload(path, file))))
                throw IOException("Conflito em $path. Escolha outra pasta ou renomeie o arquivo de destino.")
            val id = runCatching { UUID.fromString(file.fileName.toString().removeSuffix(".md")) }.getOrNull()
            if (id != null && notes[id]?.path?.let { it != path } == true)
                throw IOException("Já existe uma nota com esse identificador. Escolha outra pasta.")
        }
        for (name in library.folders.values) { validateName(name); folder(name) }
        for ((path, file) in sources) {
            if (path in names) continue
            folder(path.parentDir())
            addFile(path, payload(path, file))
        }
        refresh()
        for ((path, file) in sources) {
            val target = names[path] ?: throw IOException("Arquivo ausente: $path")
            if (!bytes(target).contentEquals(payload(path, file))) throw IOException("Falha ao verificar $path.")
        }
        sources.size
    }
}
