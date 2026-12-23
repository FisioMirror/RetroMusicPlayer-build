package code.name.monkey.retromusic.util

import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.ID3v23Frame
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Frame
import org.jaudiotagger.tag.id3.ID3v24Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodySYLT
import java.util.Locale

/**
 * Escritura/lectura de letras sincronizadas embebidas como frame ID3v2 SYLT usando
 * jaudiotagger. Solo aplica a tags ID3v2.3/ID3v2.4 (MP3); para otros formatos
 * (Vorbis, MP4, etc.) devuelve false/null sin tocar el archivo.
 *
 * El payload de datos lo arma [SyltEncoder] (texto por línea + timestamp ms big-endian);
 * jaudiotagger agrega el header del frame (encoding, idioma, formato de timestamp, tipo y
 * descripción). Verificado contra las clases reales de jaudiotagger 2.3.15.
 */
object SyltTagCodec {

    const val CONTENT_TYPE_LYRICS = 1
    const val DEFAULT_LANGUAGE = "und"

    private val LANGUAGE_REGEX = Regex("^[a-z]{3}$")

    /** Encoding admitido por cada versión ID3v2 (UTF-8 es válido en 2.4; en 2.3 va UTF-16). */
    fun encodingFor(tag: Tag): Int? = when (tag) {
        is ID3v24Tag -> SyltEncoder.ENCODING_UTF_8
        is ID3v23Tag -> SyltEncoder.ENCODING_UTF_16
        else -> null
    }

    /**
     * Escribe un frame SYLT con las líneas sincronizadas de [lrc].
     * Reemplaza cualquier SYLT previo. Devuelve true si el tag quedó actualizado.
     */
    fun write(tag: Tag, lrc: String, language: String = DEFAULT_LANGUAGE): Boolean {
        val encoding = encodingFor(tag) ?: return false
        val payload = SyltEncoder.encodeLrc(lrc, encoding) ?: return false
        return writePayload(tag, payload, encoding, language)
    }

    /**
     * Escribe un frame SYLT a partir de un payload de datos ya codificado
     * (pares texto+timestamp; ver [SyltEncoder.encodeLines]).
     */
    fun writePayload(
        tag: Tag,
        payload: ByteArray,
        language: String = DEFAULT_LANGUAGE
    ): Boolean {
        val encoding = encodingFor(tag) ?: return false
        return writePayload(tag, payload, encoding, language)
    }

    private fun writePayload(
        tag: Tag,
        payload: ByteArray,
        encoding: Int,
        language: String
    ): Boolean {
        if (payload.isEmpty()) return false
        val lang = language.lowercase(Locale.ROOT).takeIf { LANGUAGE_REGEX.matches(it) }
            ?: DEFAULT_LANGUAGE
        val frame = when (tag) {
            is ID3v24Tag -> ID3v24Frame("SYLT")
            is ID3v23Tag -> ID3v23Frame("SYLT")
            else -> return false
        }
        return try {
            val body = FrameBodySYLT(
                encoding,
                lang,
                SyltEncoder.TIMESTAMP_MILLISECONDS,
                CONTENT_TYPE_LYRICS,
                "",
                payload
            )
            frame.setBody(body)
            try {
                tag.deleteField("SYLT")
            } catch (_: Exception) {
                // No había SYLT previo o el tag no soporta borrar por id: seguimos.
            }
            tag.setField(frame)
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Lee el primer frame SYLT del tag y devuelve LRC (`[mm:ss.xx]texto`), o null.
     * Soporta el payload real de jaudiotagger (datos sin header) y, como fallback,
     * el formato con header incluido.
     */
    fun read(tag: Tag): String? {
        return try {
            for (field in tag.getFields("SYLT")) {
                val body = (field as? AbstractID3v2Frame)?.body as? FrameBodySYLT ?: continue
                val raw = body.lyrics ?: continue
                val encoding = body.textEncoding.toInt() and 0xff
                val lrc = SyltEncoder.parsePayload(raw, encoding, body.timeStampFormat)
                if (lrc.isNotBlank()) return lrc
                val legacy = SyltEncoder.parseLegacyHeaderPayload(raw)
                if (!legacy.isNullOrBlank()) return legacy
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    /** Devuelve true si el tag tiene al menos un frame SYLT legible con líneas. */
    fun hasSyncedLyrics(tag: Tag): Boolean = !read(tag).isNullOrBlank()
}
