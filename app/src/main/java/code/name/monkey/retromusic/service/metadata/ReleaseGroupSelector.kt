package code.name.monkey.retromusic.service.metadata

/**
 * A3 — Selector de release/edición para metadatos de canciones.
 *
 * Cuando una canción tiene múltiples releases/ediciones (original, remaster, deluxe,
 * live, etc.), este objeto ayuda a:
 *  1. Comparar releases por año, tipo y título.
 *  2. Seleccionar el release más apropiado (original > remaster > deluxe > live).
 *  3. Extraer el año original vs. año de reedición.
 *
 * Lógica 100 % pura: sin Android, sin red. Los datos se proven de MusicBrainz/AcoustID
 * y se procesan aquí para la toma de decisiones.
 */
object ReleaseGroupSelector {

    /** Información de un release/edición. */
    data class ReleaseInfo(
        val id: String,
        val title: String,
        val type: String = "",          // Album, Single, EP, etc.
        val year: Int = 0,               // 0 = desconocido
        val country: String = "",
        val isOfficial: Boolean = true,
        val date: String = ""            // YYYY-MM-DD si está disponible
    ) {
        /** ¿Es una reedición (no el release original)? */
        val isReissue: Boolean get() = type.lowercase().contains("reissue") ||
            type.lowercase().contains("remaster") ||
            title.lowercase().contains("remaster") ||
            title.lowercase().contains("deluxe") ||
            title.lowercase().contains("expanded")

        /** ¿Es una versión en vivo? */
        val isLive: Boolean get() = type.lowercase().contains("live") ||
            title.lowercase().contains("live") ||
            title.lowercase().contains("en vivo")

        /** ¿Es una versión acústica? */
        val isAcoustic: Boolean get() = title.lowercase().contains("acústico") ||
            title.lowercase().contains("acustico") ||
            title.lowercase().contains("acoustic")

        /** ¿Es un single? */
        val isSingle: Boolean get() = type.lowercase() == "single"

        /** ¿Es un EP? */
        val isEp: Boolean get() = type.lowercase() == "ep"
    }

    /** Resultado de la selección de release. */
    data class SelectionResult(
        val selected: ReleaseInfo,
        val originalYear: Int,           // Año del release original
        val releaseYear: Int,            // Año del release seleccionado
        val isReissue: Boolean,
        val reason: String               // Por qué se seleccionó este release
    )

    /**
     * Selecciona el release más apropiado de una lista de candidatos.
     *
     * Prioridad:
     *  1. Release original (no reissue, no live, no acoustic) con año más antiguo
     *  2. Si no hay original, el menos "alterado" (remaster > deluxe > live > acoustic)
     *  3. Desempate por año más antiguo
     *
     * @param candidates Lista de releases candidatos.
     * @return Resultado con el release seleccionado y metadatos.
     */
    fun selectBestRelease(candidates: List<ReleaseInfo>): SelectionResult? {
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) {
            val only = candidates.first()
            return SelectionResult(
                selected = only,
                originalYear = only.year,
                releaseYear = only.year,
                isReissue = only.isReissue,
                reason = "Único release disponible"
            )
        }

        // Ordenar por prioridad: original primero, luego por año ascendente
        val sorted = candidates.sortedWith(
            compareBy<ReleaseInfo> { release ->
                when {
                    release.isLive -> 3
                    release.isAcoustic -> 2
                    release.isReissue -> 1
                    else -> 0  // Original
                }
            }.thenBy { if (it.year > 0) it.year else Int.MAX_VALUE }
                .thenBy { it.title.lowercase() }
        )

        val selected = sorted.first()
        val original = sorted.firstOrNull { !it.isReissue && !it.isLive && !it.isAcoustic }
            ?: selected

        val reason = when {
            selected == original && !selected.isReissue -> "Release original seleccionado"
            selected.isReissue -> "Reedición seleccionada (no hay original disponible)"
            selected.isLive -> "Versión en vivo seleccionada (no hay estudio disponible)"
            selected.isAcoustic -> "Versión acústica seleccionada (no hay original disponible)"
            else -> "Release seleccionado por prioridad"
        }

        return SelectionResult(
            selected = selected,
            originalYear = original.year,
            releaseYear = selected.year,
            isReissue = selected.isReissue,
            reason = reason
        )
    }

    /**
     * Filtra releases por tipo.
     *
     * @param candidates Lista de releases.
     * @param includeReissues Si true, incluye reediciones; si false, solo originales.
     * @param includeLive Si true, incluye versiones en vivo.
     * @param includeAcoustic Si true, incluye versiones acústicas.
     * @return Releases filtrados.
     */
    fun filterReleases(
        candidates: List<ReleaseInfo>,
        includeReissues: Boolean = true,
        includeLive: Boolean = true,
        includeAcoustic: Boolean = true
    ): List<ReleaseInfo> = candidates.filter { release ->
        (includeReissues || !release.isReissue) &&
            (includeLive || !release.isLive) &&
            (includeAcoustic || !release.isAcoustic)
    }

    /**
     * Obtiene el año original de una canción a partir de sus releases.
     *
     * @param candidates Releases de la canción.
     * @return Año más antiguo con valor válido, o 0 si no hay.
     */
    fun originalYear(candidates: List<ReleaseInfo>): Int =
        candidates
            .filter { !it.isReissue && it.year > 0 }
            .minOfOrNull { it.year }
            ?: candidates.minOfOrNull { if (it.year > 0) it.year else Int.MAX_VALUE }
            ?.takeIf { it != Int.MAX_VALUE }
            ?: 0

    /**
     * Determina si un release es una reedición de otro.
     *
     * @param original Release original.
     * @param candidate Release candidato a reedición.
     * @return true si candidate parece ser reedición de original.
     */
    fun isReissueOf(original: ReleaseInfo, candidate: ReleaseInfo): Boolean {
        if (original.id == candidate.id) return false
        // Mismo título base (sin sufijos de edición)
        val originalBase = stripEditionSuffix(original.title)
        val candidateBase = stripEditionSuffix(candidate.title)
        if (originalBase != candidateBase) return false
        // Candidate tiene sufijo de edición o año posterior
        return candidate.isReissue || candidate.year > original.year
    }

    /** Remueve sufijos común de edición de un título. */
    private fun stripEditionSuffix(title: String): String {
        var result = title.lowercase().trim()
        // Sufijo de edición entre paréntesis/corchetes al final, p. ej. "Song (Remastered)" o "Song [Live]"
        val edition = "(?:remaster(?:ed)?|deluxe|expanded|special edition|collectors edition|" +
            "limited edition|anniversary edition|live|en vivo|acustico|acústico|acoustic|" +
            "single|ep|remix|edit)"
        result = result.replace(Regex("\\s*[(\\[]\\s*$edition\\s*[)\\]]\\s*\\z"), "").trim()
        val suffixes = listOf(
            " remaster", " remastered", " deluxe", " expanded", " special edition",
            " collectors edition", " limited edition", " anniversary edition",
            " live", " en vivo", " acustico", " acústico", " acoustic",
            " single", " ep", " remix", " edit"
        )
        for (suffix in suffixes) {
            result = result.removeSuffix(suffix)
        }
        return result.trim()
    }
}
