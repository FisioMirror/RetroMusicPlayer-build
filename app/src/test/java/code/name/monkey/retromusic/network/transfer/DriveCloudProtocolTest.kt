package code.name.monkey.retromusic.network.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveCloudProtocolTest {
    @Test
    fun `drive uses the minimal file scope`() {
        val url = GoogleOAuthProtocol.authorizationUrl(
            clientId = "client",
            state = "state",
            challenge = "challenge",
            scope = DriveCloudProtocol.SCOPE
        )
        assertTrue(url.contains("drive.file"))
        assertFalse(url.contains("youtube"))
    }

    @Test
    fun `upload names never contain local paths`() {
        assertEquals("song.mp3", DriveCloudProtocol.uploadName("/music/artist/song.mp3"))
        assertEquals("song.mp3", DriveCloudProtocol.uploadName("C:\\music\\song.mp3"))
    }

    @Test
    fun `drive file list preserves id name size and hash`() {
        val files = DriveCloudProtocol.parseFiles(
            "{\"files\":[{\"id\":\"file-id\",\"name\":\"song.mp3\",\"size\":\"12\",\"appProperties\":{\"retromusic_sha256\":\"abc\"}}]}"
        )
        assertEquals(1, files.size)
        assertEquals("file-id", files.first().id)
        assertEquals("song.mp3", files.first().name)
        assertEquals(12L, files.first().sizeBytes)
        assertEquals("abc", files.first().sha256)
    }

    @Test
    fun `upload metadata contains hash and public folder only`() {
        val metadata = DriveCloudProtocol.uploadMetadata(
            DriveCloudProtocol.UploadItem("song.mp3", 12L, "a".repeat(64)),
            "folder-id"
        )
        assertTrue(metadata.contains("folder-id"))
        assertTrue(metadata.contains("retromusic_sha256"))
        assertFalse(metadata.contains("/music/"))
    }
}
