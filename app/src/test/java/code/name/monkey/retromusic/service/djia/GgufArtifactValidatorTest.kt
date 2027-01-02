package code.name.monkey.retromusic.service.djia

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class GgufArtifactValidatorTest {
    private lateinit var file: File

    @Before
    fun setUp() {
        file = File.createTempFile("gguf-validator", ".gguf")
        file.writeBytes("GGUF".toByteArray() + ByteArray(12))
    }

    @After
    fun tearDown() {
        file.delete()
    }

    @Test
    fun acceptsExactSizeHeaderAndChecksum() {
        val result = GgufArtifactValidator.validate(file, file.length(), sha256(file))
        assertTrue(result.valid)
        assertEquals(GgufValidationIssue.NONE, result.issue)
    }

    @Test
    fun rejectsWrongSizeBeforeHashing() {
        val result = GgufArtifactValidator.validate(file, file.length() + 1, sha256(file))
        assertFalse(result.valid)
        assertEquals(GgufValidationIssue.SIZE_MISMATCH, result.issue)
    }

    @Test
    fun rejectsInvalidHeader() {
        file.writeBytes("NOPE".toByteArray() + ByteArray(12))
        val result = GgufArtifactValidator.validate(file, file.length(), sha256(file))
        assertEquals(GgufValidationIssue.INVALID_HEADER, result.issue)
    }

    @Test
    fun rejectsChecksumMismatch() {
        val result = GgufArtifactValidator.validate(file, file.length(), "0".repeat(64))
        assertEquals(GgufValidationIssue.CHECKSUM_MISMATCH, result.issue)
    }

    @Test
    fun reportsMissingFile() {
        val missing = File(file.parentFile, "missing-${System.nanoTime()}.gguf")
        assertEquals(
            GgufValidationIssue.MISSING,
            GgufArtifactValidator.validate(missing, 4, "0".repeat(64)).issue
        )
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
