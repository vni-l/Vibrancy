package com.vibrancy.android

import java.io.IOException
import java.util.UUID

internal const val manifestName = "vibrancy-space.tsv"

// Os caminhos do ZIP já excluem tabulações e quebras de linha.
internal fun spaceManifest(version: String, folders: Collection<String>, hashes: Map<String, String>,
                           identities: Map<String, Identity>, missing: Int = 0): ByteArray = buildString {
    if (missing > 0) append("vibrancy-space\t2\t$version\t${folders.size + hashes.size}\t$missing\n")
    else append("vibrancy-space\t1\t$version\t${folders.size + hashes.size}\n")
    for (folder in folders) append("D\t$folder\n")
    for ((path, hash) in hashes) {
        if (path.isNotePath()) {
            val identity = identities.getValue(path)
            append("N\t$path\t$hash\t${identity.origin}\t${identity.id}\n")
        } else append("I\t$path\t$hash\n")
    }
}.toByteArray()

internal fun verifySpace(raw: ByteArray, folders: Set<String>, hashes: Map<String, String>): Map<String, Identity> {
    fun expect(ok: Boolean) {
        if (!ok) throw IOException("Inventário do espaço inválido ou divergente.")
    }
    val lines = raw.utf8().lineSequence().iterator()
    val header = lines.next().split('\t', limit = 5)
    expect(header.size in 4..5 && header[0] == "vibrancy-space")
    when (header[1]) {
        "1" -> expect(header.size == 4)
        "2" -> expect(header.size == 5 && (header[4].toIntOrNull() ?: 0) > 0)
        else -> throw IOException("Versão do espaço não suportada.")
    }
    expect(header[2].matches(Regex("[A-Za-z0-9.-]{1,80}")) && header[3] == (folders.size + hashes.size).toString())
    val identities = mutableMapOf<String, Identity>()
    val seen = mutableSetOf<String>()
    val ids = mutableSetOf<UUID>()
    repeat(folders.size + hashes.size) {
        expect(lines.hasNext())
        val fields = lines.next().split('\t', limit = 6)
        expect(fields.size >= 2)
        val path = fields[1]
        expect(seen.add(path))
        when (fields[0]) {
            "D" -> expect(fields.size == 2 && path in folders)
            "I" -> expect(fields.size == 3 && path.isImagePath() && hashes[path] == fields[2])
            "N" -> {
                expect(fields.size == 5 && path.isNotePath() && hashes[path] == fields[2] && uuidPattern.matches(fields[4]))
                val id = UUID.fromString(fields[4])
                expect(ids.add(id))
                val origin = when (fields[3]) {
                    "Filename" -> IdentityOrigin.Filename
                    "Binding" -> IdentityOrigin.Binding
                    "Path" -> IdentityOrigin.Path
                    else -> throw IOException("Origem de identidade desconhecida.")
                }
                expect(path.filenameId() == if (origin == IdentityOrigin.Filename) id else null)
                identities[path] = Identity(id, origin)
            }
            else -> throw IOException("Tipo de entrada desconhecido.")
        }
    }
    expect(lines.hasNext() && lines.next().isEmpty() && !lines.hasNext())
    return identities
}

internal fun partialManifest(raw: ByteArray): Boolean {
    val fields = raw.copyOf(minOf(raw.size, 160)).toString(Charsets.UTF_8).substringBefore('\n').split('\t')
    return fields[1] == "2" || Regex("-partial-[0-9]+$").containsMatchIn(fields[2])
}
