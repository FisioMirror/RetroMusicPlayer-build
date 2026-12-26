package code.name.monkey.retromusic.service.vault

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultLockTest {

    @Test
    fun validPinRequiresDigitsAndLength() {
        assertTrue(VaultPinHasher.isValidPin("1234"))
        assertTrue(VaultPinHasher.isValidPin("123456789012"))
        assertFalse(VaultPinHasher.isValidPin("123"))
        assertFalse(VaultPinHasher.isValidPin("1234567890123"))
        assertFalse(VaultPinHasher.isValidPin("12a4"))
        assertFalse(VaultPinHasher.isValidPin(""))
        assertFalse(VaultPinHasher.isValidPin(" 1234"))
    }

    @Test
    fun encodeAndVerifyRoundTrip() {
        val salt = ByteArray(16) { it.toByte() }
        val stored = VaultPinHasher.encode("2468", salt, iterations = 500)
        assertTrue(stored.startsWith("v1\$500\$"))
        assertTrue(VaultPinHasher.verify("2468", stored))
        assertFalse(VaultPinHasher.verify("2469", stored))
        assertFalse(VaultPinHasher.verify("24680", stored))
        assertFalse(VaultPinHasher.verify("", stored))
    }

    @Test
    fun samePinWithDifferentSaltProducesDifferentHash() {
        val saltA = ByteArray(16) { 1 }
        val saltB = ByteArray(16) { 2 }
        val a = VaultPinHasher.encode("1357", saltA, iterations = 300)
        val b = VaultPinHasher.encode("1357", saltB, iterations = 300)
        assertNotEquals(a, b)
        assertTrue(VaultPinHasher.verify("1357", a))
        assertTrue(VaultPinHasher.verify("1357", b))
    }

    @Test
    fun malformedStoredValueNeverVerifies() {
        assertFalse(VaultPinHasher.verify("1234", null))
        assertFalse(VaultPinHasher.verify("1234", ""))
        assertFalse(VaultPinHasher.verify("1234", "basura"))
        assertFalse(VaultPinHasher.verify("1234", "v1\$500\$zz\$00"))
        assertFalse(VaultPinHasher.verify("1234", "v2\$500\$00\$00"))
        assertFalse(VaultPinHasher.verify("1234", "v1\$0\$00\$00"))
        assertFalse(VaultPinHasher.verify("1234", "v1\$abc\$00\$00"))
        assertFalse(VaultPinHasher.verify("1234", "v1\$500\$00"))
        assertFalse(VaultPinHasher.verify("1234", "v1\$500\$\$"))
    }

    @Test
    fun tamperedHashDoesNotVerify() {
        val salt = ByteArray(16) { 7 }
        val stored = VaultPinHasher.encode("8642", salt, iterations = 300)
        val tampered = stored.dropLast(1) + if (stored.last() == '0') '1' else '0'
        assertFalse(VaultPinHasher.verify("8642", tampered))
    }
}
