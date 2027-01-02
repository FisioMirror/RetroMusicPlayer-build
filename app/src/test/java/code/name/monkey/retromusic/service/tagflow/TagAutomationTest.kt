package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.service.djia.AiMetadataSuggestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.jaudiotagger.tag.FieldKey

class TagAutomationTest {

    @Test
    fun bestCandidateRespetaUmbralYDesempata() {
        val low = track(score = 80f, title = "Baja", mbid = "low")
        val first = track(score = 95f, title = "Alpha", mbid = "b")
        val second = track(score = 95f, title = "Beta", mbid = "a")

        assertEquals(first, TagAutomationPlanner.bestCandidate(listOf(low, second, first), 85f))
        assertNull(TagAutomationPlanner.bestCandidate(listOf(low), 85f))
    }

    @Test
    fun proposalSoloIncluyeCamposQueCambian() {
        val current = mapOf(
            FieldKey.TITLE to "Viejo",
            FieldKey.ARTIST to "Artista actual"
        )
        val proposal = TagAutomationPlanner.proposal(
            songId = 1L,
            path = "/music/uno.mp3",
            songTitle = "Viejo",
            songArtist = "Artista actual",
            currentFields = current,
            candidates = listOf(
                track(
                    score = 98f,
                    title = "Nuevo",
                    artist = "Artista actual",
                    album = "Álbum",
                    year = 2024
                )
            ),
            threshold = 85f
        )

        assertEquals("Nuevo", proposal?.fields?.get(FieldKey.TITLE))
        assertEquals("Álbum", proposal?.fields?.get(FieldKey.ALBUM))
        assertEquals("2024", proposal?.fields?.get(FieldKey.YEAR))
        assertTrue(proposal?.fields?.containsKey(FieldKey.ARTIST) == false)
    }

    @Test
    fun proposalNoGeneraCambiosVacios() {
        val current = mapOf(
            FieldKey.TITLE to "Mismo",
            FieldKey.ARTIST to "Artista"
        )
        val proposal = TagAutomationPlanner.proposal(
            songId = 2L,
            path = "/music/dos.mp3",
            songTitle = "Mismo",
            songArtist = "Artista",
            currentFields = current,
            candidates = listOf(track(score = 100f, title = "Mismo")),
            threshold = 85f
        )

        assertNull(proposal)
    }

    @Test
    fun fieldsForIgnoraValoresEnBlanco() {
        val fields = TagAutomationPlanner.fieldsFor(
            track(score = 90f, title = " ", artist = null, album = "Álbum", genre = "")
        )

        assertEquals(setOf(FieldKey.ALBUM), fields.keys)
    }

    @Test
    fun aiProposalRequiereRevisionYConservaFuente() {
        val proposal = TagAutomationPlanner.aiProposal(
            songId = 7L,
            path = "/music/ia.mp3",
            songTitle = "Archivo",
            songArtist = "Desconocido",
            currentFields = mapOf(FieldKey.TITLE to "Archivo"),
            suggestion = AiMetadataSuggestion(
                title = "Título propuesto",
                artist = "Artista propuesto",
                album = "Álbum propuesto",
                year = 2024,
                genre = "Christian"
            )
        )

        assertEquals("NVIDIA AI", proposal?.track?.source)
        assertEquals("Título propuesto", proposal?.fields?.get(FieldKey.TITLE))
        assertEquals("Christian", proposal?.fields?.get(FieldKey.GENRE))
    }

    @Test
    fun aiProposalNoGeneraCambiosSiLaSuggestionCoincide() {
        val proposal = TagAutomationPlanner.aiProposal(
            songId = 8L,
            path = "/music/ia.mp3",
            songTitle = "Mismo",
            songArtist = "Artista",
            currentFields = mapOf(
                FieldKey.TITLE to "Mismo",
                FieldKey.ARTIST to "Artista"
            ),
            suggestion = AiMetadataSuggestion(
                title = "Mismo",
                artist = "Artista",
                album = null,
                year = null,
                genre = null
            )
        )

        assertNull(proposal)
    }

    private fun track(
        score: Float,
        title: String,
        artist: String? = "Artista",
        album: String? = null,
        genre: String? = null,
        year: Int? = null,
        mbid: String = title
    ) = IdentifiedTrack(
        acoustId = "acoustid",
        mbid = mbid,
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        year = year,
        score = score,
        durationSeconds = 180
    )
}
