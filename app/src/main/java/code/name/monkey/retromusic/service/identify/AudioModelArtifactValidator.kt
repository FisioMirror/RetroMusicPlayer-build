package code.name.monkey.retromusic.service.identify

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class AudioModelValidationIssue {
    NONE,
    MISSING,
    SIZE_MISMATCH,
    INVALID_HEADER,
    CHECKSUM_MISMATCH
}

data class AudioModelValidationResult(
    val issue: AudioModelValidationIssue
) {
    val valid: Boolean get() = issue == AudioModelValidationIssue.NONE
}

object AudioModelArtifactValidator {
    fun validate(file: File, expectedSize: Long, expectedSha256: String): AudioModelValidationResult {
        if (!file.isFile) return AudioModelValidationResult(AudioModelValidationIssue.MISSING)
        if (file.length() != expectedSize) {
            return AudioModelValidationResult(AudioModelValidationIssue.SIZE_MISMATCH)
        }
        if (!hasTfliteHeader(file)) {
            return AudioModelValidationResult(AudioModelValidationIssue.INVALID_HEADER)
        }
        if (!sha256(file).equals(expectedSha256, ignoreCase = true)) {
            return AudioModelValidationResult(AudioModelValidationIssue.CHECKSUM_MISMATCH)
        }
        return AudioModelValidationResult(AudioModelValidationIssue.NONE)
    }

    private fun hasTfliteHeader(file: File): Boolean {
        val header = ByteArray(MAGIC_OFFSET + MAGIC_SIZE)
        if (file.length() <= header.size) return false
        return try {
            FileInputStream(file).use { input ->
                if (input.read(header) != header.size) return false
            }
            String(header, MAGIC_OFFSET, MAGIC_SIZE, Charsets.US_ASCII) == MAGIC
        } catch (_: Exception) {
            false
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER_SIZE)
        FileInputStream(file).use { input ->
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read > 0) digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    private const val MAGIC_OFFSET = 4
    private const val MAGIC_SIZE = 4
    private const val MAGIC = "TFL3"
    private const val BUFFER_SIZE = 64 * 1024
}
