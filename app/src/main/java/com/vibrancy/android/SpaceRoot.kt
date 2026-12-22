package com.vibrancy.android

import java.io.IOException
import java.util.UUID

internal const val controlDirectory = ".vibrancy"
internal const val markerName = "space.json"
internal const val markerLimit = 4096
internal const val rootWarning = "Há referências acima desta pasta. Selecione a raiz completa do espaço em Armazenamento."

internal fun String.isControl() = equals(controlDirectory, ignoreCase = true)

private fun String.isSpacePath() = split('/').none {
    it.isEmpty() || it == "." || it == ".." || it.isControl() || it.isMarkerStage() || '\\' in it || it.any(Char::isISOControl)
}

// Preserve o escopo histórico das pastas sem marcador. A concessão do pai e a da
// própria pasta identificam a mesma localização no provedor local.
internal fun locationKey(authority: String, document: String) =
    UUID.nameUUIDFromBytes("$authority|$document".toByteArray()).toString()

internal fun instanceKey(location: String, spaceId: UUID?, adoptedHere: Boolean): String =
    if (spaceId == null || adoptedHere) location
    else UUID.nameUUIDFromBytes("$location|$spaceId".toByteArray()).toString()

internal class SpaceProblem(message: String) : IOException(message)

internal fun markerBytes(id: UUID) =
    """{"format":1,"spaceId":"$id","attachments":"attachments"}""".toByteArray()

// Perfil JSON restrito a três campos ASCII sem escapes. Não aceitar a tolerância
// de JSONObject a chaves repetidas, coerção numérica ou sintaxe não JSON.
private val field = Regex("""[ \t\r\n]*"([a-zA-Z]+)"[ \t\r\n]*:[ \t\r\n]*("[a-zA-Z0-9-]+"|0|[1-9][0-9]*)[ \t\r\n]*""")

internal fun parseMarker(bytes: ByteArray): UUID {
    fun invalid(): Nothing = throw SpaceProblem("Marcador space.json inválido. Preserve a pasta e confira o arquivo.")
    if (bytes.size > markerLimit) invalid()
    val json = bytes.toString(Charsets.US_ASCII).trim(' ', '\t', '\r', '\n')
    if (!json.startsWith('{') || !json.endsWith('}')) invalid()
    val fields = mutableMapOf<String, String>()
    for (part in json.drop(1).dropLast(1).split(',')) {
        val (_, key, value) = field.matchEntire(part)?.groupValues ?: invalid()
        if (fields.put(key, value) != null) invalid()
    }
    val version = fields["format"]?.toIntOrNull() ?: invalid()
    if (version > 1) throw SpaceProblem("Este espaço exige uma versão mais recente do Vibrancy.")
    if (version != 1 || fields.size != 3 || fields["attachments"] != "\"attachments\"") invalid()
    val raw = fields["spaceId"]?.removeSurrounding("\"") ?: invalid()
    if (!uuidPattern.matches(raw) || raw == UUID(0, 0).toString()) invalid()
    return UUID.fromString(raw)
}

// Publicar apenas uma pasta nova e completa. Se houver interrupção, o temporário
// fica reservado e não se presume que uma pasta encontrada pertença ao aplicativo.
internal fun publishMarker(
    current: () -> UUID?, stage: (ByteArray) -> () -> Unit,
): UUID {
    fun requireAbsent() {
        if (current() != null) throw SpaceProblem("Já existe um espaço nesta pasta.")
    }
    requireAbsent()
    val id = UUID.randomUUID()
    val publish = stage(markerBytes(id))
    requireAbsent()
    publish()
    if (current() != id) throw SpaceProblem("Não foi possível confirmar o marcador publicado.")
    return id
}

internal fun String.isMarkerStage() = startsWith(".vibrancy-") && endsWith(".tmp") &&
    uuidPattern.matches(removePrefix(".vibrancy-").removeSuffix(".tmp"))

internal fun checkSpacePaths(path: String, boundaries: Set<String>) {
    if (!path.isSpacePath() ||
        boundaries.any { path.pathKey().under(it.pathKey()) })
        throw SpaceProblem("O caminho pertence à área de controle ou a outro espaço.")
}
