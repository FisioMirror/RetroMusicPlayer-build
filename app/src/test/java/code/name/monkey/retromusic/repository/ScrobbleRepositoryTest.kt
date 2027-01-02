/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */
package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.db.PlayEventEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** I3 — reglas de elegibilidad de scrobbling (duración mínima y privacidad del baúl). */
class ScrobbleRepositoryTest {

    private val repository = ScrobbleRepository()

    private fun event(
        msPlayed: Long,
        durationMs: Long,
        inVault: Boolean = false
    ) = PlayEventEntity(
        songId = 7L,
        title = "Canción",
        artist = "Artista",
        album = "Álbum",
        startedAt = 1_700_000_000_000L,
        msPlayed = msPlayed,
        durationMs = durationMs,
        inVault = inVault
    )

    @Test
    fun shouldScrobble_mitadDeLaEscuchaDevuelveTrue() = runBlocking {
        assertTrue(repository.shouldScrobble(event(60_000, 120_000), optInVault = false))
        assertTrue(repository.shouldScrobble(event(180_000, 180_000), optInVault = false))
    }

    @Test
    fun shouldScrobble_menosDe30sYMenosDeMitadDevuelveFalse() = runBlocking {
        assertFalse(repository.shouldScrobble(event(10_000, 180_000), optInVault = false))
        assertFalse(repository.shouldScrobble(event(29_999, 180_000), optInVault = false))
        assertFalse(repository.shouldScrobble(event(0, 240_000), optInVault = false))
    }

    @Test
    fun shouldScrobble_reglaLaxaDe30sOBase() = runBlocking {
        // Con 30 s exactos ya califica aunque sea menos de la mitad.
        assertTrue(repository.shouldScrobble(event(30_000, 300_000), optInVault = false))
        // Pista corta: 20 s de 30 s es más de la mitad → califica.
        assertTrue(repository.shouldScrobble(event(20_000, 30_000), optInVault = false))
        // Menos de 30 s y menos de la mitad de una pista corta → no.
        assertFalse(repository.shouldScrobble(event(10_000, 30_000), optInVault = false))
    }

    @Test
    fun shouldScrobble_eventosDelBaulNuncaSalenSinOptIn() = runBlocking {
        val vault = event(180_000, 180_000, inVault = true)
        assertFalse(repository.shouldScrobble(vault, optInVault = false))
        assertTrue(repository.shouldScrobble(vault, optInVault = true))
        // El opt-in no hace scrobblear una pista del baúl demasiado corta.
        assertFalse(repository.shouldScrobble(event(5_000, 180_000, inVault = true), optInVault = true))
    }

    @Test
    fun shouldScrobble_duracionDesconocidaCeroNoRompe() = runBlocking {
        assertFalse(repository.shouldScrobble(event(0, 0), optInVault = false))
        assertTrue(repository.shouldScrobble(event(30_000, 0), optInVault = false))
    }

    @Test
    fun shouldScrobble_saltoExigeMitadOCuatroMinutos() = runBlocking {
        val salto = { ms: Long, dur: Long -> event(ms, dur).copy(skipped = true) }
        // Saltada a los 31 s de una pista de 5 min: ya no se scrobblea (D1/J2).
        assertFalse(repository.shouldScrobble(salto(31_000, 300_000), optInVault = false))
        // Saltada pasando la mitad: sí.
        assertTrue(repository.shouldScrobble(salto(151_000, 300_000), optInVault = false))
        // Pista larga (20 min): alcanza con 4 min.
        assertTrue(repository.shouldScrobble(salto(240_000, 1_200_000), optInVault = false))
        assertFalse(repository.shouldScrobble(salto(200_000, 1_200_000), optInVault = false))
    }
}
