package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.network.OnlineTrackCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Test

class PreviewPickerTest {

    private fun candidate(
        previewUrl: String? = null,
        source: String = "Deezer"
    ): OnlineTrackCandidate =
        OnlineTrackCandidate(
            title = "Track",
            artist = "Artist",
            album = "Album",
            year = 2020,
            genre = null,
            durationSeconds = 200,
            coverUrl = null,
            source = source,
            previewUrl = previewUrl
        )

    // ------------------------------------------------------------------
    // pickPreview
    // ------------------------------------------------------------------

    @Test
    fun listaVaciaDevuelveNull() {
        assertNull(pickPreview(emptyList()))
    }

    @Test
    fun ningunoConPreviewDevuelveNull() {
        val candidatos = listOf(
            candidate(null),
            candidate(null),
            candidate("")
        )
        assertNull(pickPreview(candidatos))
    }

    @Test
    fun eligeElPrimeroConPreviewEnOrden() {
        val candidatos = listOf(
            candidate(null, source = "iTunes"),
            candidate("https://preview.deezer.com/track-one.mp3", source = "Deezer"),
            candidate("https://preview.itunes.com/track-two.mp3", source = "iTunes")
        )
        assertEquals(
            "https://preview.deezer.com/track-one.mp3",
            pickPreview(candidatos)
        )
    }

    @Test
    fun salteaBlancosYEligeElPrimeroValido() {
        val candidatos = listOf(
            candidate("   ", source = "iTunes"),
            candidate(null, source = "Deezer"),
            candidate("https://preview.deezer.com/valido.mp3", source = "Deezer")
        )
        assertEquals(
            "https://preview.deezer.com/valido.mp3",
            pickPreview(candidatos)
        )
    }

    @Test
    fun normalizaTrimDeLaUrl() {
        assertEquals(
            "https://preview.deezer.com/t.mp3",
            normalizePreviewUrl("  https://preview.deezer.com/t.mp3  ")
        )
    }

    @Test
    fun rechazaFtpYTextoLibre() {
        assertNull(normalizePreviewUrl("ftp://preview.deezer.com/t.mp3"))
        assertNull(normalizePreviewUrl("texto libre sin esquema"))
        assertNull(normalizePreviewUrl("deezer.com/t.mp3"))
    }

    @Test
    fun aceptaHttpYHttps() {
        assertNotNull(normalizePreviewUrl("http://preview.deezer.com/t.mp3"))
        assertNotNull(normalizePreviewUrl("https://preview.itunes.com/t.mp3"))
    }

    @Test
    fun esquemaCaseInsensitive() {
        assertNotNull(normalizePreviewUrl("HTTPS://preview.deezer.com/t.mp3"))
        assertNotNull(normalizePreviewUrl("Http://preview.itunes.com/t.mp3"))
    }

    @Test
    fun mezclaDeezerItunesRespetaOrdenDeLista() {
        // iTunes va primero en la lista: aunque Deezer tenga preview, gana el primero válido.
        val itunesPrimero = listOf(
            candidate("https://preview.itunes.com/primero.mp3", source = "iTunes"),
            candidate("https://preview.deezer.com/segundo.mp3", source = "Deezer")
        )
        assertEquals(
            "https://preview.itunes.com/primero.mp3",
            pickPreview(itunesPrimero)
        )

        // Deezer va primero: gana Deezer.
        val deezerPrimero = listOf(
            candidate(null, source = "iTunes"),
            candidate("https://preview.deezer.com/primero.mp3", source = "Deezer"),
            candidate("https://preview.itunes.com/segundo.mp3", source = "iTunes")
        )
        assertEquals(
            "https://preview.deezer.com/primero.mp3",
            pickPreview(deezerPrimero)
        )
    }

    // ------------------------------------------------------------------
    // normalizePreviewUrl casos borde
    // ------------------------------------------------------------------

    @Test
    fun nuloYVacioDevuelvenNull() {
        assertNull(normalizePreviewUrl(null))
        assertNull(normalizePreviewUrl(""))
        assertNull(normalizePreviewUrl("   "))
    }
}
