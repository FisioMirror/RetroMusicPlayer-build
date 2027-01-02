package code.name.monkey.retromusic.service.staging

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistDraftTest {

    @Test
    fun parserLeeListasNumeradasYConservaElOrden() {
        val draft = PlaylistDraftParser.parse(
            """
            1. Artista - Canción (Official Video)
            2. Otra Artista – Segunda Canción
            Solo título
            """.trimIndent(),
            "Mi lista"
        )

        assertEquals("Mi lista", draft.name)
        assertEquals(3, draft.tracks.size)
        assertEquals(listOf(1, 2, 3), draft.tracks.map { it.position })
        assertEquals("Canción", draft.tracks[0].title)
        assertEquals("Artista", draft.tracks[0].artist)
        assertEquals("Segunda Canción", draft.tracks[1].title)
        assertEquals("Solo título", draft.tracks[2].title)
        assertEquals("", draft.tracks[2].artist)
        assertTrue(draft.errors.isEmpty())
    }

    @Test
    fun parserLeeCsvConEncabezadoComasInternasYDuracion() {
        val draft = PlaylistDraftParser.parse(
            """
            artist_name,title,album_name,duration
            "Artista, Feat.", "Canción, Live", "Álbum", "03:20"
            """.trimIndent()
        )

        val track = draft.tracks.single()
        assertEquals("Artista, Feat.", track.artist)
        assertEquals("Canción, Live", track.title)
        assertEquals("Álbum", track.album)
        assertEquals(200, track.durationSeconds ?: -1)
        assertTrue(draft.errors.isEmpty())
    }

    @Test
    fun parserNoConfundePuntoYComaDeTextoLibreConCsv() {
        val draft = PlaylistDraftParser.parse("Artista - Canción; Live")

        val track = draft.tracks.single()
        assertEquals("Artista", track.artist)
        assertEquals("Canción; Live", track.title)
    }

    @Test
    fun parserLeeJsonYConservaIdentificadorDeProveedor() {
        val draft = PlaylistDraftParser.parse(
            """
            {"name":"JSON","tracks":[{"artist":"A","title":"T","durationSeconds":180,"id":"yt-1","provider":"youtube"}]}
            """.trimIndent()
        )

        val track = draft.tracks.single()
        assertEquals("JSON", draft.name)
        assertEquals("yt-1", track.providerId)
        assertEquals("youtube", track.provider)
        assertEquals(180, track.durationSeconds ?: -1)
        assertNull(draft.editTrack(1) { it }.tracks.single().providerId)
    }

    @Test
    fun parserReportaJsonInvalidoSinLanzarExcepcion() {
        val draft = PlaylistDraftParser.parse("{no es json")

        assertTrue(draft.tracks.isEmpty())
        assertEquals(1, draft.errors.size)
    }

    @Test
    fun exclusionYCoincidenciaManualConservanElFlujoDeRevision() {
        val original = PlaylistDraftParser.parse("A - Uno")
        val excluded = original.setExcluded(1, true)
        assertEquals(PlaylistDraftStatus.EXCLUDED, excluded.tracks.single().status)

        val restored = excluded.setExcluded(1, false)
        val matched = restored.matchTrack(1, 42L, 96f)
        assertEquals(PlaylistDraftStatus.MATCHED, matched.tracks.single().status)
        assertEquals(42L, matched.tracks.single().matchedSongId ?: -1L)
        assertEquals("library", matched.tracks.single().provider)
    }

    @Test
    fun edicionReiniciaLaRevisionYDiffMuestraCambios() {
        val original = PlaylistDraftParser.parse("A - Uno\nB - Dos")
        val matched = original.copy(
            tracks = original.tracks.mapIndexed { index, track ->
                if (index == 0) track.copy(
                    status = PlaylistDraftStatus.MATCHED,
                    score = 100f,
                    matchedSongId = 7L
                ) else track
            }
        )
        val edited = matched.editTrack(1) { it.copy(title = "Uno editado") }.removeTrack(2)

        assertEquals(PlaylistDraftStatus.PENDING, edited.tracks[0].status)
        assertNull(edited.tracks[0].matchedSongId)
        val diff = matched.diff(edited)
        assertEquals(listOf(1, 2), diff.map { it.position })
        assertEquals("Uno", diff[0].before?.title)
        assertEquals("Uno editado", diff[0].after?.title)
        assertNull(diff[1].after)

        val added = original.addTrack(PlaylistDraftTrack(position = 99, title = "Tres"))
        assertEquals(3, added.tracks.last().position)
        val addition = original.diff(added).single()
        assertEquals(3, addition.position)
        assertNull(addition.before)
        assertEquals("Tres", addition.after?.title)
    }
}
