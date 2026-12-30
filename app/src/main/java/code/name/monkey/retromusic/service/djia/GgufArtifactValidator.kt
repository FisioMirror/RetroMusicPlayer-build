package code.name.monkey.retromusic.service.djia

import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

enum class GgufValidationIssue {
    NONE,
    MISSING,
    SIZE_MISMATCH,
    INVALID_HEADER,
    CHECKSUM_MISMATCH
}

data class GgufValidationResult(
    val issue: GgufValidationIssue
) {
    val valid: Boolean get() = issue == GgufValidationIssue.NONE
}

object GgufArtifactValidator {
    fun validate(file: File, expectedSize: Long, expectedSha256: String): GgufValidationResult {
        if (!file.isFile) return GgufValidationResult(GgufValidationIssue.MISSING)
        if (file.length() != expectedSize) {
            return GgufValidationResult(GgufValidationIssue.SIZE_MISMATCH)
        }
        if (!hasGgufHeader(file)) {
            return GgufValidationResult(GgufValidationIssue.INVALID_HEADER)
        }
        val actualSha256 = sha256(file)
        if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
            return GgufValidationResult(GgufValidationIssue.CHECKSUM_MISMATCH)
        }
        return GgufValidationResult(GgufValidationIssue.NONE)
    }

    private fun hasGgufHeader(file: File): Boolean {
        if (file.length() < MAGIC_SIZE) return false
        val header = ByteArray(MAGIC_SIZE)
        return try {
            FileInputStream(file).use { input ->
                if (input.read(header) != MAGIC_SIZE) return false
            }
            String(header, Charsets.US_ASCII) == "GGUF"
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

    private const val MAGIC_SIZE = 4
    private const val BUFFER_SIZE = 64 * 1024
}
