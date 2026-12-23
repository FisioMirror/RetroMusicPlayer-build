package code.name.monkey.retromusic.util

import java.nio.charset.Charset
import java.util.Locale

/**
 * Codificador/decodificador puro (sin Android) del frame ID3v2 SYLT ("synchronised lyrics").
 *
 * Formato del payload de datos (lo que jaudiotagger devuelve en `FrameBodySYLT.getLyrics()`):
 * para cada línea -> bytes del texto en el charset del frame + terminador nulo + 4 bytes
 * big-endian con el timestamp. El header del frame (encoding, language, timestampFormat,
 * contentType, description) lo maneja jaudiotagger y NO forma parte de estos datos.
 *
 * También se soporta el formato "header incluido" por compatibilidad: [encoding 1][lang 3]
 * [timestampFormat 1][contentType 1][description 0][datos...].
 */
object SyltEncoder {

    const val ENCODING_ISO_8859_1 = 0
    const val ENCODING_UTF_16 = 1
    const val ENCODING_UTF_16BE = 2
    const val ENCODING_UTF_8 = 3

    const val TIMESTAMP_MILLISECONDS = 2

    data class SyltLine(val timeMillis: Int, val text: String)

    private val LRC_TIME_TAG = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** Charset de ID3 según el byte de encoding (fuera de rango => UTF-8). */
    fun charsetFor(encoding: Int): Charset = when (encoding) {
        ENCODING_ISO_8859_1 -> Charsets.ISO_8859_1
        ENCODING_UTF_16 -> Charsets.UTF_16
        ENCODING_UTF_16BE -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }

    /** Tamaño en bytes del terminador nulo según el encoding (2 para UTF-16). */
    fun terminatorSize(encoding: Int): Int =
        if (encoding == ENCODING_UTF_16 || encoding == ENCODING_UTF_16BE) 2 else 1

    /**
     * Parsea texto LRC a líneas con timestamp en milisegundos.
     * Ignora etiquetas de metadatos (`[ar:...]`, `[ti:...]`) y líneas sin texto.
     * Soporta varios timestamps en una misma línea y ordena por tiempo (estable).
     */
    fun parseLrc(lrc: String): List<SyltLine> {
        val result = mutableListOf<SyltLine>()
        for (rawLine in lrc.lines()) {
            val matches = LRC_TIME_TAG.findAll(rawLine).toList()
            if (matches.isEmpty()) continue
            val text = rawLine.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val minutes = match.groupValues[1].toIntOrNull() ?: continue
                val seconds = match.groupValues[2].toIntOrNull() ?: continue
                val fractionRaw = match.groupValues[3]
                val fractionMs = when (fractionRaw.length) {
                    0 -> 0
                    1 -> (fractionRaw.toIntOrNull() ?: 0) * 100
                    2 -> (fractionRaw.toIntOrNull() ?: 0) * 10
                    else -> fractionRaw.take(3).toIntOrNull() ?: 0
                }
                val millis = (minutes * 60 + seconds) * 1000 + fractionMs
                if (millis >= 0) result += SyltLine(millis, text)
            }
        }
        return result.sortedBy { it.timeMillis }
    }

    /**
     * Convierte líneas en el payload de datos SYLT (formato que espera `getLyrics()`).
     * Devuelve null si no hay líneas válidas.
     */
    fun encodeLines(lines: List<SyltLine>, encoding: Int = ENCODING_UTF_8): ByteArray? {
        val valid = lines.filter { it.text.isNotBlank() && it.timeMillis >= 0 }
        if (valid.isEmpty()) return null
        val charset = charsetFor(encoding)
        val terminator = terminatorSize(encoding)
        val out = java.io.ByteArrayOutputStream()
        for (line in valid) {
            out.write(line.text.toByteArray(charset))
            repeat(terminator) { out.write(0) }
            val ms = line.timeMillis
            out.write((ms ushr 24) and 0xff)
            out.write((ms ushr 16) and 0xff)
            out.write((ms ushr 8) and 0xff)
            out.write(ms and 0xff)
        }
        return out.toByteArray()
    }

    /** Conveniencia: LRC -> payload de datos SYLT. */
    fun encodeLrc(lrc: String, encoding: Int = ENCODING_UTF_8): ByteArray? =
        encodeLines(parseLrc(lrc), encoding)

    /**
     * Decodifica el payload de datos (sin header) de un frame SYLT y devuelve LRC.
     * [timestampFormat]: 2 = milisegundos; 1 = frames MPEG (aproximación 38.28125 fps).
     */
    fun parsePayload(data: ByteArray, encoding: Int, timestampFormat: Int): String {
        if (data.isEmpty()) return ""
        if (timestampFormat != 1 && timestampFormat != TIMESTAMP_MILLISECONDS) return ""
        val charset = charsetFor(encoding)
        val terminator = terminatorSize(encoding)
        val lines = mutableListOf<String>()
        var offset = 0
        while (offset < data.size) {
            val textEnd = findNullTerminator(data, offset, terminator)
            if (textEnd < 0 || textEnd + terminator + 4 > data.size) break
            val textBytes = data.copyOfRange(offset, textEnd)
            val text = try {
                String(textBytes, charset).replace('\u0000', ' ').trim()
            } catch (_: Exception) {
                ""
            }
            val timestampStart = textEnd + terminator
            val rawStamp = readInt32(data, timestampStart)
            val millis = if (timestampFormat == TIMESTAMP_MILLISECONDS) {
                rawStamp
            } else {
                (rawStamp * 1000.0 / 38.28125).toInt()
            }.coerceAtLeast(0)
            offset = timestampStart + 4
            if (text.isNotBlank()) {
                lines += formatLrcLine(millis, text)
            }
        }
        return lines.joinToString("\n")
    }

    /**
     * Decodifica un payload que incluye el header del frame (encoding, lang, timestampFormat,
     * contentType, description). Devuelve null si el header no es válido.
     */
    fun parseLegacyHeaderPayload(raw: ByteArray): String? {
        if (raw.size < 6) return null
        val encoding = raw[0].toInt() and 0xff
        val timestampFormat = raw[4].toInt() and 0xff
        if (timestampFormat != 1 && timestampFormat != TIMESTAMP_MILLISECONDS) return null
        val terminator = terminatorSize(encoding)
        val descriptionEnd = findNullTerminator(raw, 6, terminator)
        if (descriptionEnd < 0) return null
        val data = raw.copyOfRange(descriptionEnd + terminator, raw.size)
        return parsePayload(data, encoding, timestampFormat)
    }

    private fun formatLrcLine(millis: Int, text: String): String {
        val seconds = millis / 1000
        val hundredths = (millis % 1000) / 10
        return String.format(
            Locale.ROOT,
            "[%02d:%02d.%02d]%s",
            seconds / 60,
            seconds % 60,
            hundredths,
            text
        )
    }

    private fun findNullTerminator(raw: ByteArray, start: Int, terminatorSize: Int): Int {
        var i = start
        while (i + terminatorSize <= raw.size) {
            if (terminatorSize == 1) {
                if (raw[i].toInt() == 0) return i
            } else if (raw[i].toInt() == 0 && raw[i + 1].toInt() == 0) {
                return i
            }
            i += terminatorSize
        }
        return -1
    }

    private fun readInt32(raw: ByteArray, offset: Int): Int =
        ((raw[offset].toInt() and 0xff) shl 24) or
            ((raw[offset + 1].toInt() and 0xff) shl 16) or
            ((raw[offset + 2].toInt() and 0xff) shl 8) or
            (raw[offset + 3].toInt() and 0xff)
}
