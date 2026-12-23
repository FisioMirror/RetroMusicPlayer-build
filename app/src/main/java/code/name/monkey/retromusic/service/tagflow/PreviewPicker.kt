package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.network.OnlineTrackCandidate

/**
 * Selecciona la URL de preview (30 s, Deezer/iTunes) de un candidato online.
 * Todo es puro y determinista: no hace red ni depende de Android.
 */

/**
 * Devuelve la primera URL de preview válida de [candidates], respetando el orden de la lista.
 * Devuelve `null` si ningún candidato tiene una preview utilizable.
 */
fun pickPreview(candidates: List<OnlineTrackCandidate>): String? =
    candidates
        .mapNotNull { candidate -> normalizePreviewUrl(candidate.previewUrl) }
        .firstOrNull()

/**
 * Normaliza una URL de preview:
 * - aplica `trim`;
 * - `blank` → `null`;
 * - solo acepta esquemas `http://` o `https://` (case-insensitive);
 * - cualquier otra cosa (`ftp://`, texto libre, etc.) → `null`.
 */
fun normalizePreviewUrl(url: String?): String? {
    val trimmed = url?.trim()
    return if (trimmed.isNullOrBlank()) {
        null
    } else if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)) {
        trimmed
    } else {
        null
    }
}
