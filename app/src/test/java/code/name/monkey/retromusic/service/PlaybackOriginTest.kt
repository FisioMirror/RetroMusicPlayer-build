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
package code.name.monkey.retromusic.service

import code.name.monkey.retromusic.db.PlayEventEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** D1/J2 — origen explícito y reloj de escucha real. */
class PlaybackOriginTest {

    @After
    fun tearDown() = PlaybackOriginTag.reset()

    @Test
    fun marcaRecienteSeConsume() {
        assertEquals(
            PlayEventEntity.ORIGIN_PLAYLIST,
            PlayOriginResolver.consume(PlayEventEntity.ORIGIN_PLAYLIST, 1_000L, 2_000L)
        )
    }

    @Test
    fun marcaViejaODesconocidaQuedaManual() {
        val viejo = 1_000L + PlayOriginResolver.FRESH_MS + 1
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, PlayOriginResolver.consume("dj", 1_000L, viejo))
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, PlayOriginResolver.consume("raro", 1_000L, 1_500L))
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, PlayOriginResolver.consume(null, 0L, 10L))
        // Reloj que va para atrás: no se confía en la marca.
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, PlayOriginResolver.consume("dj", 5_000L, 1_000L))
    }

    @Test
    fun tagSeConsumeUnaSolaVez() {
        PlaybackOriginTag.mark(PlayEventEntity.ORIGIN_DJ, now = 100L)
        PlaybackOriginTag.onQueueOpened(now = 200L)
        assertEquals(PlayEventEntity.ORIGIN_DJ, PlaybackOriginTag.queueOrigin)
        // La siguiente cola, sin marca, vuelve a ser manual.
        PlaybackOriginTag.onQueueOpened(now = 300L)
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, PlaybackOriginTag.queueOrigin)
    }

    @Test
    fun archivoDelPocMandaSobreLaCola() {
        assertEquals(
            PlayEventEntity.ORIGIN_POC,
            PlayOriginResolver.resolve(PlayEventEntity.ORIGIN_PLAYLIST, "/storage/emulated/0/Music/youtube_downloads/x.m4a")
        )
        assertEquals(
            PlayEventEntity.ORIGIN_DJ,
            PlayOriginResolver.resolve(PlayEventEntity.ORIGIN_DJ, "/storage/emulated/0/Music/x.mp3")
        )
        assertFalse(PlayOriginResolver.isPocPath(null))
        assertTrue(PlayOriginResolver.isPocPath("C:\\data\\youtube_downloads\\a.opus"))
    }

    @Test
    fun relojSumaSoloTiempoEnReproduccion() {
        val clock = PlayClock()
        clock.start(now = 0L, running = true)
        assertTrue(clock.pause(10_000L))
        assertFalse("pausar dos veces no suma", clock.pause(20_000L))
        assertEquals(10_000L, clock.elapsed(50_000L))
        assertTrue(clock.resume(60_000L))
        assertFalse(clock.resume(61_000L))
        assertEquals(15_000L, clock.elapsed(65_000L))
    }

    @Test
    fun relojArrancaPausadoSiLaPistaNoSuena() {
        val clock = PlayClock()
        clock.start(now = 0L, running = false)
        assertEquals(0L, clock.elapsed(99_000L))
        clock.resume(100_000L)
        assertEquals(5_000L, clock.elapsed(105_000L))
    }

    @Test
    fun reglaDeCompletadaSeMantieneIgualQueAntes() {
        assertTrue(PlayEventRules.isCompleted(30_000L, 600_000L))
        assertTrue(PlayEventRules.isCompleted(18_000L, 20_000L))
        assertFalse(PlayEventRules.isCompleted(10_000L, 200_000L))
        assertFalse(PlayEventRules.isCompleted(10_000L, 0L))
    }
}
