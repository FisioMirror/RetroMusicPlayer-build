/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch
import org.jaudiotagger.tag.FieldKey
import java.util.Locale

/**
 * C5 — Configuración de la escritura automática de etiquetas.
 *
 * Por defecto está apagada: el reintento en segundo plano solo busca candidatos y los deja
 * para revisión manual. El usuario la habilita explícitamente en la pantalla de automatización.
 */
data class TagAutoWriteSettings(
    val enabled: Boolean = false,
    val threshold: Float = DEFAULT_THRESHOLD,
    val maxPerRun: Int = DEFAULT_MAX_PER_RUN,
    val fillOnlyMissingFields: Boolean = true
) {
    fun sanitized(): TagAutoWriteSettings = copy(
        threshold = threshold
            .takeIf { it.isFinite() }
            ?.coerceIn(MIN_THRESHOLD, MAX_THRESHOLD)
            ?: DEFAULT_THRESHOLD,
        maxPerRun = maxPerRun.coerceIn(1, MAX_PER_RUN)
    )

    companion object {
        /** Piso duro: aunque el usuario baje el umbral manual, la escritura automática no baja de acá. */
        const val MIN_THRESHOLD = 85f
        const val MAX_THRESHOLD = 100f
        const val DEFAULT_THRESHOLD = 90f
        const val DEFAULT_MAX_PER_RUN = 20
        const val MAX_PER_RUN = 50
    }
}

data class TagAutoWriteLastRun(
    val at: Long = 0L,
    val written: Int = 0,
    val failed: Int = 0,
    val review: Int = 0
) {
    val hasData: Boolean get() = at > 0L
}

enum class TagAutoWriteRejection {
    DISABLED,
    VAULT,
    FILE_UNAVAILABLE,
    AI_SOURCE,
    LOW_SCORE,
    ARTIST_MISMATCH,
    NO_FIELDS,
    NO_MISSING_FIELDS
}

data class TagAutoWriteDecision(
    val fields: Map<FieldKey, String> = emptyMap(),
    val rejection: TagAutoWriteRejection? = null
) {
    val accepted: Boolean get() = rejection == null && fields.isNotEmpty()
}

/**
 * Reglas puras de la escritura automática de etiquetas:
 * - Nunca escribe si está deshabilitada, si el archivo es del baúl o si la sugerencia es de IA.
 * - Exige un score mínimo (piso duro [TagAutoWriteSettings.MIN_THRESHOLD]).
 * - Rechaza discrepancias de artista de alta confianza (A2).
 * - Por defecto solo completa campos vacíos/desconocidos; nunca pisa metadatos existentes.
 */
object TagAutoWritePolicy {
    const val AI_SOURCE = "NVIDIA AI"
    private const val UNKNOWN = "unknown"
    private const val UNKNOWN_ANGLE = "<unknown>"

    /** Campos que la escritura automática puede completar. */
    val supportedFields: List<FieldKey> = listOf(
        FieldKey.TITLE,
        FieldKey.ARTIST,
        FieldKey.ALBUM,
        FieldKey.GENRE,
        FieldKey.YEAR
    )

    fun isMissing(value: String?): Boolean {
        val trimmed = value?.trim().orEmpty()
        if (trimmed.isEmpty()) return true
        val lower = trimmed.lowercase(Locale.ROOT)
        return lower == UNKNOWN || lower == UNKNOWN_ANGLE
    }

    fun decide(
        settings: TagAutoWriteSettings,
        track: IdentifiedTrack,
        score: Float,
        localTitle: String,
        localArtist: String,
        currentFields: Map<FieldKey, String>,
        isVault: Boolean,
        fileAvailable: Boolean
    ): TagAutoWriteDecision {
        val safe = settings.sanitized()
        if (!safe.enabled) return TagAutoWriteDecision(rejection = TagAutoWriteRejection.DISABLED)
        if (isVault) return TagAutoWriteDecision(rejection = TagAutoWriteRejection.VAULT)
        if (!fileAvailable) return TagAutoWriteDecision(rejection = TagAutoWriteRejection.FILE_UNAVAILABLE)
        if (track.source.equals(AI_SOURCE, ignoreCase = true)) {
            return TagAutoWriteDecision(rejection = TagAutoWriteRejection.AI_SOURCE)
        }
        val effectiveScore = if (track.score > 0f) minOf(score, track.score) else score
        if (!effectiveScore.isFinite() || effectiveScore < safe.threshold) {
            return TagAutoWriteDecision(rejection = TagAutoWriteRejection.LOW_SCORE)
        }
        if (hasHighConfidenceArtistMismatch(localTitle, localArtist, track)) {
            return TagAutoWriteDecision(rejection = TagAutoWriteRejection.ARTIST_MISMATCH)
        }
        val candidateFields = TagAutomationPlanner.fieldsFor(track)
            .filterKeys { it in supportedFields }
        if (candidateFields.isEmpty()) {
            return TagAutoWriteDecision(rejection = TagAutoWriteRejection.NO_FIELDS)
        }
        val fields = if (safe.fillOnlyMissingFields) {
            candidateFields.filterKeys { field -> isMissing(currentFields[field]) }
        } else {
            candidateFields.filter { (field, value) -> currentFields[field].orEmpty() != value }
        }
        if (fields.isEmpty()) {
            return TagAutoWriteDecision(rejection = TagAutoWriteRejection.NO_MISSING_FIELDS)
        }
        return TagAutoWriteDecision(fields = fields)
    }
}
