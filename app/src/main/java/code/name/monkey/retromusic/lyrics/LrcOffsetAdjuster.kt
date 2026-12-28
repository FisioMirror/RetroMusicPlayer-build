package code.name.monkey.retromusic.lyrics

/**
 * B4 — Ajuste de desfase global para letras LRC sincronizadas.
 *
 * Desplaza todos los timestamps (línea y palabra) por un offset en milisegundos.
 * útil para «tap para sincronizar»: el usuario toca una línea mientras suena y la app
 * calcula el desfase necesario para alinear toda la letra.
 *
 * Reglas:
 *  - Los timestamps nunca bajan de 0 (se clampean).
 *  - Las líneas de metadatos (`[ti:]`, `[ar:]`, `[offset:]`, etc.) se conservan intactas.
 *  - El tag `[offset:±ms]` existente se actualiza sumando el nuevo offset.
 *  - Los tiempos por palabra (LRC mejorado) también se desplazan.
 *  - Lógica 100 % pura, testeable en JVM.
 */
object LrcOffsetAdjuster {

    /**
     * Aplica un desfase global a una letra LRC.
     *
     * @param lrc Letra en formato LRC (simple o mejorado).
     * @param offsetMs Desfase en milisegundos (positivo = adelantar, negativo = atrasar).
     * @return LRC con todos los timestamps desplazado.
     */
    fun applyOffset(lrc: String?, offsetMs: Long): String {
        if (lrc.isNullOrBlank() || offsetMs == 0L) return lrc.orEmpty()

        val lines = lrc.removePrefix("\uFEFF").lines()
        val result = StringBuilder()
        var offsetTagValue: Long? = null

        for ((index, rawLine) in lines.withIndex()) {
            val line = rawLine.trim().trimEnd('\r')
            if (line.isEmpty()) {
                if (index < lines.lastIndex) result.append("\n")
                continue
            }

            // Metadato [offset:±ms] → actualizar sumando
            val offsetMatch = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
                .find(line)
            if (offsetMatch != null) {
                val existing = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                offsetTagValue = existing + offsetMs
                if (index < lines.lastIndex) result.append("\n")
                continue // se reinserta al final
            }

            // Metadatos otros ([ti:], [ar:], etc.) → conservar
            if (line.matches(Regex("""^\[[a-zA-Z#]+:.*]$"""))) {
                result.append(rawLine)
                if (index < lines.lastIndex) result.append("\n")
                continue
            }

            // Línea con timestamps → desplazar
            result.append(shiftLineTimestamps(line, offsetMs))
            if (index < lines.lastIndex) result.append("\n")
        }

        // Reinsertar [offset:] actualizado al final si existía
        offsetTagValue?.let { newOffset ->
            if (result.isNotEmpty() && !result.endsWith("\n")) result.append("\n")
            result.append("[offset:").append(newOffset).append("]")
        }

        return result.toString().trimEnd('\n')
    }

    /**
     * Calcula el desfase necesario para alinear una línea tocada con un tiempo objetivo.
     *
     * @param currentTimestampMs Timestamp actual de la línea en la letra.
     * @param targetTimestampMs Timestamp deseado (cuando el usuario tocó).
     * @return Offset a aplicar (target - current).
     */
    fun computeOffsetForSync(currentTimestampMs: Long, targetTimestampMs: Long): Long =
        targetTimestampMs - currentTimestampMs

    fun applyLineSync(lrc: String?, lineIndex: Int, targetTimestampMs: Long): String {
        if (lrc.isNullOrBlank()) return lrc.orEmpty()
        val lines = LyricsFormats.parseAny(lrc)
        if (lineIndex !in lines.indices) return lrc
        val selected = lines[lineIndex]
        val target = targetTimestampMs.coerceAtLeast(0L)
        val delta = target - selected.startMs
        val updated = lines.mapIndexed { index, line ->
            if (index != lineIndex) return@mapIndexed line
            line.copy(
                startMs = target,
                endMs = line.endMs?.let { (it + delta).coerceAtLeast(0L) },
                words = line.words.map { word ->
                    word.copy(startMs = (word.startMs + delta).coerceAtLeast(0L))
                }
            )
        }
        return LyricsFormats.toLrc(updated, withWords = true, header = readHeader(lrc))
    }

    private fun readHeader(lrc: String): Map<String, String> {
        val header = linkedMapOf<String, String>()
        val metadata = Regex("""^\[([a-zA-Z#]+):\s*(.*?)\s*]$""")
        for (rawLine in lrc.lines()) {
            val match = metadata.find(rawLine.trim()) ?: continue
            val key = match.groupValues[1]
            if (key.equals("offset", ignoreCase = true)) continue
            header[key] = match.groupValues[2]
        }
        return header
    }

    /**
     * Encuentra el timestamp de la línea más cercana a un tiempo dado.
     * Útil para «tap para sincronizar»: dado el tiempo actual de reproducción,
     * encuentra qué línea debería estar mostrándose.
     *
     * @param lrc Letra LRC.
     * @param playbackMs Tiempo actual de reproducción.
     * @return Timestamp de la línea activa, o null si no hay.
     */
    fun findActiveLineTimestamp(lrc: String?, playbackMs: Long): Long? {
        if (lrc.isNullOrBlank()) return null
        val lines = LyricsFormats.parseLrc(lrc)
        if (lines.isEmpty()) return null

        // Línea activa = la última cuya marca ≤ playbackMs
        var active: TimedLine? = null
        for (line in lines) {
            if (line.startMs <= playbackMs) {
                active = line
            } else {
                break
            }
        }
        return active?.startMs
    }

    // ── Internos ──────────────────────────────────────────────────────────────

    private val LEADING_TIME = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    private fun shiftLineTimestamps(line: String, offsetMs: Long): String {
        // Desplazar marcas de línea al inicio. Puede haber varias ([t1][t2]texto):
        // se consumen del comienzo una por vez para no re-desplazar el tag recién escrito.
        val shiftedPrefix = StringBuilder()
        var rest = line
        while (true) {
            val m = LEADING_TIME.find(rest) ?: break
            val oldMs = LyricsFormats.timestampToMs(
                m.groupValues[1], m.groupValues[2], m.groupValues[3]
            )
            val newMs = (oldMs + offsetMs).coerceAtLeast(0L)
            shiftedPrefix.append('[').append(LyricsFormats.formatTimestamp(newMs)).append(']')
            rest = rest.substring(m.range.last + 1)
        }
        var result = shiftedPrefix.toString() + rest

        // Desplazar marcas de palabra (LRC mejorado)
        result = WORD_TAG.replace(result) { match ->
            val oldMs = LyricsFormats.timestampToMs(
                match.groupValues[1], match.groupValues[2], match.groupValues[3]
            )
            val newMs = (oldMs + offsetMs).coerceAtLeast(0L)
            "<${LyricsFormats.formatTimestamp(newMs)}>"
        }

        return result
    }
}
