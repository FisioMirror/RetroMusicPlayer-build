package code.name.monkey.retromusic.lyrics

import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/**
 * B2 — Modelo y formatos de letras sincronizadas (lógica pura, testeable en JVM).
 *
 * Soporta:
 * - LRC por línea (`[mm:ss.xx]texto`, varias marcas por línea, etiqueta `[offset:±ms]`).
 * - LRC mejorado / A2 (`[mm:ss.xx]<mm:ss.xx>pal <mm:ss.xx>bra`) con tiempos por palabra.
 * - TTML (Apple Music / Spotify exportado): `<p begin end>` con `<span begin>` por palabra.
 * - Lyricsfile de LRCLIB (YAML con `lines[].start_ms` y `lines[].words[]`).
 *
 * La salida canónica es siempre LRC (mejorado si hay palabras) para que el resto de la app
 * (LrcView, SYLT, sidecar `.lrc`) la siga entendiendo.
 */
data class TimedWord(val startMs: Long, val text: String)

data class TimedLine(
    val startMs: Long,
    val text: String,
    val endMs: Long? = null,
    val words: List<TimedWord> = emptyList()
)

enum class LyricsFormat { LRC, ENHANCED_LRC, TTML, LYRICSFILE, PLAIN, EMPTY }

object LyricsFormats {

