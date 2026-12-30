/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.repository.IdentifiedTrack
import org.jaudiotagger.tag.FieldKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TagAutoWritePolicyTest {

    @Test
    fun porDefectoEstaDesactivadaYNoEscribe() {
        val decision = decide(settings = TagAutoWriteSettings())

        assertEquals(TagAutoWriteRejection.DISABLED, decision.rejection)
        assertFalse(decision.accepted)
        assertTrue(decision.fields.isEmpty())
    }

    @Test
    fun sanitizaUmbralMinimoYTopePorCorrida() {
        val low = TagAutoWriteSettings(enabled = true, threshold = 10f, maxPerRun = 0).sanitized()
        assertEquals(TagAutoWriteSettings.MIN_THRESHOLD, low.threshold, 0f)
        assertEquals(1, low.maxPerRun)

        val weird = TagAutoWriteSettings(enabled = true, threshold = Float.NaN, maxPerRun = 999).sanitized()
        assertEquals(TagAutoWriteSettings.DEFAULT_THRESHOLD, weird.threshold, 0f)
        assertEquals(TagAutoWriteSettings.MAX_PER_RUN, weird.maxPerRun)

        val high = TagAutoWriteSettings(enabled = true, threshold = 150f).sanitized()
        assertEquals(100f, high.threshold, 0f)
    }

    @Test
    fun rechazaBaul() {
        val decision = decide(isVault = true)

        assertEquals(TagAutoWriteRejection.VAULT, decision.rejection)
    }

    @Test
    fun rechazaArchivoInexistente() {
        val decision = decide(fileAvailable = false)

        assertEquals(TagAutoWriteRejection.FILE_UNAVAILABLE, decision.rejection)
    }

    @Test
    fun nuncaEscribeSugerenciasDeIa() {
        val decision = decide(track = track(source = "NVIDIA AI", score = 100f), score = 100f)

        assertEquals(TagAutoWriteRejection.AI_SOURCE, decision.rejection)
    }

    @Test
    fun exigeUmbralMinimo() {
        val low = decide(score = 89.9f, track = track(score = 89.9f))
        val ok = decide(
            score = 90f,
            track = track(score = 90f),
            current = mapOf(FieldKey.TITLE to "Tema", FieldKey.ARTIST to "Artista")
        )

        assertEquals(TagAutoWriteRejection.LOW_SCORE, low.rejection)
        assertTrue(ok.accepted)
    }

    @Test
    fun umbralMenorAlPisoSeElevaA85() {
        val settings = TagAutoWriteSettings(enabled = true, threshold = 70f)
        val decision = decide(settings = settings, score = 84f, track = track(score = 84f))

        assertEquals(TagAutoWriteRejection.LOW_SCORE, decision.rejection)
    }

    @Test
    fun rechazaDiscrepanciaDeArtistaDeAltaConfianza() {
        val decision = decide(
            score = 95f,
            track = track(score = 95f, title = "Cancion", artist = "Otro Artista"),
            localTitle = "Cancion",
            localArtist = "Artista Original",
            current = mapOf(FieldKey.ALBUM to "Álbum")
        )

        assertEquals(TagAutoWriteRejection.ARTIST_MISMATCH, decision.rejection)
    }

    @Test
    fun soloCompletaCamposVaciosODesconocidos() {
        val current = mapOf(
            FieldKey.TITLE to "Título existente",
            FieldKey.ARTIST to "unknown",
            FieldKey.ALBUM to "<unknown>",
            FieldKey.GENRE to ""
        )
        val decision = decide(
            score = 95f,
            track = track(
                score = 95f,
                title = "Título candidato",
                artist = "Artista candidato",
                album = "Álbum candidato",
                genre = "Rock",
                year = 2024
            ),
            current = current
        )

        assertTrue(decision.accepted)
        assertFalse(decision.fields.containsKey(FieldKey.TITLE))
        assertEquals("Artista candidato", decision.fields[FieldKey.ARTIST])
        assertEquals("Álbum candidato", decision.fields[FieldKey.ALBUM])
        assertEquals("Rock", decision.fields[FieldKey.GENRE])
        assertEquals("2024", decision.fields[FieldKey.YEAR])
    }

    @Test
    fun sinCamposFaltantesNoGeneraEscritura() {
        val current = mapOf(
            FieldKey.TITLE to "Tema",
            FieldKey.ARTIST to "Artista",
            FieldKey.ALBUM to "Álbum",
            FieldKey.GENRE to "Pop",
            FieldKey.YEAR to "2024"
        )
        val decision = decide(
            score = 99f,
            track = track(
                score = 99f,
                title = "Tema",
                artist = "Artista",
                album = "Álbum",
                genre = "Pop",
                year = 2024
            ),
            current = current
        )

        assertEquals(TagAutoWriteRejection.NO_MISSING_FIELDS, decision.rejection)
    }

    @Test
    fun modoCompletoPisaValoresDistintosYRespetaIguales() {
        val settings = TagAutoWriteSettings(enabled = true, fillOnlyMissingFields = false)
        val current = mapOf(
            FieldKey.TITLE to "Título viejo",
            FieldKey.ARTIST to "Artista"
        )
        val decision = decide(
            settings = settings,
            score = 95f,
            track = track(
                score = 95f,
                title = "Título nuevo",
                artist = "Artista",
                album = "Álbum"
            ),
            current = current
        )

        assertTrue(decision.accepted)
        assertEquals("Título nuevo", decision.fields[FieldKey.TITLE])
        assertEquals("Álbum", decision.fields[FieldKey.ALBUM])
        assertFalse(decision.fields.containsKey(FieldKey.ARTIST))
    }

    @Test
    fun candidataSinDatosUtilesSeRechaza() {
        val decision = decide(
            score = 95f,
            track = track(score = 95f, title = " ", artist = null, album = null, genre = null, year = null)
        )

        assertEquals(TagAutoWriteRejection.NO_FIELDS, decision.rejection)
    }

    private fun decide(
        settings: TagAutoWriteSettings = TagAutoWriteSettings(enabled = true),
        track: IdentifiedTrack = track(),
        score: Float = 95f,
        localTitle: String = "Tema",
        localArtist: String = "Artista",
        current: Map<FieldKey, String> = emptyMap(),
        isVault: Boolean = false,
        fileAvailable: Boolean = true
    ): TagAutoWriteDecision = TagAutoWritePolicy.decide(
        settings = settings,
        track = track,
        score = score,
        localTitle = localTitle,
        localArtist = localArtist,
        currentFields = current,
        isVault = isVault,
        fileAvailable = fileAvailable
    )

    private fun track(
        score: Float = 95f,
        title: String? = "Tema",
        artist: String? = "Artista",
        album: String? = "Álbum",
        genre: String? = "Rock",
        year: Int? = 2024,
        source: String = "Deezer"
    ): IdentifiedTrack = IdentifiedTrack(
        acoustId = null,
        mbid = "mbid",
        title = title,
        artist = artist,
        album = album,
        genre = genre,
        year = year,
        score = score,
        durationSeconds = 180,
        source = source
    )
}
