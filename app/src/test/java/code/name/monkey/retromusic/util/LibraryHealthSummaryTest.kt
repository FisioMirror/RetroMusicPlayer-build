package code.name.monkey.retromusic.util

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryHealthSummaryTest {

    @Test
    fun listaVaciaDaTodoEnCero() {
        val summary = summarizeLibrarySongs(emptyList())
        assertEquals(0, summary.totalSongs)
        assertEquals(0, summary.missingYear)
        assertEquals(0, summary.duplicateCount)
        assertEquals(0, summary.dirtyTitleCount)
        assertEquals(0, summary.cleanDuplicateCount)
        assertEquals(0, summary.versionCount)
        assertTrue(summary.dirtyTitleSamples.isEmpty())
        assertTrue(summary.versionSamples.isEmpty())
        assertTrue(summary.duplicateSamples.isEmpty())
    }

    @Test
    fun duplicadosExactosPorTituloYArtista() {
        val songs = listOf(
            song(1, "Cancion", artist = "Artista"),
            song(2, "cancion", artist = "ARTISTA"),
            song(3, "Otra", artist = "Artista"),
        )
        val summary = summarizeLibrarySongs(songs)
        assertEquals(3, summary.totalSongs)
        assertEquals(1, summary.duplicateCount)
        assertEquals(1, summary.cleanDuplicateCount)
        assertEquals(listOf("Cancion — Artista (×2)"), summary.duplicateSamples)
    }

    @Test
    fun tituloSucioCuentaYSeDetectaDuplicadoPorTituloLimpio() {
        val songs = listOf(
            song(1, "Cancion"),
            song(2, "Cancion (Official Video)"),
        )
        val summary = summarizeLibrarySongs(songs)
        assertEquals(2, summary.totalSongs)
        // Los títulos crudos difieren: no son duplicados exactos, pero sí al limpiarlos.
        assertEquals(0, summary.duplicateCount)
        assertEquals(1, summary.cleanDuplicateCount)
        assertEquals(1, summary.dirtyTitleCount)
        assertEquals(listOf("Cancion (Official Video) → Cancion"), summary.dirtyTitleSamples)
        assertTrue(summary.duplicateSamples.isEmpty())
    }

    @Test
    fun versionesSeDetectanPorTituloOAlbum() {
        val songs = listOf(
            song(1, "Tema", album = "Live at Arena"),
            song(2, "Tema (Acoustic)"),
            song(3, "Tema - Remix"),
            song(4, "Tema Instrumental"),
            song(5, "Tema original"),
        )
        val summary = summarizeLibrarySongs(songs)
        assertEquals(4, summary.versionCount)
        assertEquals(4, summary.versionSamples.size)
        assertTrue(summary.versionSamples.any { it == "Tema — Live" })
        assertTrue(summary.versionSamples.any { it == "Tema (Acoustic) — Acoustic" })
        assertTrue(summary.versionSamples.any { it == "Tema - Remix — Remix" })
        assertTrue(summary.versionSamples.any { it == "Tema Instrumental — Instrumental" })
        assertTrue(summary.versionSamples.none { it.startsWith("Tema original") })
    }

    @Test
    fun anioFaltanteCuentaSoloMenorIgualACero() {
        val songs = listOf(
            song(1, "A", year = -1),
            song(2, "B", year = 0),
            song(3, "C", year = 2000),
        )
        val summary = summarizeLibrarySongs(songs)
        assertEquals(2, summary.missingYear)
    }

    @Test
    fun ejemplosSeLimitanADiezPorCategoria() {
        val songs = (0 until 12).map { song(it.toLong(), "Cancion $it (Official Video)") }
        val summary = summarizeLibrarySongs(songs)
        assertEquals(12, summary.dirtyTitleCount)
        assertEquals(10, summary.dirtyTitleSamples.size)
        assertEquals(12, summary.totalSongs)
    }
}

private fun song(
    id: Long,
    title: String,
    artist: String = "Artista",
    album: String = "Album",
    year: Int = 2000,
) = Song(
    id = id,
    title = title,
    trackNumber = 1,
    year = year,
    duration = 180_000L,
    data = "",
    dateModified = 0L,
    albumId = 1L,
    albumName = album,
    artistId = 1L,
    artistName = artist,
    composer = null,
    albumArtist = null,
)
