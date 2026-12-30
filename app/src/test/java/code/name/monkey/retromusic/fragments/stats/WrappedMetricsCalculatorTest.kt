/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import code.name.monkey.retromusic.repository.PlayEventRow
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WrappedMetricsCalculatorTest {

    private val utc = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(utc).apply {
            set(year, month, day, hour, minute, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    private fun event(
        id: Long,
        artist: String,
        title: String,
        album: String = "Álbum",
        startedAt: Long,
        msPlayed: Long = 180_000L,
        completed: Boolean = true,
        skipped: Boolean = false
    ) = PlayEventRow(
        songId = id,
        title = title,
        artist = artist,
        album = album,
        genre = "rock",
        startedAt = startedAt,
        msPlayed = msPlayed,
        completed = completed,
        skipped = skipped,
        inVault = false,
        source = "queue"
    )

    @Test
    fun minutosPorDiaYEstrechasSeCalculanConDiasConsecutivos() {
        val jan10 = at(2026, Calendar.JANUARY, 10, 8)
        val jan11 = at(2026, Calendar.JANUARY, 11, 9)
        val jan12 = at(2026, Calendar.JANUARY, 12, 10)
        val jan14 = at(2026, Calendar.JANUARY, 14, 11)
        val events = listOf(
            event(1, "A", "Uno", startedAt = jan10, msPlayed = 120_000L),
            event(2, "B", "Dos", startedAt = jan11, msPlayed = 60_000L),
            event(3, "C", "Tres", startedAt = jan12, msPlayed = 240_000L),
            event(4, "D", "Cuatro", startedAt = jan14, msPlayed = 360_000L)
        )
        val now = at(2026, Calendar.JANUARY, 14, 23)

        val result = WrappedMetricsCalculator.calculate(events, nowMs = now, timeZone = utc)

        assertEquals(4, result.minutesByDay.size)
        assertEquals(2L, result.minutesByDay[0].minutes)
        assertEquals(1L, result.minutesByDay[1].minutes)
        assertEquals(6L, result.minutesByDay[3].minutes)
        assertEquals(WrappedMetricsCalculator.Streak(currentDays = 1, longestDays = 3), result.streak)
        assertEquals(at(2026, Calendar.JANUARY, 14, 0), result.topDay?.dayStartMs)
        assertEquals(6L, result.topDay?.minutes)
    }

    @Test
    fun rachaActualCuentaAyerPeroSeCortaSiHayUnDiaSinEscucha() {
        val today = at(2026, Calendar.MARCH, 15, 12)
        val yesterday = WrappedMetricsCalculator.previousDayStart(
            WrappedMetricsCalculator.dayStart(today, utc), utc
        )
        val antesDeAyer = WrappedMetricsCalculator.previousDayStart(yesterday, utc)

        val conAyer = WrappedMetricsCalculator.computeStreak(
            listOf(antesDeAyer, yesterday), today, utc
        )
        assertEquals(2, conAyer.currentDays)
        assertEquals(2, conAyer.longestDays)

        val sinAyerNiHoy = WrappedMetricsCalculator.computeStreak(
            listOf(antesDeAyer), today, utc
        )
        assertEquals(0, sinAyerNiHoy.currentDays)
        assertEquals(1, sinAyerNiHoy.longestDays)
        assertEquals(0, WrappedMetricsCalculator.computeStreak(emptyList(), today, utc).currentDays)
    }

    @Test
    fun heatmapAgrupaPorHoraYDiaDeSemana() {
        // 2026-01-10 es sábado (7), 2026-01-11 es domingo (1) en Calendar.
        val events = listOf(
            event(1, "A", "Uno", startedAt = at(2026, Calendar.JANUARY, 10, 21)),
            event(2, "A", "Dos", startedAt = at(2026, Calendar.JANUARY, 10, 21)),
            event(3, "B", "Tres", startedAt = at(2026, Calendar.JANUARY, 11, 7))
        )
        val result = WrappedMetricsCalculator.calculate(
            events,
            nowMs = at(2026, Calendar.JANUARY, 11, 23),
            timeZone = utc
        )

        assertEquals(2, result.heatmap.size)
        val sabado21 = result.heatmap.first { it.dayOfWeek == Calendar.SATURDAY && it.hour == 21 }
        assertEquals(2, sabado21.plays)
        assertEquals(21, result.topHour)
        assertEquals(Calendar.SATURDAY, result.topDayOfWeek)
    }

    @Test
    fun novedadesExcluyenArtistasCancionesYAlbumesYaEscuchadosAntes() {
        val prior = listOf(
            event(1, "Viejo", "Clásico", album = "Antiguo", startedAt = at(2025, Calendar.DECEMBER, 1, 10))
        )
        val events = listOf(
            event(1, "Viejo", "Clásico", album = "Antiguo", startedAt = at(2026, Calendar.JANUARY, 1, 10)),
            event(2, "Nuevo", "Reciente", album = "Nuevo Álbum", startedAt = at(2026, Calendar.JANUARY, 2, 10)),
            event(3, "Viejo", "Otra", album = "Antiguo", startedAt = at(2026, Calendar.JANUARY, 3, 10))
        )

        val result = WrappedMetricsCalculator.calculate(
            events,
            priorEvents = prior,
            nowMs = at(2026, Calendar.JANUARY, 3, 23),
            timeZone = utc
        )

        assertEquals(listOf("Nuevo"), result.discoveries.artists)
        assertEquals(listOf("Reciente — Nuevo", "Otra — Viejo"), result.discoveries.songs)
        assertEquals(listOf("Nuevo Álbum — Nuevo"), result.discoveries.albums)
    }

    @Test
    fun albumesNotablesSoloIncluyenLosQueSuperanUmbralDePistasEscuchadas() {
        val events = listOf(
            event(10, "Artista", "T1", album = "Completo", startedAt = at(2026, Calendar.FEBRUARY, 1, 10)),
            event(11, "Artista", "T2", album = "Completo", startedAt = at(2026, Calendar.FEBRUARY, 1, 11)),
            event(12, "Artista", "T3", album = "Completo", startedAt = at(2026, Calendar.FEBRUARY, 1, 12)),
            event(13, "Artista", "T4", album = "Completo", startedAt = at(2026, Calendar.FEBRUARY, 1, 13)),
            event(20, "Otro", "P1", album = "Parcial", startedAt = at(2026, Calendar.FEBRUARY, 2, 10)),
            event(21, "Otro", "P2", album = "Parcial", startedAt = at(2026, Calendar.FEBRUARY, 2, 11)),
            event(22, "Otro", "P3", album = "Parcial", startedAt = at(2026, Calendar.FEBRUARY, 2, 12)),
            event(23, "Otro", "P4", album = "Parcial", startedAt = at(2026, Calendar.FEBRUARY, 2, 13)),
            event(24, "Otro", "P5", album = "Parcial", startedAt = at(2026, Calendar.FEBRUARY, 2, 14))
        )
        // Reproducción repetida de la misma pista no cuenta dos veces para el umbral.
        val repeated = events + event(10, "Artista", "T1", album = "Completo", startedAt = at(2026, Calendar.FEBRUARY, 3, 10))
        val totals = mapOf(
            WrappedMetricsCalculator.albumKey("Artista", "Completo") to 5,
            WrappedMetricsCalculator.albumKey("Otro", "Parcial") to 8,
            WrappedMetricsCalculator.albumKey("Nadie", "Sin Escuchar") to 4
        )

        val result = WrappedMetricsCalculator.calculate(
            repeated,
            albumTotalTracks = totals,
            nowMs = at(2026, Calendar.FEBRUARY, 3, 23),
            timeZone = utc
        )

        assertEquals(1, result.notableAlbums.size)
        val album = result.notableAlbums.single()
        assertEquals("Completo", album.album)
        assertEquals(4, album.playedTracks)
        assertEquals(5, album.totalTracks)
        assertEquals(0.8f, album.ratio, 0.001f)
    }

    @Test
    fun sinEventosDevuelveResultadosVacios() {
        val result = WrappedMetricsCalculator.calculate(emptyList(), nowMs = 1_000L, timeZone = utc)
        assertTrue(result.minutesByDay.isEmpty())
        assertTrue(result.heatmap.isEmpty())
        assertTrue(result.notableAlbums.isEmpty())
        assertTrue(result.discoveries.artists.isEmpty())
        assertEquals(0, result.streak.currentDays)
        assertEquals(0, result.streak.longestDays)
        assertNull(result.topHour)
        assertNull(result.topDayOfWeek)
        assertNull(result.topDay)
    }
}
