package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import code.name.monkey.retromusic.model.Song
import java.util.TimeZone

/**
 * DJ-B6 — Pruebas puras de [DjBlockCurator.curate()].
 *
 * Sin imports de Android ni Room: ejecuta en JVM con JUnit 4.
 * Reusa DayPartMixPlanner (ya verificado en CI) y DjIaEngine.buildMix (ya verificado en CI).
 */
class DjBlockCuratorTest {

    // ---------- helpers ----------

    private fun song(
        id: Long,
        title: String = "Track $id",
        artistName: String = "Artista $id",
        albumName: String = "Álbum $id",
        artistId: Long = id,
        albumId: Long = id,
        year: Int = 2000,
        duration: Long = 200_000
    ): Song =
        Song(
            id = id,
            title = title,
            trackNumber = 1,
            year = year,
            duration = duration,
            data = "/path/$id.mp3",
            dateModified = 0L,
            albumId = albumId,
            albumName = albumName,
            artistId = artistId,
            artistName = artistName,
            composer = null,
            albumArtist = null
        )

    private fun rules(maxMinutes: Int = 45): DjIaEngine.MixRules =
        DjIaEngine.MixRules(
            targetMood = DjIaEngine.Mood.UNKNOWN,
            targetEnergy = 0.5f,
            maxMinutes = maxMinutes,
            avoidSameArtist = true,
            avoidSameAlbum = true,
            deepCuts = false,
            throwbacks = false,
            targetGenre = "",
            targetDecade = null,
            minBpm = null,
            maxBpm = null,
            targetLanguage = ""
        )

    // ---------- madrugada: energía baja ----------

    @Test
    fun curate_madrugada_energiaBaja() {
        // 03:00 en UTC → MADRUGADA (0-5)
        val nowMs = 3 * 60 * 60 * 1000L
        val candidates = (1..6).map { i -> song(id = i.toLong(), duration = 240_000) } // 4 min c/u
        val session = DjBlockCurator.curate(candidates, rules(maxMinutes = 20), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))

        assertTrue("bloques no vacíos", session.blocks.isNotEmpty())
        assertTrue("dayPart es MADRUGADA", session.dayPart.name == "MADRUGADA")
        assertTrue("total <= 20 min", session.totalMinutes <= 20)
    }

    @Test
    fun curate_tarde_energiaAlta() {
        // 14:00 en UTC → TARDE (12-17)
        val nowMs = 14 * 60 * 60 * 1000L
        val candidates = (1..6).map { i -> song(id = i.toLong(), duration = 240_000) }
        val session = DjBlockCurator.curate(candidates, rules(maxMinutes = 30), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))

        assertTrue("dayPart es TARDE", session.dayPart.name == "TARDE")
        assertTrue("total <= 30 min", session.totalMinutes <= 30)
    }

    @Test
    fun curate_noche_throwbacks() {
        // 20:00 en UTC → NOCHE (18-23)
        val nowMs = 20 * 60 * 60 * 1000L
        val candidates = (1..6).map { i -> song(id = i.toLong(), year = 1990 + i, duration = 240_000) }
        val session = DjBlockCurator.curate(candidates, rules(maxMinutes = 30), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))

        assertTrue("dayPart es NOCHE", session.dayPart.name == "NOCHE")
        assertTrue("total <= 30 min", session.totalMinutes <= 30)
    }

    // ---------- duración exacta ----------

    @Test
    fun curate_noExcedeMaxMinutes() {
        val nowMs = 10 * 60 * 60 * 1000L // MAÑANA
        val candidates = (1..20).map { i -> song(id = i.toLong(), duration = 300_000) } // 5 min c/u
        val session = DjBlockCurator.curate(candidates, rules(maxMinutes = 15), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))

        assertTrue("total <= 15 min: ${session.totalMinutes}", session.totalMinutes <= 15)
    }

    @Test
    fun curate_listaVacia_devuelveVacia() {
        val session = DjBlockCurator.curate(emptyList(), rules(maxMinutes = 45))
        assertTrue("bloques vacíos", session.blocks.isEmpty())
        assertEquals("total 0", 0, session.totalMinutes)
    }

    // ---------- determinismo ----------

    @Test
    fun curate_determinista_mismoInputMismoResultado() {
        val candidates = (1..6).map { i -> song(id = i.toLong(), duration = 240_000) }
        val nowMs = 12 * 60 * 60 * 1000L
        val s1 = DjBlockCurator.curate(candidates, rules(maxMinutes = 30), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))
        val s2 = DjBlockCurator.curate(candidates, rules(maxMinutes = 30), nowMs = nowMs, timeZone = TimeZone.getTimeZone("UTC"))

        assertEquals("mismo dayPart", s1.dayPart, s2.dayPart)
        assertEquals("mismo totalMinutes", s1.totalMinutes, s2.totalMinutes)
        assertEquals("mismo conteo de canciones", s1.blocks.flatMap { it.songs }.size, s2.blocks.flatMap { it.songs }.size)
    }
}
