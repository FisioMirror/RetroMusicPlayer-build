package code.name.monkey.retromusic.service.djia

import java.util.Locale

/**
 * DJ-A4 — Fusiona el análisis de silencios de los dos extremos de una pista (cabeza y cola).
 *
 * El decodificador local solo analiza ventanas acotadas (como el DSP de 20 s existente), así
 * que el intro se mide en la cabeza y el outro en la cola. Este objeto es puro y determinista:
 * combina dos [SilenceDetector.Markers] en marcadores absolutos respecto del inicio de la pista.
 *
 * Convención de [SilenceDetector.Markers.outroMs]: inicio del silencio final dentro del segmento
 * analizado; si coincide con la duración del segmento, la pista "termina con sonido".
 */
object SilenceEdgeMerger {

    data class EdgeMarkers(
        val durationMs: Long,
        /** Fin del silencio inicial, absoluto desde el inicio de la pista. */
        val introMs: Long,
        /** Inicio del silencio final, absoluto desde el inicio de la pista. */
        val outroMs: Long,
        /** Mínimo de las confianzas de cabeza y cola (0 si ninguna). */
        val confidence: Float,
        val effectiveThresholdDb: Float,
        val headAnalyzed: Boolean,
        val tailAnalyzed: Boolean
    )

    /**
     * @param durationMs duración total de la pista según tags (ms).
     * @param head marcadores de la cabeza (null si no se pudo analizar).
     * @param tail marcadores de la cola (null si no se pudo analizar).
     * @param tailSeconds longitud pedida del segmento de cola (s); se acota a lo realmente decodificado.
     *
     * El segmento de cola cubre `[durationMs - tailDuración, durationMs]`; el outro absoluto es
     * `(durationMs - tail.durationMs) + tail.outroMs`, acotado a `[0, durationMs]`. Excepción:
     * si la cola está entera en silencio ([SilenceDetector.Markers.allSilent]), el outro es el
     * inicio de la cola (la música terminó antes de ese segmento).
     */
    fun merge(
        durationMs: Long,
        head: SilenceDetector.Markers?,
        tail: SilenceDetector.Markers?,
        tailSeconds: Int
    ): EdgeMarkers {
        val introMs = (head?.introMs ?: 0L).coerceIn(0L, durationMs.coerceAtLeast(0L))
        val outroMs = if (tail != null && durationMs > 0L) {
            val tailDur = tail.durationMs.coerceAtLeast(0L)
            val tailStart = (durationMs - tailDur).coerceAtLeast(0L)
            if (tail.allSilent) {
                // Segmento entero en silencio: la música terminó al inicio de la cola
                // (el centinela outroMs == durationMs de SilenceDetector no indica el fin real).
                tailStart
            } else {
                (tailStart + tail.outroMs).coerceIn(0L, durationMs)
            }
        } else {
            // Cola no analizada: convención "termina con sonido".
            durationMs.coerceAtLeast(0L)
        }
        val confidences = listOfNotNull(head?.confidence, tail?.confidence)
        val confidence = if (confidences.isEmpty()) 0f else confidences.min()
        val threshold = head?.effectiveThresholdDb
            ?: tail?.effectiveThresholdDb
            ?: SilenceDetector.DEFAULT_THRESHOLD_DB
        return EdgeMarkers(
            durationMs = durationMs.coerceAtLeast(0L),
            introMs = introMs,
            outroMs = outroMs,
            confidence = confidence,
            effectiveThresholdDb = threshold,
            headAnalyzed = head != null,
            tailAnalyzed = tail != null
        )
    }

    /** Convierte milisegundos a `m:ss` para mostrar en la UI (minutos sin cero a la izquierda). */
    fun formatMs(ms: Long): String {
        val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }

    /** Umbral efectivo usado, con el signo real (para el resumen de UI). */
    fun thresholdLabel(db: Float): String = String.format(Locale.ROOT, "%d dBFS", db.toInt())

    /** Longitud del silencio final en ms (0 si la pista termina con sonido). */
    fun tailSilenceMs(markers: EdgeMarkers): Long =
        (markers.durationMs - markers.outroMs).coerceAtLeast(0L)

    /** Longitud del silencio inicial en ms (0 si la pista empieza con sonido). */
    fun headSilenceMs(markers: EdgeMarkers): Long = markers.introMs

    /** True si hay algún marcador útil (intro, outro o silencios internos reportables). */
    fun hasAnyMarker(markers: EdgeMarkers): Boolean =
        headSilenceMs(markers) > 0L || tailSilenceMs(markers) > 0L
}