    private val LEADING_TIME = Regex("""^\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val WORD_TAG = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val OFFSET_TAG = Regex("""^\[offset:\s*([+-]?\d+)\s*]$""", RegexOption.IGNORE_CASE)
    private val ANY_LINE_TIME = Regex("""\[\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?]""")

    fun timestampToMs(min: String, sec: String, frac: String?): Long {
        val m = min.toLongOrNull() ?: 0L
        val s = sec.toLongOrNull() ?: 0L
        val f = when {
            frac.isNullOrEmpty() -> 0L
            frac.length == 1 -> (frac.toLongOrNull() ?: 0L) * 100L
            frac.length == 2 -> (frac.toLongOrNull() ?: 0L) * 10L
            else -> frac.take(3).toLongOrNull() ?: 0L
        }
        return m * 60_000L + s * 1000L + f
    }

    /** `mm:ss.xx` (centésimas), el formato que entiende LrcUtils y cualquier reproductor. */
    fun formatTimestamp(ms: Long): String {
        val safe = if (ms < 0) 0L else ms
        val minutes = safe / 60_000L
        val seconds = (safe / 1000L) % 60L
        val hundredths = (safe % 1000L) / 10L
        return String.format(Locale.ROOT, "%02d:%02d.%02d", minutes, seconds, hundredths)
    }

    /** Parsea LRC (simple o mejorado). Ignora metadatos y líneas sin marca de tiempo. */
    fun parseLrc(text: String?): List<TimedLine> {
        if (text.isNullOrBlank()) return emptyList()
        val clean = text.removePrefix("\uFEFF")
        var offset = 0L
        val out = ArrayList<TimedLine>()
        for (rawLine in clean.split('\n')) {
            val line = rawLine.trim().trimEnd('\r')
            if (line.isEmpty()) continue
            val offsetMatch = OFFSET_TAG.find(line)
            if (offsetMatch != null) {
                offset = offsetMatch.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            var rest = line
            val times = ArrayList<Long>()
            while (true) {
                val m = LEADING_TIME.find(rest) ?: break
                times += timestampToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
                rest = rest.substring(m.range.last + 1)
            }
            if (times.isEmpty()) continue
            val (lineText, words) = parseWords(rest, times.first())
            for (t in times) {
                val delta = t - times.first()
                out += TimedLine(
                    startMs = t,
                    text = lineText,
                    words = if (delta == 0L) words else words.map { it.copy(startMs = it.startMs + delta) }
                )
            }
        }
        // LRC: offset positivo adelanta la letra (aparece antes).
        val shifted = if (offset != 0L) shift(out, -offset) else out
        return withEndTimes(shifted.sortedBy { it.startMs })
    }

    private fun parseWords(rest: String, lineStart: Long): Pair<String, List<TimedWord>> {
        val matches = WORD_TAG.findAll(rest).toList()
        if (matches.isEmpty()) return rest.trim() to emptyList()
        val words = ArrayList<TimedWord>()
        val leading = rest.substring(0, matches.first().range.first)
        if (leading.isNotBlank()) words += TimedWord(lineStart, leading)
        matches.forEachIndexed { i, m ->
            val start = timestampToMs(m.groupValues[1], m.groupValues[2], m.groupValues[3])
            val end = if (i + 1 < matches.size) matches[i + 1].range.first else rest.length
            val chunk = rest.substring(m.range.last + 1, end)
            if (chunk.isNotEmpty()) words += TimedWord(start, chunk)
        }
        val text = words.joinToString("") { it.text }.trim()
        return text to words.filter { it.text.isNotBlank() }
    }

    private fun withEndTimes(lines: List<TimedLine>): List<TimedLine> =
        lines.mapIndexed { i, l ->
            if (l.endMs != null) l else l.copy(endMs = lines.getOrNull(i + 1)?.startMs)
        }

    /** Serializa a LRC. Con [withWords] y palabras presentes escribe LRC mejorado. */
    fun toLrc(
        lines: List<TimedLine>,
        withWords: Boolean = true,
        header: Map<String, String> = emptyMap()
    ): String {
        val sb = StringBuilder()
        for ((k, v) in header) {
            if (v.isNotBlank()) sb.append('[').append(k).append(':').append(v.replace("]", ")")).append("]\n")
        }
        for (l in lines.sortedBy { it.startMs }) {
            sb.append('[').append(formatTimestamp(l.startMs)).append(']')
            if (withWords && l.words.isNotEmpty()) {
                for (w in l.words) {
                    sb.append('<').append(formatTimestamp(w.startMs)).append('>').append(w.text)
                }
            } else {
                sb.append(l.text)
            }
            sb.append('\n')
        }
        return sb.toString().trimEnd('\n')
    }

    fun stripWordTags(lrc: String): String = lrc.replace(WORD_TAG, "")

    fun hasWordSync(lines: List<TimedLine>): Boolean = lines.any { it.words.size > 1 }

    fun plainText(lines: List<TimedLine>): String = lines.joinToString("\n") { it.text }

    /** Quita marcas de tiempo y metadatos de una letra para obtener texto plano. */
    fun toPlain(text: String?): String {
        if (text.isNullOrBlank()) return ""
        val parsed = parseLrc(text)
        if (parsed.isNotEmpty()) return plainText(parsed).trim()
        return text.lines().filterNot { it.trim().matches(Regex("""^\[[a-zA-Z#]+:.*]$""")) }
            .joinToString("\n").trim()
    }

    fun shift(lines: List<TimedLine>, deltaMs: Long): List<TimedLine> = lines.map { l ->
        l.copy(
            startMs = (l.startMs + deltaMs).coerceAtLeast(0L),
            endMs = l.endMs?.let { (it + deltaMs).coerceAtLeast(0L) },
            words = l.words.map { w -> w.copy(startMs = (w.startMs + deltaMs).coerceAtLeast(0L)) }
        )
    }

    fun detect(content: String?): LyricsFormat {
        if (content.isNullOrBlank()) return LyricsFormat.EMPTY
        val head = content.trimStart().removePrefix("\uFEFF").take(600)
        if (head.startsWith("<") && (head.contains("<tt") || head.contains(":tt"))) return LyricsFormat.TTML
        if (Regex("""(?m)^lines:\s*$""").containsMatchIn(content) &&
            Regex("""start_ms:""").containsMatchIn(content)
        ) return LyricsFormat.LYRICSFILE
        if (ANY_LINE_TIME.containsMatchIn(content)) {
            return if (WORD_TAG.containsMatchIn(content)) LyricsFormat.ENHANCED_LRC else LyricsFormat.LRC
        }
        return LyricsFormat.PLAIN
    }

    /** Convierte cualquier formato soportado a líneas con tiempo; texto plano → vacío. */
    fun parseAny(content: String?): List<TimedLine> = when (detect(content)) {
        LyricsFormat.TTML -> TtmlParser.parse(content.orEmpty())
        LyricsFormat.LYRICSFILE -> LyricsfileParser.parse(content.orEmpty())
        LyricsFormat.LRC, LyricsFormat.ENHANCED_LRC -> parseLrc(content)
        else -> emptyList()
    }
}

/**
 * Parser mínimo del Lyricsfile de LRCLIB (subconjunto YAML que genera `serde_yaml`).
 * Formato verificado contra `https://lrclib.net/api/get/{id}` (dic-2026):
 * ```
 * lines:
 * - text: Woke up underwater
 *   start_ms: 3720
 *   end_ms: 7017
 *   words:
 *   - text: 'Woke '
 *     start_ms: 3720
 * ```
 */
object LyricsfileParser {

    private val ITEM = Regex("""^(\s*)-\s+([A-Za-z_]+):\s?(.*)$""")
    private val KEY = Regex("""^(\s*)([A-Za-z_]+):\s?(.*)$""")

    private class LineAcc {
        var text: String? = null
        var start: Long? = null
        var end: Long? = null
        val words = ArrayList<WordAcc>()
    }

    private class WordAcc {
        var text: String? = null
        var start: Long? = null
    }

    fun parse(yaml: String): List<TimedLine> {
        val lines = ArrayList<LineAcc>()
        var inLines = false
        var lineIndent = -1
        var current: LineAcc? = null
        var currentWord: WordAcc? = null
        for (raw in yaml.split('\n')) {
            val row = raw.trimEnd('\r')
            if (row.isBlank() || row.trimStart().startsWith("#")) continue
            val indent = row.length - row.trimStart().length
            if (!inLines) {
                if (indent == 0 && row.trim() == "lines:") inLines = true
                continue
            }
            if (indent == 0 && !row.startsWith("-")) {
                // Otra clave de nivel superior: terminó la sección `lines`.
                inLines = false
                continue
            }
            val item = ITEM.find(row)
            if (item != null) {
                val itemIndent = item.groupValues[1].length
                if (lineIndent < 0) lineIndent = itemIndent
                if (itemIndent == lineIndent) {
                    current = LineAcc().also { lines += it }
                    currentWord = null
                    assignLine(current, item.groupValues[2], item.groupValues[3])
                } else {
                    val w = WordAcc()
                    current?.words?.add(w)
                    currentWord = w
                    assignWord(w, item.groupValues[2], item.groupValues[3])
                }
                continue
            }
            val key = KEY.find(row) ?: continue
            val keyIndent = key.groupValues[1].length
            if (currentWord != null && keyIndent > lineIndent + 2) {
                assignWord(currentWord, key.groupValues[2], key.groupValues[3])
            } else {
                current?.let { assignLine(it, key.groupValues[2], key.groupValues[3]) }
                if (keyIndent <= lineIndent + 2) currentWord = null
            }
        }
        return lines.mapNotNull { acc ->
            val start = acc.start ?: return@mapNotNull null
            val words = acc.words.mapNotNull { w ->
                val ws = w.start ?: return@mapNotNull null
                val wt = w.text ?: return@mapNotNull null
                TimedWord(ws, wt)
            }
            val text = acc.text ?: words.joinToString("") { it.text }
            TimedLine(start, text.trim(), acc.end, words)
        }.sortedBy { it.startMs }
    }

    private fun assignLine(acc: LineAcc, key: String, value: String) {
        when (key) {
            "text" -> acc.text = unquote(value)
            "start_ms" -> acc.start = value.trim().toDoubleOrNull()?.toLong()
            "end_ms" -> acc.end = value.trim().toDoubleOrNull()?.toLong()
        }
    }

    private fun assignWord(acc: WordAcc, key: String, value: String) {
        when (key) {
            "text" -> acc.text = unquote(value)
            "start_ms" -> acc.start = value.trim().toDoubleOrNull()?.toLong()
        }
    }

    fun unquote(value: String): String {
        val v = value.trim()
        if (v.length >= 2 && v.startsWith("'") && v.endsWith("'")) {
            return v.substring(1, v.length - 1).replace("''", "'")
        }
        if (v.length >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            val inner = v.substring(1, v.length - 1)
            val sb = StringBuilder()
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                if (c == '\\' && i + 1 < inner.length) {
                    when (val n = inner[i + 1]) {
                        'n' -> sb.append('\n')
                        't' -> sb.append('\t')
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        'u' -> {
                            val hex = inner.substring(i + 2, minOf(i + 6, inner.length))
                            hex.toIntOrNull(16)?.let { sb.append(it.toChar()) }
                            i += 4
                        }
                        else -> sb.append(n)
                    }
                    i += 2
                } else {
                    sb.append(c)
                    i++
                }
            }
            return sb.toString()
        }
        return if (v == "~" || v == "null") "" else v
    }
}

/** Parser de TTML (W3C Timed Text) para importar letras de Apple Music y similares. */
object TtmlParser {

