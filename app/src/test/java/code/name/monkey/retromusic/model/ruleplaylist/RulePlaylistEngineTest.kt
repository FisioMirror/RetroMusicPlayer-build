/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.model.ruleplaylist

import android.app.Application
import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** G4 — filtros, orden, límite y serialización JSON de las listas por reglas. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class RulePlaylistEngineTest {

    private fun song(
        id: Long,
        title: String,
        artist: String,
        album: String = "Álbum",
        year: Int = 2000,
        duration: Long = 180_000L,
        albumArtist: String? = null,
        composer: String? = null,
        dateModified: Long = 0L
    ) = Song(
        id = id,
        title = title,
        trackNumber = 1,
        year = year,
        duration = duration,
        data = "/music/$id.mp3",
        dateModified = dateModified,
        albumId = 1L,
        albumName = album,
        artistId = 1L,
        artistName = artist,
        composer = composer,
        albumArtist = albumArtist
    )

    private val library = listOf(
        song(1, "Bohemian Rhapsody", "Queen", "A Night at the Opera", 1975, 355_000L),
        song(2, "Dancing Queen", "ABBA", "Arrival", 1976, 231_000L),
        song(3, "Under Pressure", "Queen", "Hot Space", 1982, 248_000L, dateModified = 300L),
        song(4, "Mamma Mia", "ABBA", "ABBA", 1975, 213_000L, composer = "Benny Andersson", dateModified = 100L),
        song(5, "Instrumental", "Varios", "Sin año", 0, 60_000L, dateModified = 200L)
    )

    @Test
    fun textoBuscaEnTituloArtistaAlbumYCompositor() {
        val rule = RulePlaylist(name = "Test", text = "queen")
        assertEquals(setOf(1L, 2L, 3L), RulePlaylistEngine.evaluate(library, rule).map { it.id }.toSet())
        val byAlbum = RulePlaylist(name = "Test", text = "arrival")
        assertEquals(listOf(2L), RulePlaylistEngine.evaluate(library, byAlbum).map { it.id })
        val byComposer = RulePlaylist(name = "Test", text = "andersson")
        assertEquals(listOf(4L), RulePlaylistEngine.evaluate(library, byComposer).map { it.id })
    }

    @Test
    fun filtrosDeArtistaAlbumAnioYDuracionSeCombinanConY() {
        val rule = RulePlaylist(
            name = "Test",
            artist = "ABBA",
            yearMin = 1975,
            yearMax = 1975,
            durationMinSec = 200,
            durationMaxSec = 220
        )
        assertEquals(listOf(4L), RulePlaylistEngine.evaluate(library, rule).map { it.id })

        // Año desconocido (0) no pasa un filtro de año.
        val withYear = RulePlaylist(name = "Test", yearMin = 1900)
        assertTrue(RulePlaylistEngine.evaluate(library, withYear).none { it.id == 5L })
    }

    @Test
    fun ordenamientoYTopeFuncionan() {
        val byTitle = RulePlaylist(name = "Test", sort = RuleSort.TITLE_ASC)
        assertEquals(
            listOf("Bohemian Rhapsody", "Dancing Queen", "Instrumental", "Mamma Mia", "Under Pressure"),
            RulePlaylistEngine.evaluate(library, byTitle).map { it.title }
        )
        val byYearDesc = RulePlaylist(name = "Test", sort = RuleSort.YEAR_NEWEST)
        assertEquals(3L, RulePlaylistEngine.evaluate(library, byYearDesc).first().id)
        val shortFirst = RulePlaylist(name = "Test", sort = RuleSort.DURATION_ASC)
        assertEquals(5L, RulePlaylistEngine.evaluate(library, shortFirst).first().id)
        val limited = RulePlaylist(name = "Test", sort = RuleSort.TITLE_ASC, limit = 2)
        assertEquals(2, RulePlaylistEngine.evaluate(library, limited).size)
    }

    @Test
    fun serializacionJsonConservaReglaYDescartaInvalida() {
        val rule = RulePlaylist(
            id = -1001L,
            name = "Clásicos",
            text = "queen",
            artist = "Queen",
            album = "Opera",
            yearMin = 1970,
            yearMax = 1990,
            durationMinSec = 120,
            durationMaxSec = 400,
            sort = RuleSort.YEAR_NEWEST,
            limit = 25
        )
        val json = RulePlaylist.listToJson(listOf(rule, RulePlaylist(name = "  ")))
        val restored = RulePlaylist.listFromJson(json)
        assertEquals(listOf(rule), restored)
        assertEquals(emptyList<RulePlaylist>(), RulePlaylist.listFromJson("no es json"))
        assertEquals(emptyList<RulePlaylist>(), RulePlaylist.listFromJson(null))
    }
}
