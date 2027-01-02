package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AiMetadataContractTest {
    private fun song() = Song(
        id = 7L,
        title = "Título",
        trackNumber = 1,
        year = 2024,
        duration = 180_000L,
        data = "/ruta/privada/cancion.mp3",
        dateModified = 0L,
        albumId = 3L,
        albumName = "Álbum",
        artistId = 4L,
        artistName = "Artista",
        composer = null,
        albumArtist = null
    )

    @Test
    fun tagsContainOnlyConfirmedMetadataAndNeverThePath() {
        val tags = AiMetadataContract.currentTags(song(), "Rock").toString()

        assertTrue(tags.contains("Título"))
        assertTrue(tags.contains("Artista"))
        assertTrue(tags.contains("Rock"))
        assertFalse(tags.contains("/ruta/privada"))
        assertFalse(tags.contains("data"))
    }

    @Test
    fun parsesSuggestionAndRejectsEmptyObjects() {
        val suggestion = AiMetadataContract.parseSuggestion(
            "{\"title\":\"Nuevo\",\"artist\":\"Artista\",\"year\":2024}",
            AiProviderId.OPENROUTER
        )

        assertEquals("Nuevo", suggestion.title)
        assertEquals(2024, suggestion.year)
        try {
            AiMetadataContract.parseSuggestion("{}", AiProviderId.GEMINI)
            throw AssertionError("Debe rechazar un objeto sin campos")
        } catch (expected: AiProviderException) {
            assertEquals(AiProviderId.GEMINI, expected.provider)
        }
    }
}
