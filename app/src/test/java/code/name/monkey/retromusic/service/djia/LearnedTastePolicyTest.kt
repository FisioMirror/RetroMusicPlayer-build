/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.db.PlayEventEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnedTastePolicyTest {

    private fun event(
        artist: String = "Daft Punk",
        genre: String = "",
        inVault: Boolean = false,
        skipped: Boolean = false,
        completed: Boolean = false,
        msPlayed: Long = 0L,
        durationMs: Long = 200_000L
    ) = PlayEventEntity(
        songId = 1L,
        title = "One More Time",
        artist = artist,
        genre = genre,
        album = "Discovery",
        startedAt = 1_000L,
        endedAt = 2_000L,
        msPlayed = msPlayed,
        durationMs = durationMs,
        completed = completed,
        skipped = skipped,
        inVault = inVault
    )

    @Test
    fun saltoTempranoRestaYCompletarSuma() {
        assertEquals(
            LearnedTastePolicy.SKIP_DELTA,
            LearnedTastePolicy.deltaFor(
                skipped = true,
                completed = false,
                repeated = false,
                msPlayed = 30_000L,
                durationMs = 200_000L
            ),
            0.0001f
        )
        assertEquals(
            LearnedTastePolicy.COMPLETE_DELTA,
            LearnedTastePolicy.deltaFor(
                skipped = false,
                completed = true,
                repeated = false,
                msPlayed = 200_000L,
                durationMs = 200_000L
            ),
            0.0001f
        )
    }

    @Test
    fun saltoTardioNoPenaliza() {
        val delta = LearnedTastePolicy.deltaFor(
            skipped = true,
            completed = false,
            repeated = false,
            msPlayed = 150_000L,
            durationMs = 200_000L
        )
        assertEquals(0f, delta, 0.0001f)
    }

    @Test
    fun repetirSumaAunqueElCorteAnteriorHayaSidoTemprano() {
        val delta = LearnedTastePolicy.deltaFor(
            skipped = true,
            completed = false,
            repeated = true,
            msPlayed = 5_000L,
            durationMs = 200_000L
        )
        assertEquals(LearnedTastePolicy.REPEAT_DELTA, delta, 0.0001f)
    }

    @Test
    fun repetirYCompletarSeAcumulaDentroDelTope() {
        val delta = LearnedTastePolicy.deltaFor(
            skipped = false,
            completed = true,
            repeated = true,
            msPlayed = 200_000L,
            durationMs = 200_000L
        )
        assertEquals(LearnedTastePolicy.REPEAT_DELTA + LearnedTastePolicy.COMPLETE_DELTA, delta, 0.0001f)
        assertEquals(LearnedTastePolicy.MAX_EVENT_DELTA, delta, 0.0001f)
    }

    @Test
    fun isEarlySkipComparaContraLaMitadDeLaDuracion() {
        assertTrue(LearnedTastePolicy.isEarlySkip(99_999L, 200_000L))
        assertFalse(LearnedTastePolicy.isEarlySkip(100_000L, 200_000L))
        assertTrue("sin duración cuenta como temprano", LearnedTastePolicy.isEarlySkip(10_000L, 0L))
    }

    @Test
    fun applyIgnoraElBaulYArtistasVacios() {
        val current = mapOf(
            "otro" to LearnedWeight("otro", "Otro", 0.2f, 1L)
        )
        val vaultResult = LearnedTastePolicy.apply(
            current = current,
            event = event(inVault = true, genre = "Electronic", completed = true, msPlayed = 200_000L),
            nowMs = 50L
        )
        assertSame(current, vaultResult)

        val blankResult = LearnedTastePolicy.apply(
            current = current,
            event = event(artist = "   ", completed = true, msPlayed = 200_000L),
            nowMs = 50L
        )
        assertSame(current, blankResult)
    }

    @Test
    fun applyAcumulaSobreElPesoExistenteYNormalizaLaClave() {
        val initial = LearnedTasteWeights.adjust(emptyMap(), "Daft Punk", "Daft Punk", 0.1f, nowMs = 10L)
        val afterComplete = LearnedTastePolicy.apply(
            current = initial,
            event = event(completed = true, msPlayed = 200_000L),
            nowMs = 20L
        )
        assertEquals(0.15f, afterComplete["daft punk"]!!.weight, 0.0001f)
        assertEquals(20L, afterComplete["daft punk"]!!.updatedAtMs)

        val afterSkip = LearnedTastePolicy.apply(
            current = afterComplete,
            event = event(skipped = true, msPlayed = 10_000L, durationMs = 200_000L),
            nowMs = 30L
        )
        assertEquals(0.07f, afterSkip["daft punk"]!!.weight, 0.0001f)
    }

    @Test
    fun applyAprendeArtistaYGeneroSinMezclarClaves() {
        val result = LearnedTastePolicy.apply(
            current = emptyMap(),
            event = event(artist = "Daft Punk", genre = "Electronic", completed = true, msPlayed = 200_000L),
            nowMs = 20L
        )

        assertEquals(0.05f, result["daft punk"]!!.weight, 0.0001f)
        assertEquals(0.05f, result[LearnedTasteWeights.genreKey("Electronic")]!!.weight, 0.0001f)
        assertEquals(2, result.size)
    }

    @Test
    fun applySinDeltaDevuelveElMismoMapa() {
        val current = mapOf("daft punk" to LearnedWeight("daft punk", "Daft Punk", 0.2f, 1L))
        val result = LearnedTastePolicy.apply(
            current = current,
            event = event(skipped = true, msPlayed = 180_000L, durationMs = 200_000L),
            nowMs = 99L
        )
        assertSame(current, result)
    }
}
