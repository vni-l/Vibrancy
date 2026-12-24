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

internal const val importWidth = 3
private const val localProvider = "com.android.externalstorage.documents"
private val imagePublication = Any()
private const val access = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

internal inline fun <T> documentIO(block: () -> T): T = try {
    block()
} catch (e: SecurityException) {
    throw IOException("Autorize a pasta novamente.", e)
} catch (e: RuntimeException) {
    if (e is java.util.concurrent.CancellationException) throw e
    throw IOException("Pasta indisponível. Confira o armazenamento e tente novamente.", e)
}

internal class NameInUse : IOException("Nome já utilizado.")

internal data class TreeEntry(
    val uri: Uri, val parent: Uri, val name: String, val directory: Boolean,
    val flags: Int, val stamp: FileStamp, val path: String,
)

/** Uma consulta por diretório. Publica o inventário apenas após uma travessia completa. */
internal class TreeStorage @JvmOverloads constructor(private val context: Context, val tree: Uri, val baseId: String? = null, val physical: Boolean = false) {
    var catalog: NoteIndex? = null

    @Synchronized fun indexRow(header: NoteHeader, stamp: FileStamp): IndexRow {
        val file = entry(header.id)
        if (file.stamp != stamp) throw NoteConflict()
        return IndexRow(header, stamp, file.path, identities.getValue(file.path).origin)
    }

