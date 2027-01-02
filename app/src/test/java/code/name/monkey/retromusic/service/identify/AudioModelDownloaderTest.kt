package code.name.monkey.retromusic.service.identify

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.RandomAccessFile
import java.nio.file.Files

class AudioModelDownloaderTest {

    @Test
    fun `valid tflite artifact requires expected size and magic header`() {
        val file = Files.createTempFile("yamnet-valid", ".tflite").toFile()
        try {
            RandomAccessFile(file, "rw").use { output ->
                output.setLength(AudioModelDownloader.EXPECTED_SIZE)
                output.seek(4)
                output.writeBytes("TFL3")
            }

            assertTrue(AudioModelDownloader.isValidModelArtifact(file))
        } finally {
            file.delete()
        }
    }

    @Test
    fun `corrupt header or wrong size is rejected`() {
        val file = Files.createTempFile("yamnet-corrupt", ".tflite").toFile()
        try {
            RandomAccessFile(file, "rw").use { output ->
                output.setLength(AudioModelDownloader.EXPECTED_SIZE)
                output.seek(4)
                output.writeBytes("NOPE")
            }
            assertFalse(AudioModelDownloader.isValidModelArtifact(file))

            RandomAccessFile(file, "rw").use { output ->
                output.setLength(128)
                output.seek(4)
                output.writeBytes("TFL3")
            }
            assertFalse(AudioModelDownloader.isValidModelArtifact(file))
        } finally {
            file.delete()
        }
    }
}
