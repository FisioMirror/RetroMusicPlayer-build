package code.name.monkey.retromusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyltEncoderTest {

    @Test
    fun parseLrcNormalizaTimestampsYTexto() {
        val lrc = """
            [ar:Artista]
            [00:12.34] Primera línea
            [00:15.500]Segunda
            [01:02]Tercera
        """.trimIndent()
        val lines = SyltEncoder.parseLrc(lrc)
        assertEquals(3, lines.size)
        assertEquals(12_340, lines[0].timeMillis)
        assertEquals("Primera línea", lines[0].text)
        assertEquals(15_500, lines[1].timeMillis)
        assertEquals("Segunda", lines[1].text)
        assertEquals(62_000, lines[2].timeMillis)
        assertEquals("Tercera", lines[2].text)
    }

    @Test
    fun parseLrcSoportaVariosTimestampsEnUnaLineaYOrdena() {
        val lrc = """
            [00:20.00][00:05.00]Estribillo
            [00:10.00]Verso
        """.trimIndent()
        val lines = SyltEncoder.parseLrc(lrc)
        assertEquals(3, lines.size)
        assertEquals(5_000, lines[0].timeMillis)
        assertEquals(10_000, lines[1].timeMillis)
        assertEquals(20_000, lines[2].timeMillis)
        assertEquals("Estribillo", lines[0].text)
        assertEquals("Estribillo", lines[2].text)
    }

    @Test
    fun parseLrcIgnoraLineasSinTiempoYDevuelveVacioSiNoHayNada() {
        assertTrue(SyltEncoder.parseLrc("solo texto\n[ti:canción]").isEmpty())
        assertTrue(SyltEncoder.parseLrc("").isEmpty())
    }

    @Test
    fun encodeLrcUtf8RoundTrip() {
        val lrc = "[00:01.00]Hola ñandú\n[00:02.50]Chau"
        val payload = SyltEncoder.encodeLrc(lrc, SyltEncoder.ENCODING_UTF_8)
        assertNotNull(payload)
        val parsed = SyltEncoder.parsePayload(
            payload!!,
            SyltEncoder.ENCODING_UTF_8,
            SyltEncoder.TIMESTAMP_MILLISECONDS
        )
        assertEquals(lrc, parsed)
    }

    @Test
    fun encodeLrcUtf16RoundTrip() {
        val lrc = "[01:23.45]Letra con acentos: canción"
        val payload = SyltEncoder.encodeLrc(lrc, SyltEncoder.ENCODING_UTF_16)
        assertNotNull(payload)
        val parsed = SyltEncoder.parsePayload(
            payload!!,
            SyltEncoder.ENCODING_UTF_16,
            SyltEncoder.TIMESTAMP_MILLISECONDS
        )
        assertEquals(lrc, parsed)
    }

    @Test
    fun encodeLrcSinLineasDevuelveNull() {
        assertNull(SyltEncoder.encodeLrc("sin timestamps"))
    }

    @Test
    fun parsePayloadConTimestampInvalidoDevuelveVacio() {
        val payload = SyltEncoder.encodeLrc("[00:01.00]Hola")!!
        assertEquals("", SyltEncoder.parsePayload(payload, SyltEncoder.ENCODING_UTF_8, 0))
        assertEquals("", SyltEncoder.parsePayload(ByteArray(0), SyltEncoder.ENCODING_UTF_8, 2))
    }

    @Test
    fun parseLegacyHeaderPayloadIncluyeHeader() {
        // [encoding=0][lang=spa][ts=2][ctype=1][desc vacía 0] + "Hi\0" + 00 00 04 D2 (1234 ms)
        val raw = byteArrayOf(
            0, 's'.code.toByte(), 'p'.code.toByte(), 'a'.code.toByte(),
            2, 1, 0,
            'H'.code.toByte(), 'i'.code.toByte(), 0,
            0, 0, 0x04, 0xD2.toByte()
        )
        val parsed = SyltEncoder.parseLegacyHeaderPayload(raw)
        assertEquals("[00:01.23]Hi", parsed)
    }

    @Test
    fun parseLegacyHeaderPayloadRechazaBytesCortos() {
        assertNull(SyltEncoder.parseLegacyHeaderPayload(byteArrayOf(0, 1, 2)))
    }
}
