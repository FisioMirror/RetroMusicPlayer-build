package code.name.monkey.retromusic.service.identify

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FingerprintDecoderTest {

    @Test
    fun parseRawFingerprintConservaBitsUnsignedYSigned() {
        val parsed = FingerprintDecoder.parseRawFingerprint("0,4294967295,-2147483648")

        assertArrayEquals(intArrayOf(0, -1, Int.MIN_VALUE), parsed)
    }

    @Test
    fun hammingDistanceComparaBitsDe32En32() {
        val distance = FingerprintDecoder.hammingDistance(
            intArrayOf(0, -1),
            intArrayOf(0, 0)
        )

        assertEquals(0.5f, distance!!, 0.0001f)
    }

    @Test
    fun hammingDistanceRechazaLongitudesDistintas() {
        assertNull(FingerprintDecoder.hammingDistance(intArrayOf(1), intArrayOf(1, 2)))
    }
}
