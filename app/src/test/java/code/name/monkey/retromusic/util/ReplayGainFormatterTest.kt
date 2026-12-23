package code.name.monkey.retromusic.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReplayGainFormatterTest {

    @Test
    fun normalizarGain_validoSinSufijoDb() {
        assertEquals("-7.25 dB", ReplayGainFormatter.normalizarGain("-7.25"))
    }

    @Test
    fun normalizarGain_validoConSufijoDb() {
        assertEquals("-7.25 dB", ReplayGainFormatter.normalizarGain("-7.25 dB"))
    }

    @Test
    fun normalizarGain_validoComaDecimal() {
        assertEquals("-7.25 dB", ReplayGainFormatter.normalizarGain("-7,25"))
    }

    @Test
    fun normalizarGain_validoSignoMas() {
        assertEquals("+1.5 dB", ReplayGainFormatter.normalizarGain("+1.5 dB"))
    }

    @Test
    fun normalizarGain_validoCero() {
        assertEquals("0 dB", ReplayGainFormatter.normalizarGain("0"))
    }

    @Test
    fun normalizarGain_fueraDeRangoMinimo() {
        assertNull(ReplayGainFormatter.normalizarGain("-61"))
    }

    @Test
    fun normalizarGain_fueraDeRangoMaximo() {
        assertNull(ReplayGainFormatter.normalizarGain("20.1 dB"))
    }

    @Test
    fun normalizarGain_basura() {
        assertNull(ReplayGainFormatter.normalizarGain("abc"))
        assertNull(ReplayGainFormatter.normalizarGain("not a number"))
    }

    @Test
    fun normalizarGain_vacio() {
        assertNull(ReplayGainFormatter.normalizarGain(null))
        assertNull(ReplayGainFormatter.normalizarGain(""))
        assertNull(ReplayGainFormatter.normalizarGain("   "))
    }

    @Test
    fun normalizarPeak_valido() {
        assertEquals("0.98", ReplayGainFormatter.normalizarPeak("0.98"))
    }

    @Test
    fun normalizarPeak_validoEntero() {
        assertEquals("1", ReplayGainFormatter.normalizarPeak("1"))
    }

    @Test
    fun normalizarPeak_validoComaDecimal() {
        assertEquals("0.5", ReplayGainFormatter.normalizarPeak("0,5"))
    }

    @Test
    fun normalizarPeak_ceroInvalido() {
        assertNull(ReplayGainFormatter.normalizarPeak("0"))
    }

    @Test
    fun normalizarPeak_negativoInvalido() {
        assertNull(ReplayGainFormatter.normalizarPeak("-0.5"))
    }

    @Test
    fun normalizarPeak_fueraDeRangoMaximo() {
        assertNull(ReplayGainFormatter.normalizarPeak("2.01"))
    }

    @Test
    fun normalizarPeak_basura() {
        assertNull(ReplayGainFormatter.normalizarPeak("abc"))
    }

    @Test
    fun normalizarPeak_vacio() {
        assertNull(ReplayGainFormatter.normalizarPeak(null))
        assertNull(ReplayGainFormatter.normalizarPeak(""))
    }
}