    private val resolver = context.contentResolver
    private val root get() = document(Documents.getTreeDocumentId(tree))
    private val journal get() = context.filesDir.resolve("replace-$scope").toPath()
    // O primeiro registro mantém o caminho das versões anteriores.
    private fun journals() = List(importWidth) { slot ->
        if (slot == 0) journal else context.filesDir.resolve("import-$slot-$scope").toPath()
    }
    private val projection = arrayOf(D.COLUMN_DOCUMENT_ID, D.COLUMN_DISPLAY_NAME, D.COLUMN_MIME_TYPE,
        D.COLUMN_FLAGS, D.COLUMN_SIZE, D.COLUMN_LAST_MODIFIED)
    private fun document(id: String) = Documents.buildDocumentUriUsingTree(tree, id)
    private val notes = mutableMapOf<UUID, TreeEntry>()
    private var identities = mutableMapOf<String, Identity>()
    private var inventoryScope: String? = null
    private var inventoryBindings: Map<String, *> = emptyMap<String, String>()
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
        if (folders.isEmpty()) throw SpaceProblem("Reabra a pasta antes de consultar os anexos.")
        checkSpacePaths(path, boundaries)
        names[path]?.let { return it }
        var parentPath = ""
        for (part in path.split('/')) {
            val target = parentPath.child(part)
            val parent = folders[parentPath] ?: return null
            if (target !in names) {
                val prefix = if (parentPath.isEmpty()) "" else "$parentPath/"
                val entry = children(parent, prefix).singleOrNull { it.name == part } ?: return null
                if (entry.directory && (children(entry.uri).any { it.name.isControl() } ||
                        hasDocument(entry.uri, controlDirectory))) {
                    boundaries += target
                    throw SpaceProblem("A pasta contém outro espaço.")
                }
                names[target] = entry
                if (entry.directory) folders[target] = entry.uri
            }
            parentPath = target
        }
        return names[path]
    }

    // A leitura e a decodificação usam os mesmos bytes, inclusive após edição externa.
    @Synchronized fun resolveImage(paths: ImagePaths): Pair<TreeEntry, ByteArray?>? = documentIO {
        val expected = expectedHash(paths.relative)
        val direct = paths.find(::discover)
        if (direct != null) {
            if (direct.directory) throw IOException("O destino não é um arquivo.")
            checkParent(direct.parent)
            val raw = expected?.let {
                bytes(direct).also { data ->
                    val hash = revision(data)
                    try { verifyAddress(paths.relative, data, hash) }
                    catch (error: IOException) {
                        catalog?.forgetObservation(direct)
                        throw error
                    }
                    catalog?.observe(direct, hash, paths.relative.substringAfterLast('.'))
                }
            }
            return@documentIO direct to raw
        }
        if (expected == null) return@documentIO null
        // Só em caso de perda. O inventário já disponível delimita os candidatos.
        candidate(expected, paths.relative.substringAfterLast('.'))
    }

    // Diagnóstico apenas. Um destino externo nunca é aberto e o texto não é alterado.
    fun provenCandidate(use: ImageUse): TreeEntry? {
        val hash = use.expected ?: return null
        if (use.paths == null && use.issue() != ImageIssue.Outside) return null
        return candidate(hash, (use.paths?.relative ?: use.group.value).substringAfterLast('.'))?.first
    }

    @Synchronized fun candidate(hash: String, extension: String, size: Long? = null): Pair<TreeEntry, ByteArray>? {
        if (folders.isEmpty()) throw SpaceProblem("Reabra a pasta antes de consultar os anexos.")
        val hints = catalog?.candidates(hash).orEmpty()
        val ordered = if (hints.isEmpty()) names.values.asSequence() else
            (hints.asSequence().mapNotNull(names::get) + names.values.asSequence()).distinctBy { it.path }
        for (file in ordered) {
            if (file.directory || !file.path.isImagePath() || (size != null && file.stamp.size != size)) continue
            checkParent(file.parent)
            val data = bytes(file)
            val actual = revision(data)
            if (actual != hash) {
                if (file.path in hints) catalog?.forgetObservation(file)
                continue
            }
            verifyAddress(file.path, data, hash)
            if (imageExtension(data) != extension) throw ImageMismatch()
            catalog?.observe(file, hash, extension)
            return file to data
        }
        return null
    }

    // A auditoria cede o monitor entre arquivos e nunca é disparada ao abrir a pasta.
    @Synchronized fun auditImage(file: TreeEntry) {
        if (folders.isEmpty() || names[file.path] != file) throw NoteConflict()
        checkParent(file.parent)
        val data = bytes(file)
        val hash = revision(data)
        val format = imageExtension(data)
        if (expectedHash(file.path)?.let { it != hash || file.path.substringAfterLast('.') != format } == true)
            throw ImageMismatch()
        catalog?.observe(file, hash, format)
    }

    fun image(paths: ImagePaths) = resolveImage(paths)?.first
    private val boundaries = mutableSetOf<String>()
    val nestedCount get() = boundaries.size
    private val folders = mutableMapOf<String, Uri>()
    private val names = mutableMapOf<String, TreeEntry>()
    val displayPath: String get() {
        val id = baseId ?: Documents.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val rootPath = if (volume == "primary") android.os.Environment.getExternalStorageDirectory().absolutePath
            else "/storage/$volume"
        return java.io.File(rootPath, id.substringAfter(':', "")).path
    }

    var label = ""
        private set

    private fun query(uri: Uri, parent: Uri, prefix: String = "", reuse: Boolean = false): List<TreeEntry> = documentIO {
        val cursor = resolver.query(uri, projection, null, null, null) ?: throw IOException("Pasta inacessível.")
        cursor.use {
            val result = mutableListOf<TreeEntry>()
            while (it.moveToNext()) {
                val name = it.getString(1) ?: throw IOException("Documento sem nome.")
                val path = prefix + name
                val id = it.getString(0)
                val directory = it.getString(2) == D.MIME_TYPE_DIR
                val flags = it.getInt(3)
                val size = it.getLong(4)
                val modified = TimeUnit.MILLISECONDS.toNanos(it.getLong(5))
                val old = if (reuse) names[path] else null
                result += if (old != null && old.parent == parent && old.name == name &&
                    old.directory == directory && old.flags == flags && old.stamp.size == size &&
                    old.stamp.modified == modified && Documents.getDocumentId(old.uri) == id) old
                else TreeEntry(document(id), parent, name, directory, flags, FileStamp(size, modified, null), path)
            }
            if (it.extras.getBoolean(Documents.EXTRA_LOADING) || it.extras.getString(Documents.EXTRA_ERROR) != null)
                throw IOException("Listagem incompleta. Tente novamente.")
            result
        }
    }

    private fun children(parent: Uri, prefix: String = "", reuse: Boolean = false): List<TreeEntry> {
        val id = Documents.getDocumentId(parent)
        val entries = query(Documents.buildChildDocumentsUriUsingTree(tree, id), parent, prefix, reuse)
        for (entry in entries) {
            if (entry.name in listOf("", ".", "..") || '/' in entry.name ||
                Documents.getDocumentId(entry.uri) != childId(id, entry.name))
                throw SpaceProblem("O provedor retornou um filho fora da pasta esperada.")
        }
        return entries
    }

    // Exclusivo de ExternalStorageProvider local (volume:caminho).
    private fun childId(id: String, name: String) = if (id.endsWith(':')) id + name else id.child(name)

    private fun stat(uri: Uri, parent: Uri) = query(uri, parent).singleOrNull()
        ?: throw IOException("Documento indisponível.")

    private fun checkRoot() {
        if (tree.authority != localProvider) throw IOException("Escolha o armazenamento interno ou um cartão SD local.")
        if (resolver.persistedUriPermissions.none { it.uri == tree && it.isReadPermission && it.isWritePermission })
            throw IOException("Permita leitura e gravação na pasta.")
        val selectedPath = Documents.getTreeDocumentId(tree).substringAfter(':')
        if (selectedPath.isNotEmpty()) checkSpacePaths(selectedPath, emptySet())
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
            val items = children(root)
            if (items.any { it.name.isControl() } || hasDocument(root, controlDirectory))
                throw SpaceProblem("Escolha uma pasta fora do espaço existente.")
            if (items.any { it.name.pathKey() == folder.pathKey() }) throw IOException("Nome em uso. Escolha outro ou selecione a pasta existente.")
            val child = create(root, folder, D.MIME_TYPE_DIR)
            // A concessão continua sendo da árvore pai. A subpasta é o limite da coleção.
            TreeStorage(context, tree, Documents.getDocumentId(child.uri), physical).apply {
                if (children(base).isNotEmpty()) throw NoteConflict()
                initializeSpace()
                create(base, "attachments", D.MIME_TYPE_DIR)
            }
        }
        if (folder == null) {
            val found = readMarker()
            if (found == null && spaceId != null) throw SpaceProblem("Marcador anterior ausente ou oculto pelo provedor.")
            spaceId = found
        }
        selected
    }

    private val base get() = baseId?.let(::document) ?: root
    private val local = context.getSharedPreferences("storage", 0)
    private val location = locationKey(tree.authority.orEmpty(), baseId ?: Documents.getTreeDocumentId(tree))
    var spaceId = local.getString("space-$location", null)?.let(UUID::fromString)
        private set
    val scope get() = instanceKey(location, spaceId, local.getString("adopted-$location", null) == spaceId?.toString())

    fun rememberSpace(edit: android.content.SharedPreferences.Editor) =
        edit.putString("space-$location", spaceId?.toString())

    private fun readMarker(items: List<TreeEntry> = children(base)): UUID? {
        val controls = items.filter { it.name.isControl() }
        val hidden = "O provedor ocultou o marcador do espaço. Confira a pasta e o acesso."
        if (controls.isEmpty()) {
            // Uma consulta direta pode revelar um diretório omitido na listagem.
            if (hasDocument(base, controlDirectory)) throw SpaceProblem(hidden)
            return null
        }
        val control = controls.singleOrNull()?.takeIf { it.directory && it.name == controlDirectory }
            ?: throw SpaceProblem("Área .vibrancy desconhecida. Nenhum arquivo foi alterado.")
        val contents = children(control.uri)
        val marker = contents.singleOrNull { !it.directory && it.name == markerName }
            ?: throw SpaceProblem(if (hasDocument(control.uri, markerName)) hidden
                else "Pasta .vibrancy sem marcador reconhecido. Preserve o conteúdo existente.")
        return readSpaceId(marker.uri)
    }

    private fun readSpaceId(uri: Uri): UUID {
        val input = resolver.openInputStream(uri) ?: throw SpaceProblem("Marcador inacessível.")
        val raw = input.use { it.boundedBytes(markerLimit + 1) }
        return parseMarker(raw)
    }

    private fun hasDocument(parent: Uri, name: String): Boolean {
        val uri = document(childId(Documents.getDocumentId(parent), name))
        return try {
            resolver.query(uri, arrayOf(D.COLUMN_DOCUMENT_ID), null, null, null)?.use { it.moveToFirst() } == true
        } catch (_: java.io.FileNotFoundException) { false }
        catch (e: IllegalArgumentException) {
            // ExternalStorageProvider (A06, API 36) empacota ENOENT na verificação isChildDocument.
            val id = Documents.getDocumentId(uri)
            val missing = "java.io.FileNotFoundException: Missing file for $id at "
            if (tree.authority != localProvider || e.message?.contains(missing) != true) throw e
            false
        }
    }

    private fun verifyRoot(items: List<TreeEntry>? = null) {
        // A gravação comum não precisa listar todas as notas da raiz.
        val current = when {
            items != null -> readMarker(items)
            spaceId != null -> readSpaceId(document(childId(Documents.getDocumentId(base), "$controlDirectory/$markerName")))
            hasDocument(base, controlDirectory) -> throw SpaceProblem("A pasta ganhou um marcador. Selecione a raiz novamente.")
            else -> null
        }
        if (current != spaceId)
            throw SpaceProblem("A identidade da pasta mudou ou o marcador ficou indisponível. Selecione a raiz novamente.")
    }

    // O retorno de commit é necessário para impedir uma troca silenciosa de escopo.
    private fun initializeSpace() {
        val id = publishMarker({ readMarker() }) { raw ->
            val stage = create(base, ".vibrancy-${UUID.randomUUID()}.tmp", D.MIME_TYPE_DIR)
            val file = create(stage.uri, markerName)
            put(file, raw)
            val publish: () -> Unit = { rename(stage, controlDirectory) }
            publish
        }
        spaceId = id
    }

    private fun auditRoot() {
        checkIdentities(identities)
        if (boundaries.isNotEmpty() || names.values.any {
                it.directory && it.name.equals("attachments", true) && it.path != "attachments"
            }) throw SpaceProblem("Há outro espaço ou pasta de anexos interna. Confira a raiz antes de continuar.")
        for (note in notes.values) {
            if (crossesRoot(bytes(note).utf8(), note.path)) throw SpaceProblem(rootWarning)
        }
    }

    private val movedIds get() = context.getSharedPreferences("moved-$scope", 0)

    fun release() {
        try { resolver.releasePersistableUriPermission(tree, access) } catch (_: SecurityException) { }
    }

    @Synchronized
    fun refresh() = documentIO {
        // Uma recuperação ou consulta falha não deve deixar endereços antigos utilizáveis.
        catalog?.invalidateObservations()
        val previousPaths = paths
        val previousIds = ids
        notes.clear()
        publishPaths()
        folders.clear()
        checkRoot()
        if (baseId != null) {
            val prefix = childId(Documents.getTreeDocumentId(tree), "")
            if (!baseId.startsWith(prefix)) throw SpaceProblem("Base fora da concessão.")
            checkSpacePaths(baseId.removePrefix(prefix), emptySet())
            val dir = stat(base, root)
            if (!dir.directory || dir.flags and D.FLAG_DIR_SUPPORTS_CREATE == 0) throw IOException("Pasta indisponível.")
            label = dir.name
        }
        val rootItems = children(base, reuse = true)
        verifyRoot(rootItems)
        val pending = journals().filter { Files.exists(it) }
        val recovering = pending.isNotEmpty()
        pending.forEach { recover(it) }
        val files = mutableMapOf<String, TreeEntry>()
        val dirs = mutableMapOf("" to base)
        val queue = ArrayDeque<Pair<String, Uri>>()
        boundaries.clear()
        queue.add("" to base)
        orderedReads(width = 4, next = { queue.removeFirstOrNull() }, parallel = { it.first.isNotEmpty() },
            read = { (path, parent) ->
                val entries = if (path.isEmpty() && !recovering) rootItems
                    else children(parent, if (path.isEmpty()) "" else "$path/", reuse = true)
                if (path.isNotEmpty() && (entries.any { it.name.isControl() } ||
                        hasDocument(parent, controlDirectory))) null else entries
            }) { (path, parent), entries ->
            if (entries == null) {
                boundaries += path
                files.remove(path)
                return@orderedReads
            }
            dirs[path] = parent
            for (entry in entries) {
                if (entry.name.isControl() || entry.name.isMarkerStage()) continue
                if (files.put(entry.path, entry) != null) throw IOException("Caminho ambíguo: ${entry.path}")
                if (entry.directory) queue.add(entry.path to entry.uri)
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
        // A data do diretório não prova que seus filhos continuam iguais.
        // Reutilize os mapas só depois da listagem completa e da revisão dos vínculos.
        val currentScope = scope
        val sameScope = currentScope == inventoryScope
        fun verifiedBinding(file: TreeEntry, prior: Identity?) =
            sameScope && prior?.origin == IdentityOrigin.Binding && file.stamp.modified > 0 &&
                names[file.path] === file && bindings[file.path] == prior.id.toString() &&
                bindings["/hash/${file.path}"] is String &&
                bindings["/hash/${file.path}"] == inventoryBindings["/hash/${file.path}"]
        val samePaths = sameScope && bindings == inventoryBindings &&
            previousIds.size == markdown.size && identities.size == markdown.size &&
            markdown.all { file ->
                val prior = identities[file.path]
                prior != null && previousIds[file.path] == prior.id && when (prior.origin) {
                    IdentityOrigin.Binding -> verifiedBinding(file, prior)
                    IdentityOrigin.Path, IdentityOrigin.Filename -> true
                    else -> false
                }
            }
        if (!samePaths) {
            identities = identifyNotes(currentScope, markdown.map { it.path }, bindings) { path ->
                val file = files.getValue(path)
                if (verifiedBinding(file, identities[path])) bindings["/hash/$path"] as String
                else revision(bytes(file))
            }.toMutableMap()
        }
        inventoryScope = currentScope
        inventoryBindings = bindings
        identityWarning = try { checkIdentities(identities); null } catch (e: IOException) { e.message }
        if (physical && markdown.any { it.path.parentDir().split('/').any { part -> part.equals("attachments", true) } })
            identityWarning = "Há notas em attachments. Confira os arquivos na pasta de imagens."
        for (file in markdown) {
            val identity = identities.getValue(file.path)
            if (identity.origin != IdentityOrigin.Conflict) notes[identity.id] = file
        }
        names.clear(); names.putAll(files)
        folders.clear(); folders.putAll(dirs)
        if (samePaths) {
            paths = previousPaths
            ids = previousIds
        } else publishPaths()
        catalog?.inventory(files.values)
    }

    @Synchronized fun reviews() = reviewTargets(identities, movedIds.all, names.keys)

    @Synchronized fun inspectReview(target: ReviewTarget): ReviewedNote {
        if (target !in reviews()) throw NoteConflict()
        val data = bytes(names[target.path] ?: throw NoteConflict())
        return ReviewedNote(target, revision(data), data.utf8().take(600))
    }

    @JvmOverloads @Synchronized fun resolveReview(review: ReviewedNote, reconnect: Boolean, title: String = "") = documentIO {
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
            val name = if (physical) physicalTitle(title) + ".md" else "${UUID.randomUUID()}.md"
            addFile(target.path.parentDir().child(name), raw)
        }
        refresh()
        if (reconnect && ids[target.path] != target.id) throw NoteConflict()
    }

    @Synchronized fun exportIdentities(hashes: Map<String, String>): Map<String, Identity> {
        val result = identifyNotes(scope, hashes.keys.filter { it.isNotePath() }, movedIds.all, hashes::getValue)
        checkIdentities(result)
        if (result != identities) throw NoteConflict()
        return result
    }

    @Synchronized fun checkRestoredSpace(plan: ZipPlan) {
        checkIdentities(identities)
        for ((path, identity) in plan.space.orEmpty()) {
            if (identity.origin != IdentityOrigin.Path && identities[path] != identity) throw NoteConflict()
        }
        if (plan.folders.any { it !in folders }) throw IOException("Pasta ausente na restauração.")
    }

    @Synchronized fun validateRestore(plan: ZipPlan): Map<String, String> {
        for (path in plan.folders + plan.hashes.keys) checkSpacePaths(path, boundaries)
        val snapshot = mutableMapOf<String, String>()
        checkIdentities(identities)
        if (plan.images > 0) for (file in notes.values) {
            val raw = bytes(file)
            snapshot[file.path] = revision(raw)
            for (use in imageUses(raw.utf8(), file.path)) {
                use.paths?.let { checkImageUnion(it, names.keys, plan.hashes.keys) }
                use.target(names.keys)?.let { target ->
                    snapshot.getOrPut(target) {
                        val data = bytes(names.getValue(target))
                        revision(data).also { verifyAddress(target, data, it) }
                    }
                }
            }
        }
        checkRestore(plan, names.mapValues { it.value.directory }) { revision(bytes(names.getValue(it))) }
        val paths = identities.keys + plan.hashes.keys.filter { it.isNotePath() }
        val bindings = movedIds.all.toMutableMap<String, Any?>()
        for (path in paths) {
            if (path !in identities && path in bindings) throw IOException("Vínculo anterior em $path.")
            val incoming = plan.space?.get(path) ?: continue
            if (incoming.origin != IdentityOrigin.Binding) continue
            if (path in identities && identities[path] != incoming) throw NoteConflict()
            bindings[path] = incoming.id.toString()
            bindings["/hash/$path"] = plan.hashes.getValue(path)
        }
        checkIdentities(identifyNotes(scope, paths, bindings) {
            if (it in names) revision(bytes(names.getValue(it))) else plan.hashes.getValue(it)
        })
        return snapshot
    }

    @Synchronized fun verifyUnion(plan: ZipPlan, before: Map<String, String>) {
        for (paths in plan.imageTargets) checkImageUnion(paths, plan.hashes.keys, names.keys)
        if (plan.images == 0) return
        if (notes.values.any { it.path !in before && it.path !in plan.hashes }) throw NoteConflict()
        for ((path, hash) in before) {
            val file = names[path] ?: throw NoteConflict()
            val raw = bytes(file)
            if (revision(raw) != hash) throw NoteConflict()
            if (path.isNotePath()) for (use in imageUses(raw.utf8(), path)) {
                if (use.target(before.keys) != use.target(names.keys)) throw NoteConflict()
            }
        }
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
    fun requireSettled() {
        if (journals().any { Files.exists(it) } || Files.exists(relocation)) throw IOException("Conclua a recuperação antes de continuar.")
    }

    fun rejectOverlap(uri: Uri, name: String?) {
        if (uri.authority != tree.authority) return
        val current = Documents.getDocumentId(base).pathKey()
        val parent = Documents.getTreeDocumentId(uri)
        val next = (name?.let { childId(parent, it) } ?: parent).pathKey()
        if (next != current && (next.startsWith(childId(current, "")) || current.startsWith(childId(next, ""))))
            throw IOException("Escolha uma pasta separada da raiz atual.")
    }

    private val activity get() = context.getSharedPreferences("activity-$scope", 0)

    private fun observed(note: Note, file: TreeEntry, preserve: Boolean = false): Note {
        val key = note.id.toString()
        val previous = activity.getString(key, null)?.split('|')
        val time = if (preserve || previous?.first() == note.revision)
            previous?.getOrNull(1)?.toLongOrNull() ?: note.updatedAt else note.updatedAt
        val created = previous?.getOrNull(2)?.toLongOrNull() ?: note.createdAt
        val record = listOf(note.revision, time, created ?: "", file.stamp.modified, file.path).joinToString("|")
        if (activity.getString(key, null) != record && !activity.edit().putString(key, record).commit())
            throw IOException("Falha ao registrar atividade da nota.")
        return note.copy(updatedAt = time, createdAt = created)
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
        if (physical) return observed(Markdown.physicalNote(id, file.name, text, time, hash,
            file.path.parentDir()), file)
        return Markdown.sharedNote(id, text, time, hash, file.path.parentDir())
    }

    private fun validateName(name: String) {
        checkSpacePaths(name, emptySet())
        if (physical && (deviceName(name) || name.endsWith('.') || name.endsWith(' ') || name.toByteArray().size > 255))
            throw IOException("Nome de arquivo incompatível.")
        if (name.isBlank() || name == "." || name == ".." || name.any { it in "/\\:*?\"<>|" || it.isISOControl() })
            throw IOException("Escolha um nome válido para a pasta.")
    }

    private fun create(parent: Uri, name: String, mime: String = "application/octet-stream"): TreeEntry {
        val uri = Documents.createDocument(resolver, parent, mime, name) ?: throw IOException("Não foi possível criar $name.")
        val created = stat(uri, parent)
        if (Documents.getDocumentId(created.uri) != childId(Documents.getDocumentId(parent), created.name))
            throw SpaceProblem("O provedor criou um documento fora da pasta solicitada.")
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
        if (result.name != name || Documents.getDocumentId(result.uri) != childId(Documents.getDocumentId(entry.parent), name))
            throw IOException("Conflito de nome ao renomear.")
        return result
    }

    private fun put(entry: TreeEntry, raw: ByteArray) {
        val output = resolver.openOutputStream(entry.uri, "wt") ?: throw IOException("Sem acesso para gravação.")
        output.use { it.write(raw) }
        if (!bytes(entry).contentEquals(raw)) throw IOException("Falha ao conferir gravação.")
    }

    // O original permanece intacto até a conferência do temporário. A troca SAF não é atômica.
    private fun replace(old: TreeEntry?, parent: Uri, name: String, raw: ByteArray, expected: String?,
                        restore: Pair<String, UUID>? = null, logFile: Path = journal, digest: String = revision(raw)): TreeEntry {
        checkParent(parent)
        recover(logFile)
        val token = UUID.randomUUID()
        val tmp = "vibrancy-$token.tmp"
        val backup = "vibrancy-$token.bak"
        val log = Properties().apply {
            restore?.let { (path, id) ->
                setProperty("binding", path)
                setProperty("restoreId", id.toString())
            }
            setProperty("parent", parent.toString())
            setProperty("name", name)
            setProperty("temp", tmp)
            setProperty("backup", backup)
            setProperty("old", expected.orEmpty())
            setProperty("new", digest)
            if (old != null && old.path.filenameId() == null && movedIds.contains(old.path))
                setProperty("binding", old.path)
        }
        replaceAtomically(logFile) { path -> Files.newOutputStream(path).use { log.store(it, null) } }
        try {
            val stage = create(parent, tmp)
            put(stage, raw)
            var moved: TreeEntry? = null
            if (old != null) {
                if (revision(bytes(old)) != expected) throw NoteConflict()
                moved = rename(old, backup)
                if (revision(bytes(moved)) != expected) throw NoteConflict()
            } else checkName(parent, name)
            val result = rename(stage, name)
            if (!bytes(result).contentEquals(raw)) throw IOException("Conteúdo divergente após substituição.")
            if (moved != null) {
                if (revision(bytes(moved)) != expected) throw NoteConflict()
                remove(moved)
            }
            confirmBinding(log)
            Files.deleteIfExists(logFile)
            return result
        } catch (error: Exception) {
            recover(logFile)
            throw error
        }
    }

    private val bindingLock = Any()

    private fun confirmBinding(log: Properties) = synchronized(bindingLock) {
        val path = log.getProperty("binding") ?: return
        val edit = movedIds.edit()
        log.getProperty("restoreId")?.let { id ->
            if (movedIds.contains(path) && movedIds.getString(path, null) != id) throw NoteConflict()
            edit.putString(path, id)
            if (physical) edit.remove("/retired/$path")
        }
        if (!edit.putString("/hash/$path", log.getProperty("new")).commit())
            throw IOException("Falha ao confirmar o vínculo de $path.")
    }

    // Antes de qualquer escrita (inclusive retomada), conferir a raiz e cada
    // ancestral físico. Nunca confiar na URI persistida como autorização.
    private fun checkParent(parent: Uri) {
        val baseDoc = Documents.getDocumentId(base)
        val id = Documents.getDocumentId(parent)
        verifyRoot()
        if (id == baseDoc) return
        val prefix = childId(baseDoc, "")
        if (!id.startsWith(prefix)) throw SpaceProblem("Destino fora da raiz ativa.")
        val path = id.removePrefix(prefix)
        checkSpacePaths(path, boundaries)
        var current = baseDoc
        for (part in path.split('/')) {
            current = childId(current, part)
            if (hasDocument(document(current), controlDirectory))
                throw SpaceProblem("Outra coleção ocupa o destino. Reabra a pasta.")
        }
    }

    private fun recover(logFile: Path) {
        if (!Files.exists(logFile)) return
        val log = Properties().apply { Files.newInputStream(logFile).use { load(it) } }
        val previous = Uri.parse(log.getProperty("parent"))
        if (previous.authority != tree.authority) throw NoteConflict()
        val parent = document(Documents.getDocumentId(previous))
        checkParent(parent)
        val name = log.getProperty("name")
        validateName(name)
        val items = children(parent).associateBy { it.name }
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
        Files.deleteIfExists(logFile)
    }

    @Synchronized fun save(note: Note): Note = documentIO {
        if (Files.exists(relocation)) throw IOException("Reabra a pasta para concluir a movimentação.")
        val old = notes[note.id]
        if ((old == null) != (note.revision == null)) throw NoteConflict()
        if (old == null && identities.values.any { it.id == note.id }) throw NoteConflict()
        val legacy = physical && old != null && note.hasLegacyHeading
        val requested = if (!physical) null else if (old != null && (legacy || note.title == old.name.dropLast(3))) old.name
            else physicalTitle(note.title) + ".md"
        if (physical && old != null && (old.name != note.confirmedName || note.directory != old.path.parentDir())) throw NoteConflict()
        if (physical && old == null) {
            checkName(existingFolder(note.directory), requireNotNull(requested))
            val path = note.directory.child(requested)
            if (path.filenameId() != null || movedIds.contains(path))
                throw IOException("Nome com vínculo anterior. Escolha outro título.")
        }
        val raw = if (physical && !legacy) note.body.toByteArray() else Markdown.sharedBytes(note)
        if (raw.size > noteLimit) throw IOException("Nota grande demais para editar neste aparelho.")
        if (physical && old != null && old.name != requested) {
            val current = read(note.id)
            if (current.revision != note.revision) throw NoteConflict()
            val destination = old.path.parentDir().child(requireNotNull(requested))
            if (destination.filenameId() != null) throw IOException("Nome reservado ao formato legado.")
            val committed = if (current.body == note.body) current else save(note.copy(title = current.title))
            relocate(old.path, destination, committed.header())
            return@documentIO read(note.id)
        }
        if (physical && old != null && revision(raw) == note.revision) return@documentIO read(note.id).also {
            if (it.revision != note.revision) throw NoteConflict()
        }
        val name = old?.name ?: requested ?: "${note.id}.md"
        val parent = old?.parent ?: existingFolder(note.directory)
        val path = old?.path ?: note.directory.child(name)
        // Se o processo cair após a troca, releia mesmo com carimbo idêntico.
        if (old != null) catalog?.remove(note.id)
        val result = replace(old, parent, name, raw, note.revision,
            if (physical && old == null) path to note.id else null).copy(path = path)
        notes[note.id] = result
        names[path] = result
        if (old == null) {
            identities[path] = Identity(note.id, if (physical) IdentityOrigin.Binding else IdentityOrigin.Assigned)
            publishPaths()
        }
        val saved = note.copy(updatedAt = result.stamp.updatedAt, revision = revision(raw))
        if (!physical) saved else observed(saved.copy(title = if (legacy) saved.title else name.dropLast(3), confirmedName = name,
            createdAt = if (old == null) result.stamp.updatedAt else note.createdAt), result)
    }

    @Synchronized fun delete(note: Note) = documentIO {
        val old = entry(note.id)
        checkParent(old.parent)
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
        val id = Documents.getDocumentId(parent)
        val uri = Documents.buildChildDocumentsUriUsingTree(tree, id)
        val columns = arrayOf(D.COLUMN_DOCUMENT_ID, D.COLUMN_DISPLAY_NAME)
        val key = name.pathKey()
        val title = if (physical && name.isNotePath()) name.dropLast(3).trim().pathKey() else null
        val cursor = resolver.query(uri, columns, null, null, null) ?: throw IOException("Pasta inacessível.")
        cursor.use {
            while (it.moveToNext()) {
                val child = it.getString(1) ?: throw IOException("Documento sem nome.")
                if (child.isEmpty() || child == "." || child == ".." || '/' in child ||
                    it.getString(0) != childId(id, child)) throw SpaceProblem("Filho fora da pasta esperada.")
                if (child.pathKey() == key || (title != null && child.isNotePath() &&
                        child.dropLast(3).trim().pathKey() == title)) throw NameInUse()
            }
            if (it.extras.getBoolean(Documents.EXTRA_LOADING) || it.extras.getString(Documents.EXTRA_ERROR) != null)
                throw IOException("Listagem incompleta. Tente novamente.")
        }
    }

    @Synchronized fun newFolder(path: String): Unit = documentIO {
        checkSpacePaths(path, boundaries)
        if (path == "attachments") {
            refresh()
            auditRoot()
        }
        val parent = existingFolder(path.parentDir())
        val name = path.substringAfterLast('/')
        checkParent(parent)
        checkName(parent, name)
        val created = create(parent, name, D.MIME_TYPE_DIR).copy(path = path)
        names[path] = created
        folders[path] = created.uri
    }

    @Synchronized fun removeEmpty(path: String): Unit = documentIO {
        val source = names[path]?.takeIf { it.directory } ?: throw IOException("Pasta indisponível.")
        checkParent(source.uri)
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
        if (snapshot.values.any { !it.directory && !it.path.isNotePath() && !it.path.isImagePath() })
            throw IOException("A pasta contém arquivos não gerenciados.")
        val caseOnly = physical && from.parentDir() == to.parentDir() && from.pathKey() == to.pathKey()
        if (!caseOnly && to.pathKey().under(from.pathKey())) throw IOException("Destino dentro da própria pasta.")
        refresh()
        checkIdentities(identities)
        if (snapshot != names.filterKeys { it.under(from) }) throw NoteConflict()
        checkSpacePaths(to, boundaries)
        if (boundaries.any { it.under(from) }) throw SpaceProblem("A pasta contém outro espaço.")
        val source = names[from] ?: throw IOException("Origem indisponível.")
        if (source.directory != (header == null)) throw IOException("A origem mudou.")
        val target = existingFolder(to.parentDir())
        val name = to.substringAfterLast('/')
        fun verifyDestination() {
            if (!caseOnly) return checkName(target, name)
            validateName(name)
            val candidate = children(target).singleOrNull { it.name.pathKey() == name.pathKey() }
            if (candidate?.uri != source.uri || candidate.name != source.name) throw NoteConflict()
        }
        verifyDestination()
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
        val projected = names.keys.mapTo(mutableSetOf()) { destination(it) }
        val bindings = movedIds.all
        val links = if (physical) LinkMove(names.filterValues { !it.directory }.keys.associateWith(::destination)) else null
        if (physical) plan.setProperty("links", "2")
        val verifiedImages = mutableSetOf<String>()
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
            val changed = links?.rewrite(file.path, raw)?.utf8() ?: rebaseLinks(text, file.path, next) { if (it in names) destination(it) else null }
            val expectedImages = imageUses(text, file.path).map {
                val original = it.target(names.keys)
                if (original == null && file.path.parentDir() != next.parentDir())
                    throw IOException("Confira as imagens indisponíveis antes de mover a nota.")
                original?.let { path ->
                    if ((next != file.path || destination(path) != path) && it.expected != null && verifiedImages.add(path)) {
                        val entry = names.getValue(path)
                        checkParent(entry.parent)
                        val data = bytes(entry)
                        verifyAddress(path, data, revision(data))
                    }
                    destination(path)
                }
            }.toList()
            if (imageUses(changed, next).map { it.target(projected) }.toList() != expectedImages)
                throw IOException("A movimentação mudaria o destino de uma imagem.")
            if (physical && (changed != text || file.path != next)) {
                plan.setProperty("activity/${file.path}", id.toString())
                observed(Note(id, updatedAt = file.stamp.updatedAt, revision = revision(raw)), file)
            }
            if (changed != text) {
                if (changed.toByteArray().size > noteLimit) throw IOException("Nota muito grande após ajuste de links.")
                if (file.path == next) plan.setProperty("old/${file.path}", boundHash ?: revision(raw))
                plan.setProperty("new/${file.path}", revision(changed.toByteArray()))
            }
        }
        if (header != null && (paths[header.id] != from || plan.getProperty("old/$from") != header.revision ||
                revision(bytes(source)) != header.revision)) throw NoteConflict()
        checkParent(source.parent)
        checkParent(target)
        verifyDestination()
        replaceAtomically(relocation) { path -> Files.newOutputStream(path).use { plan.store(it, null) } }
        catalog?.invalidateObservations()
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
        val links = if (plan.getProperty("links") == "2") LinkMove(files.values.filterNot { it.directory }
            .associate { (if (it.path.under(to)) from + it.path.removePrefix(to) else it.path) to it.path }) else null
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
            val adjusted = links?.rewrite(previous, raw) ?: rebaseLinks(raw.utf8(), previous, path) {
                destination(it).takeIf { dest -> dest in files }
            }.toByteArray()
            if (revision(adjusted) != plan.getProperty("new/$previous")) throw NoteConflict()
            files[path] = replace(file, file.parent, file.name, adjusted, hash).copy(path = path)
        }
        for (previous in affected) {
            val id = plan.getProperty("activity/$previous")?.let(UUID::fromString) ?: continue
            val file = files.getValue(destination(previous))
            val hash = plan.getProperty("new/$previous") ?: plan.getProperty("old/$previous")
            if (revision(bytes(file)) != hash) throw NoteConflict()
            observed(Note(id, updatedAt = file.stamp.updatedAt, revision = hash), file, preserve = true)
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
                (file.name.substringBeforeLast('.').matches(uuidPattern) || expectedHash(file.path) != null)
        }
        if (managed || physical) protectAttachments("attachments")
    }

    private fun protectAttachments(directory: String) {
        val path = directory.child(".nomedia")
        if (path in names) return
        // Alguns provedores recusam arquivos ocultos. A leitura e a recuperação
        // da coleção devem continuar disponíveis mesmo nesses casos.
        try {
            if (discover(path) != null) return
            names[path] = documentIO {
                val parent = existingFolder(directory)
                checkParent(parent)
                create(parent, ".nomedia").copy(path = path)
            }
        } catch (_: IOException) {
            android.util.Log.w("Vibrancy", "Não foi possível criar .nomedia nos anexos.")
        }
    }

    // Apenas notas novas de um ZIP validado. Nenhum auxiliar escreve em names.
    @Synchronized fun addNotes(batch: List<Pair<String, ByteArray>>, space: Map<String, Identity>?,
                               executor: BatchExecutor) = documentIO {
        val logs = journals()
        val titles = mutableSetOf<Pair<Uri, String>>()
        val parents = batch.map { (path, _) ->
            checkSpacePaths(path, boundaries)
            val parent = existingFolder(path.parentDir())
            val name = path.substringAfterLast('/')
            validateName(name)
            if (!path.isNotePath() || path in names ||
                !titles.add(parent to name.dropLast(3).trim().pathKey())) throw NameInUse()
            parent
        }
        val written = executor.map(batch) { index, (path, raw) ->
            val binding = space?.get(path)?.takeIf { it.origin == IdentityOrigin.Binding }?.let { path to it.id }
            replace(null, parents[index], path.substringAfterLast('/'), raw, null, binding, logs[index]).copy(path = path)
        }
        for (file in written) names[file.path] = file
    }

    @Synchronized fun addFile(path: String, raw: ByteArray, identity: Identity? = null) =
        publishFile(path, raw, identity, revision(raw))

    private fun publishFile(path: String, raw: ByteArray, identity: Identity?, digest: String): Unit = documentIO {
        checkSpacePaths(path, boundaries)
        val parent = existingFolder(path.parentDir())
        val name = path.substringAfterLast('/')
        validateName(name)
        if (path in names) throw IOException("Conflito em $path.")
        if (path.isImagePath()) {
            val parts = path.parentDir().split('/')
            val index = parts.indexOfFirst { it.equals("attachments", true) }
            if (index >= 0) protectAttachments(parts.take(index + 1).joinToString("/"))
        }
        val binding = identity?.takeIf { it.origin == IdentityOrigin.Binding }?.let { path to it.id }
        names[path] = replace(null, parent, name, raw, null, binding, digest = digest).copy(path = path)
    }

    @Synchronized fun addImage(extension: String? = null, raw: ByteArray): String = documentIO {
        val actual = imageExtension(raw)
        if (extension != null && actual != extension) throw InvalidImage()
        val digest = revision(raw)
        val name = "$digest.$actual"
        val path = "attachments/$name"
        synchronized(imagePublication) {
            discover("attachments")
            folder("attachments")
            // O nome é um hash conhecido. Evite listar todos os anexos para provar ausência.
            val existing = names[path] ?: if (hasDocument(existingFolder("attachments"), name))
                discover(path) ?: throw NoteConflict() else null
            if (existing == null) publishFile(path, raw, null, digest) else {
                if (existing.directory) throw ImageMismatch()
                checkParent(existing.parent)
                if (!bytes(existing).contentEquals(raw)) throw ImageMismatch()
            }
        }
        names[path]?.let { catalog?.observe(it, digest, actual) }
        name
    }
}