    fun parse(xml: String): List<TimedLine> {
        val doc = try {
            val factory = DocumentBuilderFactory.newInstance()
            factory.isNamespaceAware = false
            // Sin DTD ni entidades externas (XXE).
            runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { factory.isExpandEntityReferences = false }
            factory.newDocumentBuilder().parse(xml.trim().removePrefix("\uFEFF").byteInputStream(Charsets.UTF_8))
        } catch (e: Exception) {
            return emptyList()
        }
        val out = ArrayList<TimedLine>()
        val all = doc.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? Element ?: continue
            if (localName(el) != "p") continue
            val begin = parseTime(el.getAttribute("begin")) ?: continue
            val end = parseTime(el.getAttribute("end"))
            val words = ArrayList<TimedWord>()
            collectSpans(el, words)
            val text = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }.replace(Regex("\\s+"), " ").trim()
            } else {
                textOf(el).replace(Regex("\\s+"), " ").trim()
            }
            if (text.isEmpty()) continue
            out += TimedLine(begin, text, end, words.filter { it.text.isNotBlank() })
        }
        return out.sortedBy { it.startMs }
    }

    private fun localName(el: Element): String = el.nodeName.substringAfter(':')

    private fun collectSpans(parent: Element, out: MutableList<TimedWord>) {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n is Element && localName(n) == "span") {
                val begin = parseTime(n.getAttribute("begin"))
                if (begin != null) {
                    val raw = textOf(n)
                    // Los espacios entre spans viven en nodos de texto hermanos.
                    val next = n.nextSibling
                    val spacer = if (next != null && next.nodeType == Node.TEXT_NODE &&
                        next.nodeValue?.isNotEmpty() == true && next.nodeValue!!.isBlank()
                    ) " " else ""
                    out += TimedWord(begin, raw + spacer)
                } else {
                    collectSpans(n, out)
                }
            }
        }
    }

    private fun textOf(node: Node): String {
        val sb = StringBuilder()
        val children = node.childNodes
        for (i in 0 until children.length) {
            val c = children.item(i)
            when {
                c.nodeType == Node.TEXT_NODE -> sb.append(c.nodeValue ?: "")
                c is Element && localName(c) == "br" -> sb.append(' ')
                c is Element -> sb.append(textOf(c))
            }
        }
        return sb.toString()
    }

    /** Acepta `hh:mm:ss.fff`, `mm:ss.fff`, `ss.fff`, `12.3s`, `1234ms`. */
    fun parseTime(value: String?): Long? {
        val v = value?.trim().orEmpty()
        if (v.isEmpty()) return null
        return try {
            when {
                v.endsWith("ms") -> v.removeSuffix("ms").toDouble().toLong()
                v.endsWith("s") && !v.contains(':') -> (v.removeSuffix("s").toDouble() * 1000).toLong()
                v.contains(':') -> {
                    val parts = v.split(':')
                    var seconds = 0.0
                    for (p in parts.take(3)) seconds = seconds * 60 + p.toDouble()
                    (seconds * 1000).toLong()
                }
                else -> (v.toDouble() * 1000).toLong()
            }
        } catch (e: NumberFormatException) {
            null
        }
    }
}
