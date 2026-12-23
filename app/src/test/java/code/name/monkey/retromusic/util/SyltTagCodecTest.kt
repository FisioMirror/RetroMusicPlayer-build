package code.name.monkey.retromusic.util

import org.jaudiotagger.tag.id3.AbstractID3v2Frame
import org.jaudiotagger.tag.id3.AbstractID3v2Tag
import org.jaudiotagger.tag.id3.ID3v23Tag
import org.jaudiotagger.tag.id3.ID3v24Tag
import org.jaudiotagger.tag.id3.framebody.FrameBodySYLT
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

class SyltTagCodecTest {

    private val lrc = "[00:01.00]Hola ñandú\n[00:02.50]Chau"
    private val lrc2 = "[00:10.00]Otra letra\n[01:00.75]Final"

    private fun bodyDe(tag: org.jaudiotagger.tag.Tag): FrameBodySYLT? {
        val fields = tag.getFields("SYLT")
        val field = fields.firstOrNull() ?: return null
        return (field as? AbstractID3v2Frame)?.body as? FrameBodySYLT
    }

    private fun bytesDe(tag: AbstractID3v2Tag): ByteArray {
        val out = ByteArrayOutputStream()
        tag.write(out)
        return out.toByteArray()
    }

    @Test
    fun escribeYLeeV24ConSerializacionReal() {
        val tag = ID3v24Tag()
        assertTrue(SyltTagCodec.write(tag, lrc, "spa"))
        val body = bodyDe(tag)
        assertNotNull(body)
        assertEquals(SyltEncoder.ENCODING_UTF_8, body!!.textEncoding.toInt() and 0xff)
        assertEquals("spa", body.language)
        assertEquals(SyltEncoder.TIMESTAMP_MILLISECONDS, body.timeStampFormat)
        assertEquals(SyltTagCodec.CONTENT_TYPE_LYRICS, body.contentType)
        assertEquals(lrc, SyltTagCodec.read(tag))

        val back = ID3v24Tag(ByteBuffer.wrap(bytesDe(tag)))
        assertEquals(lrc, SyltTagCodec.read(back))
        assertTrue(SyltTagCodec.hasSyncedLyrics(back))
    }

    @Test
    fun escribeYLeeV23ConUtf16YSerializacionReal() {
        val tag = ID3v23Tag()
        assertTrue(SyltTagCodec.write(tag, lrc))
        val body = bodyDe(tag)
        assertNotNull(body)
        assertEquals(SyltEncoder.ENCODING_UTF_16, body!!.textEncoding.toInt() and 0xff)
        assertEquals(SyltTagCodec.DEFAULT_LANGUAGE, body.language)
        assertEquals(lrc, SyltTagCodec.read(tag))

        val back = ID3v23Tag(ByteBuffer.wrap(bytesDe(tag)))
        assertEquals(lrc, SyltTagCodec.read(back))
    }

    @Test
    fun escribirDeNuevoReemplazaElFrameAnterior() {
        val tag = ID3v24Tag()
        assertTrue(SyltTagCodec.write(tag, lrc))
        assertTrue(SyltTagCodec.write(tag, lrc2))
        assertEquals(1, tag.getFields("SYLT").size)
        assertEquals(lrc2, SyltTagCodec.read(tag))
    }

    @Test
    fun lrcSinTimestampsNoEscribeNada() {
        val tag = ID3v24Tag()
        assertFalse(SyltTagCodec.write(tag, "texto plano sin tiempos"))
        assertFalse(SyltTagCodec.write(tag, ""))
        assertTrue(tag.getFields("SYLT").isEmpty())
        assertNull(SyltTagCodec.read(tag))
    }

    @Test
    fun idiomaSeNormalizaYSiEsInvalidoUsaUnd() {
        val valido = ID3v24Tag()
        assertTrue(SyltTagCodec.write(valido, lrc, "SPA"))
        assertEquals("spa", bodyDe(valido)?.language)

        val invalido = ID3v24Tag()
        assertTrue(SyltTagCodec.write(invalido, lrc, "español"))
        assertEquals(SyltTagCodec.DEFAULT_LANGUAGE, bodyDe(invalido)?.language)
    }

    @Test
    fun tagNoId3DevuelveFalseYNoLee() {
        val vorbis = VorbisCommentTag()
        assertFalse(SyltTagCodec.write(vorbis, lrc))
        assertNull(SyltTagCodec.read(vorbis))
        assertFalse(SyltTagCodec.hasSyncedLyrics(vorbis))
    }

    @Test
    fun tagId3VacioNoTieneSylt() {
        val tag = ID3v24Tag()
        assertNull(SyltTagCodec.read(tag))
        assertFalse(SyltTagCodec.hasSyncedLyrics(tag))
    }

    @Test
    fun writePayloadDirectoConservaDatos() {
        val tag = ID3v24Tag()
        val payload = SyltEncoder.encodeLrc(lrc, SyltEncoder.ENCODING_UTF_8)
        assertNotNull(payload)
        assertTrue(SyltTagCodec.writePayload(tag, payload!!))
        assertEquals(lrc, SyltTagCodec.read(tag))
        assertFalse(SyltTagCodec.writePayload(tag, ByteArray(0)))
    }
}
