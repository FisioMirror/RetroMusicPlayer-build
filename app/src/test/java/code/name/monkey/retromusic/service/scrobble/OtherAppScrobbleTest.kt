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
package code.name.monkey.retromusic.service.scrobble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** E1 — reglas puras y acumulador de tiempo para scrobble de otras apps. */
class OtherAppScrobbleTest {

    @Test
    fun paquetePropioYBloqueadosSeRechazan() {
        assertFalse(OtherAppScrobblePolicy.isPackageAllowed("com.rms.app", "com.rms.app", emptySet()))
        assertFalse(
            OtherAppScrobblePolicy.isPackageAllowed(
                "com.spotify.music",
                "com.rms.app",
                setOf("com.spotify.music")
            )
        )
        assertTrue(OtherAppScrobblePolicy.isPackageAllowed("com.spotify.music", "com.rms.app", emptySet()))
        assertFalse(OtherAppScrobblePolicy.isPackageAllowed("", "com.rms.app", emptySet()))
    }

    @Test
    fun reglaDeDuracionCoincideConScrobbleLocal() {
        // Regla del repo (ScrobbleRepository): excluye <30 s salvo que ya sea mitad de una pista
        // muy corta; 99 s de una pista de 200 s ya califica.
        assertFalse(OtherAppScrobblePolicy.qualifies(20_000L, 200_000L, skipped = false))
        assertTrue(OtherAppScrobblePolicy.qualifies(99_000L, 200_000L, skipped = false))
        // Pista muy corta (20 s) escuchada a la mitad: 10 s.
        assertTrue(OtherAppScrobblePolicy.qualifies(10_000L, 20_000L, skipped = false))
        assertFalse(OtherAppScrobblePolicy.qualifies(9_000L, 20_000L, skipped = false))
        // Pista de 10 min: si se salta alcanza con 4 min, no con 3.
        assertFalse(OtherAppScrobblePolicy.qualifies(180_000L, 600_000L, skipped = true))
        assertTrue(OtherAppScrobblePolicy.qualifies(240_000L, 600_000L, skipped = true))
        // Duración desconocida: exige el mínimo de 30 s.
        assertFalse(OtherAppScrobblePolicy.qualifies(29_999L, 0L, skipped = false))
        assertTrue(OtherAppScrobblePolicy.qualifies(30_000L, 0L, skipped = false))
    }

    @Test
    fun songIdSinteticoEsNegativoDeterministaYDistintoPorPista() {
        val a = OtherAppScrobblePolicy.syntheticSongId("com.spotify.music", "Song", "Artist")
        val b = OtherAppScrobblePolicy.syntheticSongId("com.spotify.music", "  song ", "ARTIST")
        val c = OtherAppScrobblePolicy.syntheticSongId("com.spotify.music", "Other", "Artist")
        val d = OtherAppScrobblePolicy.syntheticSongId("com.google.android.youtube.music", "Song", "Artist")
        assertTrue(a < 0L)
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertNotEquals(a, d)
    }

    @Test
    fun acumulaTiempoSoloMientrasReproduce() {
        val tracker = OtherAppTrackState("com.spotify.music")
        tracker.updateMetadata(1000L, "Tema", "Artista", "Álbum", 180_000L)
        tracker.updatePlayback(1000L, isPlaying = true)
        tracker.updatePlaybackState(31_000L, isPlaying = false, completed = false)
        val paused = tracker.current(60_000L)!!
        assertEquals(30_000L, paused.playedMs)
        assertFalse(paused.enqueued)
        // Sigue pausado: el reloj no corre.
        assertEquals(30_000L, tracker.current(90_000L)!!.playedMs)
    }

    @Test
    fun cambioDePistaFinalizaLaAnteriorYArrancaLaNueva() {
        val tracker = OtherAppTrackState("com.spotify.music")
        tracker.updateMetadata(0L, "Uno", "A", "Disco", 100_000L)
        tracker.updatePlayback(0L, true)
        val previous = tracker.updateMetadata(60_000L, "Dos", "B", "Disco 2", 120_000L)
        assertNotNull(previous)
        assertEquals("Uno", previous!!.title)
        assertEquals(60_000L, previous.playedMs)
        assertTrue(tracker.hasTrack)
        assertEquals("Dos", tracker.current(60_000L)!!.title)
        assertEquals(0L, tracker.current(60_000L)!!.playedMs)
        assertEquals(10_000L, tracker.current(70_000L)!!.playedMs)
        // Metadato incompleto no pisa la pista actual.
        assertNull(tracker.updateMetadata(70_000L, null, "B", null, 0L))
        assertEquals("Dos", tracker.current(70_000L)!!.title)
    }

    @Test
    fun stopFinalizaYDevuelveLaPista() {
        val tracker = OtherAppTrackState("com.spotify.music")
        tracker.updateMetadata(0L, "Tema", "Artista", "", 240_000L)
        tracker.updatePlayback(0L, true)
        val finished = tracker.updatePlaybackState(130_000L, isPlaying = false, completed = true)
        assertNotNull(finished)
        assertEquals(130_000L, finished!!.playedMs)
        assertFalse(tracker.hasTrack)
        assertNull(tracker.finish(200_000L))
    }
}
