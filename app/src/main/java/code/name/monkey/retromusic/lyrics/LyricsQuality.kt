package code.name.monkey.retromusic.lyrics

/**
 * B1 — Detecta letras embebidas cortas o basura (lógica pura).
 *
 * Sirve para avisar en pantalla y ofrecer buscar una mejor en línea: textos de 1–2 líneas,
 * avisos de sitios web, mojibake (`Ã©`, `\uFFFD`), placeholders («no lyrics»), repetición extrema
 * o solo metadatos. «[Instrumental]» se reconoce y no se marca como problema.
 */
object LyricsQuality {

    enum class Problem { EMPTY, TOO_SHORT, URL_OR_AD, MOJIBAKE, PLACEHOLDER, REPEATED }

    data class Report(val problems: List<Problem>, val instrumental: Boolean, val lineCount: Int) {
        val isSuspicious: Boolean get() = problems.isNotEmpty() && !instrumental
    }

    private val AD = Regex(
        """(https?://|www\.|\b[a-z0-9-]+\.(com|net|org|ru|info)\b|lyrics (provided|powered) by|""" +
            """downloaded from|musixmatch|azlyrics|genius\.com|letras\.mus|lyricsfreak|""" +
            """subscribe|suscrib)""",
        RegexOption.IGNORE_CASE
    )
    private val MOJIBAKE = Regex("""[ÃÂ][\u0080-\u00BF]""")
    private val PLACEHOLDER = Regex(
        """^\W*(no lyrics?( found| available)?|lyrics not (found|available)|sin letra|""" +
            """letra no disponible|unknown|desconocid[oa]|n/?a|none|null|\.{2,}|-+|tbd|todo)\W*$""",
        RegexOption.IGNORE_CASE
    )
    private val INSTRUMENTAL = Regex("""^\W*(instrumental|\[instrumental])\W*$""", RegexOption.IGNORE_CASE)

    fun assess(text: String?): Report {
        val plain = LyricsFormats.toPlain(text)
        if (plain.isBlank()) return Report(listOf(Problem.EMPTY), false, 0)
        val lines = plain.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.size == 1 && INSTRUMENTAL.matches(lines[0])) return Report(emptyList(), true, 1)
        val problems = ArrayList<Problem>()
        if (lines.size <= 1 && PLACEHOLDER.matches(lines.firstOrNull().orEmpty())) {
            problems += Problem.PLACEHOLDER
        } else if (lines.size < 3 && plain.length < 60) {
            problems += Problem.TOO_SHORT
        }
        if (AD.containsMatchIn(plain)) problems += Problem.URL_OR_AD
        if (plain.contains('\uFFFD') || MOJIBAKE.findAll(plain).count() >= 2) problems += Problem.MOJIBAKE
        if (lines.size >= 6 && lines.distinct().size.toDouble() / lines.size < 0.2) problems += Problem.REPEATED
        return Report(problems, false, lines.size)
    }
}
