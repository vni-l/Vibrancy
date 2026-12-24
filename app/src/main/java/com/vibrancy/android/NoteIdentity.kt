package com.vibrancy.android

import java.io.IOException
import java.util.UUID

internal enum class IdentityOrigin { Assigned, Filename, Binding, Path, Conflict }

internal fun String.filenameId(): UUID? {
    val stem = substringAfterLast('/').dropLast(3)
    return if (isNotePath() && uuidPattern.matches(stem)) UUID.fromString(stem) else null
}

internal data class Identity(val id: UUID, val origin: IdentityOrigin)

// As chaves iniciadas por / não podem colidir com caminhos relativos do inventário.
internal fun identifyNotes(scope: String, paths: Iterable<String>, bindings: Map<String, *>,
                           hash: (String) -> String): Map<String, Identity> {
    val result = linkedMapOf<String, Identity>()
    val owners = mutableMapOf<UUID, String>()
    fun conflict(path: String) {
        result[path] = result.getValue(path).copy(origin = IdentityOrigin.Conflict)
    }
    for (path in paths) {
        val canonical = path.filenameId()
        val value = bindings[path] as? String
        val bound = value?.takeIf(uuidPattern::matches)?.let(UUID::fromString)
        val id = canonical ?: bound ?: UUID.nameUUIDFromBytes("$scope/$path".toByteArray())
        val origin = when {
            value != null && bound != id -> IdentityOrigin.Conflict
            canonical != null -> IdentityOrigin.Filename
            bindings.containsKey("/retired/$path") -> IdentityOrigin.Conflict
            bound == null -> IdentityOrigin.Path
            bindings["/hash/$path"] == null || bindings["/hash/$path"] != hash(path) -> IdentityOrigin.Conflict
            else -> IdentityOrigin.Binding
        }
        result[path] = Identity(id, origin)
        for (claim in listOfNotNull(id, bound)) {
            val other = owners.putIfAbsent(claim, path)
            if (other != null && other != path) {
                conflict(other)
                conflict(path)
            }
        }
    }
    return result
}

internal fun checkIdentities(identities: Map<String, Identity>) {
    val conflicts = identities.filterValues { it.origin == IdentityOrigin.Conflict }
    if (conflicts.isNotEmpty()) throw IOException("Identidade incerta. Confira no gerenciador de arquivos e separe as cópias antes de continuar: " +
        conflicts.keys.take(4).joinToString())
}

internal fun linkedNote(source: String, embed: NoteEmbed, ids: Map<String, UUID>, paths: Map<UUID, String>): UUID? {
    val target = resolvePath(source, embed.reference) ?: return null
    val found = ids[target]
    val canonical = target.filenameId()
    if (found != null) return found.takeIf { canonical == null || canonical == it }
    return embed.id.takeIf { embed.path == null && paths[it]?.filenameId() == it }
}

// true apenas se ainda for necessário escrever a revisão planejada.
internal fun checkMoveRevision(plan: java.util.Properties, previous: String, hash: String): Boolean {
    val old = plan.getProperty("old/$previous") ?: throw IOException("Sem revisão de origem para $previous.")
    val next = plan.getProperty("new/$previous")
    if (hash == next) return false
    if (hash != old) throw IOException("Conflito em $previous após movimentação. Confira os arquivos.")
    return next != null
}

internal fun moveLocation(plan: java.util.Properties, files: Set<String>): String {
    val from = plan.getProperty("from") ?: throw NoteConflict()
    val to = plan.getProperty("to") ?: throw NoteConflict()
    if ((from in files) == (to in files)) throw IOException("Movimentação ambígua. Confira $from e $to.")
    val location = if (from in files) from else to
    val expected = mutableSetOf<String>()
    for (key in plan.stringPropertyNames()) {
        if (!key.startsWith("id/") && !key.startsWith("dir/") && !key.startsWith("file/")) continue
        val previous = key.substringAfter('/')
        if (!previous.under(from) || (key.startsWith("id/") && !plan.containsKey("old/$previous")))
            throw IOException("Plano incompleto. Confira $previous.")
        expected += location + previous.removePrefix(from)
    }
    if (files.filter { it.under(location) }.toSet() != expected)
        throw IOException("Conjunto de arquivos alterado em $location. Confira a movimentação.")
    return location
}

internal data class ReviewTarget(
    val path: String,
    val previous: String? = null,
    val id: UUID? = null,
    val expectedHash: String? = null,
)

internal data class ReviewedNote(val target: ReviewTarget, val hash: String, val preview: String) {
    val canReconnect get() = target.id != null && (target.expectedHash == null || target.expectedHash == hash)
}

// Um nome coincidente só sugere revisão. O conteúdo é lido ao selecionar a sugestão.
internal fun reviewTargets(identities: Map<String, Identity>, bindings: Map<String, *>,
                          occupied: Set<String>): List<ReviewTarget> {
    val missing = bindings.keys.filter { !it.startsWith('/') && it.isNotePath() && it !in occupied &&
        bindings["/hash/$it"] is String }.groupBy { it.substringAfterLast('/') }
    if (missing.isEmpty() && identities.values.none { it.origin == IdentityOrigin.Conflict }) return emptyList()
    val counts = identities.values.groupingBy { it.id }.eachCount()
    val result = mutableListOf<ReviewTarget>()
    for ((path, identity) in identities) {
        if (identity.origin == IdentityOrigin.Conflict) {
            val rebind = path.filenameId() == null && counts[identity.id] == 1 &&
                bindings[path] == identity.id.toString() && "/retired/$path" !in bindings
            result += if (rebind) ReviewTarget(path, path, identity.id) else ReviewTarget(path)
        } else if (identity.origin == IdentityOrigin.Path) {
            val previous = missing[path.substringAfterLast('/')]?.singleOrNull() ?: continue
            val value = bindings[previous] as? String ?: continue
            if (!uuidPattern.matches(value)) continue
            val id = UUID.fromString(value)
            if (id !in counts) result += ReviewTarget(path, previous, id, bindings["/hash/$previous"] as String)
        }
    }
    return result
}
