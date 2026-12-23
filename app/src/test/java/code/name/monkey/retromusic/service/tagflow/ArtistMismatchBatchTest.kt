package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.repository.hasHighConfidenceArtistMismatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistMismatchBatchTest {

    private fun song(
        id: Long,
        title: String = "Track",
        artistName: String = "Artist",
        data: String = "/path/$id.mp3"
    ): Song = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = 2020,
        duration = 60_000L,
        data = data,
        dateModified = 0L,
        albumId = id,
        albumName = "Album",
        artistId = id,
        artistName = artistName,
        composer = null,
        albumArtist = null
    )

    private fun identified(
        title: String = "Track",
        artist: String = "Sugerido",
        score: Float = 90f
    ): IdentifiedTrack = IdentifiedTrack(
        acoustId = null,
        mbid = null,
        title = title,
        artist = artist,
        album = null,
        genre = null,
        year = null,
        score = score,
        durationSeconds = 180
    )

    private fun pairs(vararg items: Pair<Song, IdentifiedTrack>): List<Pair<Song, IdentifiedTrack>> =
        items.toList()

    // ------------------------------------------------------------------
    // Detección
    // ------------------------------------------------------------------

    @Test
    fun mismatchDetectadoConDatosCorrectos() {
        val s = song(1, "Canción", "Artista viejo")
        val t = identified(title = "Cancion", artist = "Artista nuevo", score = 90f)

        val resultado = collect(pairs(s to t))

        assertNotNull(resultado)
        assertEquals(1, resultado.size)
        val m = resultado[0]
        assertEquals(1L, m.songId)
        assertEquals("/path/1.mp3", m.path)
        assertEquals("Canción", m.title)
        assertEquals("Artista viejo", m.currentArtist)
        assertEquals("Artista nuevo", m.suggestedArtist)
        assertEquals(90f, m.score, 0.001f)
    }

    @Test
    fun scoreMenorA85EsIgnorado() {
        val s = song(1, "Canción", "Artista viejo")
        val t = identified(title = "Cancion", artist = "Artista nuevo", score = 84f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    @Test
    fun tituloDistintoEsIgnorado() {
        val s = song(1, "Canción", "Artista viejo")
        val t = identified(title = "Otra canción", artist = "Artista nuevo", score = 90f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    @Test
    fun artistaIgualNormalizadoEsIgnorado() {
        // Mismo artista con acento y mayúscula distintas -> no es discrepancia.
        val s = song(1, "Canción", "Beyoncé")
        val t = identified(title = "Cancion", artist = "BEYONCE", score = 90f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    @Test
    fun artistaYaListadoComoFeatEsIgnorado() {
        val s = song(1, "Canción", "Artista viejo feat. Artista nuevo")
        val t = identified(title = "Cancion", artist = "Artista nuevo", score = 90f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    @Test
    fun cancionSinArtistaActualEsIgnorada() {
        val s = song(1, "Canción", "")
        val t = identified(title = "Cancion", artist = "Artista nuevo", score = 90f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    @Test
    fun cancionSinTituloEsIgnorada() {
        val s = song(1, "", "Artista viejo")
        val t = identified(title = "", artist = "Artista nuevo", score = 90f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    // ------------------------------------------------------------------
    // Orden determinista: score desc, luego songId asc
    // ------------------------------------------------------------------

    @Test
    fun ordenScoreDescendenteLuegoSongIdAscendente() {
        val baja = song(5, "Baja", "Artista viejo")
        val altaA = song(2, "Alta A", "Artista viejo")
        val altaB = song(1, "Alta B", "Artista viejo")
        val media = song(3, "Media", "Artista viejo")

        val resultado = collect(
            pairs(
                baja to identified(title = "baja", artist = "Nuevo", score = 86f),
                altaA to identified(title = "alta a", artist = "Nuevo", score = 90f),
                altaB to identified(title = "alta b", artist = "Nuevo", score = 90f),
                media to identified(title = "media", artist = "Nuevo", score = 87f)
            )
        )

        assertEquals(4, resultado.size)
        // Todos los scores deben ser >= 85 (umbral de hasHighConfidenceArtistMismatch).
        // Orden: score 90 (songId 1 antes que 2 por desempate), luego 87 (songId 3), luego 86 (songId 5).
        assertEquals(1L, resultado[0].songId)
        assertEquals(90f, resultado[0].score, 0.001f)
        assertEquals(2L, resultado[1].songId)
        assertEquals(90f, resultado[1].score, 0.001f)
        assertEquals(3L, resultado[2].songId)
        assertEquals(87f, resultado[2].score, 0.001f)
        assertEquals(5L, resultado[3].songId)
        assertEquals(86f, resultado[3].score, 0.001f)
    }

    // ------------------------------------------------------------------
    // Casos vacíos
    // ------------------------------------------------------------------

    @Test
    fun listaVaciaDevuelveListaVacia() {
        assertTrue(collect(emptyList()).isEmpty())
    }

    @Test
    fun paresSinCoincidenciasDevuelvenListaVacia() {
        val s = song(1, "Canción", "Artista igual")
        val t = identified(title = "Cancion", artist = "Artista igual", score = 95f)

        assertTrue(collect(pairs(s to t)).isEmpty())
    }

    // hasHighConfidenceArtistMismatch es accesible desde este módulo (internal).
    @Test
    fun helperInternoEsAccesible() {
        assertTrue(
            hasHighConfidenceArtistMismatch(
                currentTitle = "Canción",
                currentArtist = "Artista viejo",
                identified = identified(title = "Cancion", artist = "Artista nuevo", score = 90f)
            )
        )
    }
}
