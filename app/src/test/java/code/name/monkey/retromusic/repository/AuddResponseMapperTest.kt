package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.network.AuddResponse
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuddResponseMapperTest {

    @Test
    fun mapsAuddResultAndProviderMetadata() {
        val response = response(
            """
            {
              "status": "success",
              "result": {
                "title": "Canción",
                "artist": "Artista",
                "album": "Álbum",
                "release_date": "2024-05-01",
                "confidence": 0.93,
                "musicbrainz": {"id": "mbid-1"},
                "apple_music": {
                  "primaryGenreName": "Pop",
                  "durationInMillis": 183000,
                  "artworkUrl100": "https://img.example/100.jpg",
                  "previewUrl": "https://audio.example/preview.m4a"
                }
              }
            }
            """.trimIndent()
        )

        val track = AuddResponseMapper.toTrack(response)!!
        assertEquals("Canción", track.title)
        assertEquals("Artista", track.artist)
        assertEquals("Álbum", track.album)
        assertEquals(2024, track.year)
        assertEquals("Pop", track.genre)
        assertEquals("mbid-1", track.mbid)
        assertEquals(183, track.durationSeconds)
        assertEquals(93f, track.score, 0.001f)
        assertEquals("https://img.example/100.jpg", track.coverUrl)
        assertEquals("https://audio.example/preview.m4a", track.previewUrl)
        assertEquals("AudD", track.source)
    }

    @Test
    fun mapsNestedAppleAndMusicBrainzFields() {
        val response = response(
            """
            {
              "status": "success",
              "result": {
                "apple_music": {
                  "name": "Título alterno",
                  "artistName": "Artista alterno",
                  "albumName": "Álbum alterno",
                  "releaseDate": "2020",
                  "artwork": {"url": "https://img.example/art.jpg"}
                },
                "musicbrainz": {
                  "artist_credit": [{"name": "A"}, {"name": "B"}],
                  "genres": [{"name": "Rock"}]
                }
              }
            }
            """.trimIndent()
        )

        val track = AuddResponseMapper.toTrack(response)!!
        assertEquals("Título alterno", track.title)
        assertEquals("Artista alterno", track.artist)
        assertEquals("Álbum alterno", track.album)
        assertEquals(2020, track.year)
        assertEquals("Rock", track.genre)
        assertEquals("https://img.example/art.jpg", track.coverUrl)
    }

    @Test
    fun readsErrorsWithoutTreatingThemAsMatches() {
        val objectError = response("{\"status\":\"error\",\"error\":{\"message\":\"bad token\"}}")
        val primitiveError = response("{\"status\":\"error\",\"error\":\"quota\"}")
        val noMatch = response("{\"status\":\"success\",\"result\":null}")

        assertEquals("bad token", AuddResponseMapper.errorMessage(objectError))
        assertEquals("quota", AuddResponseMapper.errorMessage(primitiveError))
        assertNull(AuddResponseMapper.toTrack(noMatch))
        assertNull(AuddResponseMapper.errorMessage(noMatch))
    }

    @Test
    fun rejectsEmptyResults() {
        val empty = response("{\"status\":\"success\",\"result\":{}}")
        assertNull(AuddResponseMapper.toTrack(empty))
        assertTrue(AuddResponseMapper.errorMessage(empty) == null)
    }

    private fun response(json: String): AuddResponse {
        val root = JsonParser.parseString(json).asJsonObject
        return AuddResponse(
            status = root.get("status")?.asString,
            result = root.get("result"),
            error = root.get("error")
        )
    }
}
