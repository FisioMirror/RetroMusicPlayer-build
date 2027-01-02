package code.name.monkey.retromusic.service.identity

/**
 * TrackAssetId / CanonicalWorkId — IDs canónicos para tracking de canciones.
 *
 * Resuelve el problema de identificar la misma "obra musical" (canción) a pesar de:
 *  - Diferentes archivos (MP3, FLAC, etc.)
 *  - Diferentes ediciones (original, remaster, live, etc.)
 *  - Diferentes metadatos (título/artist con variantes)
 *
 *  - [TrackAssetId] identifica un archivo físico específico.
 *  - [CanonicalWorkId] identifica la obra musical abstracta (agrupa todas las ediciones).
 *
 * Lógica 100% pura: sin Android, sin red.
 */
object TrackIdentity {

    /**
     * ID de un asset físico (archivo de audio específico).
     *
     * Se deriva de: ruta canónica + tamaño + hash parcial.
     */
    data class TrackAssetId(
        val canonicalPath: String,
        val sizeBytes: Long,
        val partialHash: String
    ) {
        /** ID estable como string para persistencia. */
        val id: String get() = "$canonicalPath|$sizeBytes|$partialHash"

        companion object {
            fun from(path: String, size: Long, hash: String): TrackAssetId =
                TrackAssetId(canonicalizePath(path), size, hash)

            private fun canonicalizePath(path: String): String =
                path.trim().replace("\\", "/").replace(Regex("/+"), "/")
        }
    }

    /**
     * ID canónico de una obra musical (agrupa todas las ediciones/versiones).
     *
     * Se deriva de: artista normalizado + título normalizado (sin sufijos de edición).
     */
    data class CanonicalWorkId(
        val normalizedArtist: String,
        val normalizedTitle: String,
        val originalYear: Int
    ) {
        /** ID estable como string. */
        val id: String get() = "$normalizedArtist|$normalizedTitle|$originalYear"

        companion object {
            fun from(artist: String, title: String, year: Int): CanonicalWorkId =
                CanonicalWorkId(
                    normalize(artist),
                    normalizeTitle(title),
                    if (year > 0) year else 0
                )

            private fun normalize(value: String): String {
                if (value.isBlank()) return ""
                val noAccents = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
                    .replace(Regex("\\p{M}+"), "")
                return noAccents.lowercase()
                    .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                    .trim()
            }

            private fun normalizeTitle(title: String): String {
                var result = normalize(title)
                // Remover sufijos comunes de edición
                val suffixes = listOf(
                    " remaster", " remastered", " deluxe", " expanded", " special edition",
                    " live", " en vivo", " acustico", " acústico", " acoustic",
                    " single", " ep", " remix", " edit", " version"
                )
                for (suffix in suffixes) {
                    result = result.removeSuffix(suffix).trim()
                }
                return result
            }
        }
    }

    /**
     * Grupo de assets que pertenecen a la misma obra canónica.
     */
    data class WorkGroup(
        val workId: CanonicalWorkId,
        val assets: List<TrackAssetId>,
        val displayTitle: String,
        val displayArtist: String
    )

    /**
     * Agrupa assets por obra canónica.
     *
     * @param assets Lista de assets con metadatos.
     * @return Mapa de CanonicalWorkId → WorkGroup.
     */
    fun groupByWork(
        assets: List<Pair<TrackAssetId, Pair<String, String>>> // (asset, (artist, title))
    ): Map<CanonicalWorkId, WorkGroup> {
        val groups = mutableMapOf<CanonicalWorkId, MutableList<TrackAssetId>>()
        val displayInfo = mutableMapOf<CanonicalWorkId, Pair<String, String>>()

        for ((asset, metadata) in assets) {
            val (artist, title) = metadata
            val workId = CanonicalWorkId.from(artist, title, 0)
            groups.getOrPut(workId) { mutableListOf() }.add(asset)
            displayInfo.putIfAbsent(workId, artist to title)
        }

        return groups.mapValues { (workId, assetList) ->
            val (artist, title) = displayInfo[workId] ?: ("" to "")
            WorkGroup(
                workId = workId,
                assets = assetList,
                displayTitle = title,
                displayArtist = artist
            )
        }
    }

    /**
     * Determina si dos assets pertenecen a la misma obra.
     *
     * @param asset1 Primer asset con metadatos.
     * @param asset2 Segundo asset con metadatos.
     * @return true si son la misma obra canónica.
     */
    fun isSameWork(
        asset1: Pair<String, String>, // (artist, title)
        asset2: Pair<String, String>
    ): Boolean {
        val work1 = CanonicalWorkId.from(asset1.first, asset1.second, 0)
        val work2 = CanonicalWorkId.from(asset2.first, asset2.second, 0)
        return work1.id == work2.id
    }
}
