/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.repository.AppActivityCategory
import code.name.monkey.retromusic.repository.AppActivityEntry
import code.name.monkey.retromusic.repository.AppActivityKind
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Resultado de presentar una [AppActivityEntry] para la bandeja de actividad.
 *
 * [titleRes]/[detailRes] son los recursos de string por [AppActivityKind] (fallback).
 * [customTitle]/[customDetail] son los valores opcionales grabados en la entrada; cuando están
 * presentes tienen prioridad sobre el fallback por kind. Esta clase no depende de Android salvo
 * los IDs de recurso (Int), por lo que su lógica es testeable en tests de unidad pura.
 */
data class AppActivityDisplay(
    val titleRes: Int,
    val detailRes: Int,
    val customTitle: String?,
    val customDetail: String?,
)

/** Título de recurso para cada tipo de operación (fallback cuando no hay título custom). */
fun mapKindToTitleRes(kind: AppActivityKind): Int = when (kind) {
    AppActivityKind.DJ_ANALYSIS_COMPLETED -> R.string.ux1_activity_dj_analysis_complete_title
    AppActivityKind.DJ_ANALYSIS_FAILED -> R.string.ux1_activity_dj_analysis_failed_title
    AppActivityKind.METADATA_SUGGESTION_READY -> R.string.ux1_activity_metadata_suggestion_ready_title
    AppActivityKind.ENRICHMENT_FAILED -> R.string.ux1_activity_enrichment_failed_title
    AppActivityKind.ENRICHMENT_NO_MATCH -> R.string.ux1_activity_enrichment_no_match_title
    AppActivityKind.ARTIST_MISMATCH_SUGGESTED -> R.string.ux1_activity_artist_mismatch_suggested_title
    AppActivityKind.MODEL_DOWNLOAD_COMPLETED -> R.string.ux1_activity_model_download_complete_title
    AppActivityKind.MODEL_DOWNLOAD_FAILED -> R.string.ux1_activity_model_download_failed_title
    AppActivityKind.TASK_COMPLETED -> R.string.task_activity_completed_title
    AppActivityKind.TASK_FAILED -> R.string.task_activity_failed_title
    AppActivityKind.TASK_CANCELLED -> R.string.task_activity_cancelled_title
    AppActivityKind.BACKUP_COMPLETED -> R.string.ux1_activity_backup_completed_title
    AppActivityKind.BACKUP_FAILED -> R.string.ux1_activity_backup_failed_title
    AppActivityKind.SCROBBLE_SENT -> R.string.ux1_activity_scrobble_sent_title
    AppActivityKind.SCROBBLE_FAILED -> R.string.ux1_activity_scrobble_failed_title
}

/** Detalle de recurso para cada tipo de operación (fallback cuando no hay detalle custom). */
fun mapKindToDetailRes(kind: AppActivityKind): Int = when (kind) {
    AppActivityKind.DJ_ANALYSIS_COMPLETED -> R.string.ux1_activity_dj_analysis_complete_detail
    AppActivityKind.DJ_ANALYSIS_FAILED -> R.string.ux1_activity_dj_analysis_failed_detail
    AppActivityKind.METADATA_SUGGESTION_READY -> R.string.ux1_activity_metadata_suggestion_ready_detail
    AppActivityKind.ENRICHMENT_FAILED -> R.string.ux1_activity_enrichment_failed_detail
    AppActivityKind.ENRICHMENT_NO_MATCH -> R.string.ux1_activity_enrichment_no_match_detail
    AppActivityKind.ARTIST_MISMATCH_SUGGESTED -> R.string.ux1_activity_artist_mismatch_suggested_detail
    AppActivityKind.MODEL_DOWNLOAD_COMPLETED -> R.string.ux1_activity_model_download_complete_detail
    AppActivityKind.MODEL_DOWNLOAD_FAILED -> R.string.ux1_activity_model_download_failed_detail
    AppActivityKind.TASK_COMPLETED -> R.string.task_activity_completed_detail
    AppActivityKind.TASK_FAILED -> R.string.task_activity_failed_detail
    AppActivityKind.TASK_CANCELLED -> R.string.task_activity_cancelled_detail
    AppActivityKind.BACKUP_COMPLETED -> R.string.ux1_activity_backup_completed_detail
    AppActivityKind.BACKUP_FAILED -> R.string.ux1_activity_backup_failed_detail
    AppActivityKind.SCROBBLE_SENT -> R.string.ux1_activity_scrobble_sent_detail
    AppActivityKind.SCROBBLE_FAILED -> R.string.ux1_activity_scrobble_failed_detail
}

/** Título de cada categoría para el diálogo de preferencias de la bandeja. */
fun categoryTitleRes(category: AppActivityCategory): Int = when (category) {
    AppActivityCategory.BACKUP -> R.string.ux1_category_backup
    AppActivityCategory.SCROBBLING -> R.string.ux1_category_scrobbling
    AppActivityCategory.DJ_ANALYSIS -> R.string.ux1_category_dj_analysis
    AppActivityCategory.METADATA -> R.string.ux1_category_metadata
    AppActivityCategory.MODELS -> R.string.ux1_category_models
    AppActivityCategory.TASKS -> R.string.ux1_category_tasks
}

/** Convierte una [AppActivityEntry] en su representación de display. */
fun present(entry: AppActivityEntry): AppActivityDisplay = AppActivityDisplay(
    titleRes = mapKindToTitleRes(entry.kind),
    detailRes = mapKindToDetailRes(entry.kind),
    customTitle = entry.title,
    customDetail = entry.detail,
)

/**
 * Devuelve una marca de tiempo legible tipo "relativa simple" usando solo [Calendar] y
 * [SimpleDateFormat] de `java.text` (sin `java.time`, válido para minSdk 24):
 * "Hoy, HH:mm" / "Ayer, HH:mm" / "dd/MM/yyyy" para fechas mayores.
 *
 * @param now momento de referencia (inyectable para tests deterministas).
 */
fun formatRelativeTimestamp(createdAt: Long, now: Long = System.currentTimeMillis()): String {
    val created = Calendar.getInstance().apply { timeInMillis = createdAt }
    val today = Calendar.getInstance().apply { timeInMillis = now }
    val sameYear = created.get(Calendar.YEAR) == today.get(Calendar.YEAR)
    val sameDay = sameYear && created.get(Calendar.DAY_OF_YEAR) == today.get(Calendar.DAY_OF_YEAR)
    val previousDay = Calendar.getInstance().apply {
        timeInMillis = now
        add(Calendar.DAY_OF_YEAR, -1)
    }
    val yesterday = created.get(Calendar.YEAR) == previousDay.get(Calendar.YEAR) &&
        created.get(Calendar.DAY_OF_YEAR) == previousDay.get(Calendar.DAY_OF_YEAR)
    val pattern = if (sameDay || yesterday) "HH:mm" else "dd/MM/yyyy"
    val time = SimpleDateFormat(pattern, Locale.getDefault()).format(created.time)
    return when {
        sameDay -> "Hoy, $time"
        yesterday -> "Ayer, $time"
        else -> time
    }
}
