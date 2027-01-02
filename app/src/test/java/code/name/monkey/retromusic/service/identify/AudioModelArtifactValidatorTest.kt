package code.name.monkey.retromusic.service.identify

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.security.MessageDigest

class AudioModelArtifactValidatorTest {
    private lateinit var file: File

    @Before
    fun setUp() {
        file = File.createTempFile("audio-model", ".tflite")
        file.writeBytes(ByteArray(4) + "TFL3".toByteArray() + ByteArray(12))
    }

    @After
    fun tearDown() {
        file.delete()
    }

    @Test
    fun acceptsExactModelArtifact() {
        val result = AudioModelArtifactValidator.validate(file, file.length(), sha256(file))
        assertTrue(result.valid)
        assertEquals(AudioModelValidationIssue.NONE, result.issue)
    }

    @Test
    fun rejectsWrongSize() {
        val result = AudioModelArtifactValidator.validate(file, file.length() + 1, sha256(file))
        assertEquals(AudioModelValidationIssue.SIZE_MISMATCH, result.issue)
    }

    @Test
    fun rejectsInvalidHeader() {
        file.writeBytes(ByteArray(4) + "NOPE".toByteArray() + ByteArray(12))
        val result = AudioModelArtifactValidator.validate(file, file.length(), sha256(file))
        assertEquals(AudioModelValidationIssue.INVALID_HEADER, result.issue)
    }

    @Test
    fun rejectsChecksumMismatch() {
        val result = AudioModelArtifactValidator.validate(file, file.length(), "0".repeat(64))
        assertEquals(AudioModelValidationIssue.CHECKSUM_MISMATCH, result.issue)
    }

    @Test
    fun reportsMissingModel() {
        val missing = File(file.parentFile, "missing-${System.nanoTime()}.tflite")
        assertEquals(
            AudioModelValidationIssue.MISSING,
            AudioModelArtifactValidator.validate(missing, 8, "0".repeat(64)).issue
        )
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        return digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}
