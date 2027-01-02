package code.name.monkey.retromusic.service.health

/**
 * HealthFlags — Flags de salud por pista.
 *
 * Representa los problemas detectados en una pista individual para que puedan
 * consultarse, filtrarse y accionarse desde la UI. Es una vista materializada
 * de los issues de [code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer].
 *
 * Lógica 100% puro: sin imports de Android.
 */
data class HealthFlags(
    val songId: Long,
    val hasNoCover: Boolean = false,
    val hasLowResCover: Boolean = false,
    val hasNoLyrics: Boolean = false,
    val hasLowBitrate: Boolean = false,
    val hasDirtyName: Boolean = false,
    val isCorrupted: Boolean = false,
    val lastScannedAt: Long = 0L
) {
    /** ¿La pista tiene algún problema? */
    val hasAnyIssue: Boolean get() =
        hasNoCover || hasLowResCover || hasNoLyrics || hasLowBitrate || hasDirtyName || isCorrupted

    /** Número de issues activos. */
    val issueCount: Int get() = listOf(
        hasNoCover, hasLowResCover, hasNoLyrics,
        hasLowBitrate, hasDirtyName, isCorrupted
    ).count { it }

    /** Severidad máxima del pista (CRITICAL > WARNING > INFO > NONE). */
    val maxSeverity: Severity get() = when {
        isCorrupted -> Severity.CRITICAL
        hasLowBitrate || hasDirtyName -> Severity.WARNING
        hasNoCover || hasLowResCover || hasNoLyrics -> Severity.INFO
        else -> Severity.NONE
    }

    /** ¿Requiere acción del usuario? */
    val requiresAction: Boolean get() = maxSeverity != Severity.NONE

    enum class Severity { NONE, INFO, WARNING, CRITICAL }

    companion object {
        val CLEAN = HealthFlags(songId = -1L)

        fun fromIssues(songId: Long, issues: List<IssueType>, scannedAt: Long = System.currentTimeMillis()): HealthFlags {
            val set = issues.toSet()
            return HealthFlags(
                songId = songId,
                hasNoCover = IssueType.NO_COVER in set,
                hasLowResCover = IssueType.LOW_RES_COVER in set,
                hasNoLyrics = IssueType.NO_LYRICS in set,
                hasLowBitrate = IssueType.LOW_BITRATE in set,
                hasDirtyName = IssueType.DIRTY_NAME in set,
                isCorrupted = IssueType.CORRUPTED in set,
                lastScannedAt = scannedAt
            )
        }
    }

    enum class IssueType {
        NO_COVER, LOW_RES_COVER, NO_LYRICS, LOW_BITRATE, DIRTY_NAME, CORRUPTED
    }

    /** Filtra flags que tienen un issue específico. */
    fun filterByType(type: IssueType): Boolean = when (type) {
        IssueType.NO_COVER -> hasNoCover
        IssueType.LOW_RES_COVER -> hasLowResCover
        IssueType.NO_LYRICS -> hasNoLyrics
        IssueType.LOW_BITRATE -> hasLowBitrate
        IssueType.DIRTY_NAME -> hasDirtyName
        IssueType.CORRUPTED -> isCorrupted
    }

    /** Obtiene todos los tipos de issue activos. */
    fun activeIssueTypes(): List<IssueType> = buildList {
        if (hasNoCover) add(IssueType.NO_COVER)
        if (hasLowResCover) add(IssueType.LOW_RES_COVER)
        if (hasNoLyrics) add(IssueType.NO_LYRICS)
        if (hasLowBitrate) add(IssueType.LOW_BITRATE)
        if (hasDirtyName) add(IssueType.DIRTY_NAME)
        if (isCorrupted) add(IssueType.CORRUPTED)
    }

    /** Combina flags de dos escaneos (el más reciente gana por campo). */
    fun merge(other: HealthFlags): HealthFlags {
        if (other.songId != songId) return this
        val useOther = other.lastScannedAt > lastScannedAt
        return if (useOther) other else this
    }
}

/**
 * Colección de HealthFlags para una biblioteca.
 */
data class HealthFlagsCollection(
    val flags: Map<Long, HealthFlags> = emptyMap(),
    val scannedAt: Long = System.currentTimeMillis()
) {
    val totalSongs: Int get() = flags.size
    val songsWithIssues: Int get() = flags.values.count { it.hasAnyIssue }
    val criticalSongs: Int get() = flags.values.count { it.maxSeverity == HealthFlags.Severity.CRITICAL }
    val warningSongs: Int get() = flags.values.count { it.maxSeverity == HealthFlags.Severity.WARNING }
    val infoSongs: Int get() = flags.values.count { it.maxSeverity == HealthFlags.Severity.INFO }

    /** health score 0..100 (100 = sin issues). */
    val healthScore: Int get() {
        if (totalSongs == 0) return 100
        val weightedIssues = flags.values.fold(0) { acc, flag ->
            acc + when (flag.maxSeverity) {
                HealthFlags.Severity.CRITICAL -> 3
                HealthFlags.Severity.WARNING -> 2
                HealthFlags.Severity.INFO -> 1
                HealthFlags.Severity.NONE -> 0
            }
        }
        val maxPossible = totalSongs * 3
        return ((1.0 - weightedIssues.toDouble() / maxPossible) * 100).toInt().coerceIn(0, 100)
    }

    /** Flags que tienen issues de un tipo específico. */
    fun filterByType(type: HealthFlags.IssueType): List<HealthFlags> =
        flags.values.filter { it.filterByType(type) }

    /** Flags con severidad mínima. */
    fun filterByMinSeverity(minSeverity: HealthFlags.Severity): List<HealthFlags> {
        val order = listOf(
            HealthFlags.Severity.NONE,
            HealthFlags.Severity.INFO,
            HealthFlags.Severity.WARNING,
            HealthFlags.Severity.CRITICAL
        )
        val minIndex = order.indexOf(minSeverity)
        return flags.values.filter { order.indexOf(it.maxSeverity) >= minIndex }
    }

    companion object {
        fun fromFlags(flags: List<HealthFlags>): HealthFlagsCollection = HealthFlagsCollection(
            flags = flags.associateBy { it.songId }
        )
    }
}
