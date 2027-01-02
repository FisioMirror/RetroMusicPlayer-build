package code.name.monkey.retromusic.lyrics

/**
 * B4 — Validación de LRC antes de guardar (lógica pura).
 *
 * Errores (bloquean el guardado salvo que el usuario insista): sin marcas de tiempo,
 * marcas mal formadas (segundos ≥ 60) o marcas más allá de la duración de la pista.
 * Avisos (se pueden corregir solos con [autoFix]): desorden, tiempos repetidos,
 * líneas sin marca mezcladas y palabras fuera de orden.
 */
object LrcValidator {

    enum class Severity { ERROR, WARNING }

    enum class Kind(val severity: Severity) {
        NO_TIMESTAMPS(Severity.ERROR),
        MALFORMED_TIMESTAMP(Severity.ERROR),
        BEYOND_DURATION(Severity.ERROR),
        UNSORTED(Severity.WARNING),
        DUPLICATE_TIME(Severity.WARNING),
        UNTIMED_TEXT(Severity.WARNING),
        WORDS_OUT_OF_ORDER(Severity.WARNING)
    }

    data class Issue(val kind: Kind, val lineNumber: Int, val detail: String)

    data class Result(val issues: List<Issue>, val timedLines: Int) {
        val hasErrors: Boolean get() = issues.any { it.kind.severity == Severity.ERROR }
        val isClean: Boolean get() = issues.isEmpty()
    }

    private val LEADING_TIME = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val LOOKS_LIKE_TIME = Regex("""^\[\s*\d+\s*[:.]\s*\d+[^\]]*]""")
    private val META = Regex("""^\[[a-zA-Z#]+:.*]$""")
    private val WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")

    fun validate(lrc: String?, durationMs: Long? = null): Result {
        val issues = ArrayList<Issue>()
        if (lrc.isNullOrBlank()) {
            return Result(listOf(Issue(Kind.NO_TIMESTAMPS, 0, "")), 0)
        }
        var previous = -1L
        var timed = 0
        val seen = HashSet<Long>()
        lrc.removePrefix("\uFEFF").split('\n').forEachIndexed { index, raw ->
            val lineNo = index + 1
            val line = raw.trim().trimEnd('\r')
            if (line.isEmpty() || META.matches(line)) return@forEachIndexed
            var rest = line
            var any = false
            while (true) {
                val m = LEADING_TIME.find(rest) ?: break
                any = true
                val sec = m.groupValues[2].toIntOrNull() ?: 0
                if (sec >= 60) {
                    issues += Issue(Kind.MALFORMED_TIMESTAMP, lineNo, m.value)
                }
                val t = LyricsFormats.timestampToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                if (durationMs != null && durationMs > 0 && t > durationMs + 1000) {
                    issues += Issue(Kind.BEYOND_DURATION, lineNo, LyricsFormats.formatTimestamp(t))
                }
                if (!seen.add(t)) issues += Issue(Kind.DUPLICATE_TIME, lineNo, LyricsFormats.formatTimestamp(t))
                if (t < previous) issues += Issue(Kind.UNSORTED, lineNo, LyricsFormats.formatTimestamp(t))
                previous = maxOf(previous, t)
                rest = rest.substring(m.range.last + 1)
            }
            if (!any) {
                if (LOOKS_LIKE_TIME.containsMatchIn(line)) {
                    issues += Issue(Kind.MALFORMED_TIMESTAMP, lineNo, line.take(16))
                } else {
                    issues += Issue(Kind.UNTIMED_TEXT, lineNo, line.take(40))
                }
                return@forEachIndexed
            }
            timed++
            var lastWord = -1L
            for (w in WORD_TAG.findAll(rest)) {
                val wt = LyricsFormats.timestampToMs(w.groupValues[1], w.groupValues[2], w.groupValues[3])
                if (wt < lastWord) {
                    issues += Issue(Kind.WORDS_OUT_OF_ORDER, lineNo, w.value)
                    break
                }
                lastWord = wt
            }
        }
        if (timed == 0) issues.add(0, Issue(Kind.NO_TIMESTAMPS, 0, ""))
        return Result(issues, timed)
    }

    /**
     * Corrige lo corregible: ordena, quita tiempos repetidos con el mismo texto,
     * recorta marcas posteriores a la duración y descarta líneas sin marca.
     * Conserva metadatos (`[ar:]`, `[ti:]`…) al principio.
     */
    fun autoFix(lrc: String, durationMs: Long? = null): String {
        val header = lrc.removePrefix("\uFEFF").lines()
            .map { it.trim() }
            .filter { META.matches(it) && !it.startsWith("[offset:", ignoreCase = true) }
        val lines = LyricsFormats.parseLrc(lrc)
            .filter { durationMs == null || durationMs <= 0 || it.startMs <= durationMs + 1000 }
            .distinctBy { it.startMs to it.text }
            .map { l -> l.copy(words = l.words.sortedBy { it.startMs }) }
        val body = LyricsFormats.toLrc(lines, withWords = true)
        return (header + body).filter { it.isNotEmpty() }.joinToString("\n")
    }
}
