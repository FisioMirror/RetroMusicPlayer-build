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

import android.app.Application
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.db.GenreAggRow
import code.name.monkey.retromusic.db.PlayEventDao
import code.name.monkey.retromusic.db.PlayEventEntity
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.TasteLearningSink
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** D1/J2 — la pausa no corta el evento, los saltos registran lo escuchado y se guarda el origen. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlayEventRecorderTest {

    private var now = 1_000_000L
    private val dao = MemoryDao()

    private fun recorder(origin: PlaybackOrigin = DefaultPlaybackOrigin) =
        PlayEventRecorder(dao, origin, null) { now }

    private fun song(id: Long, duration: Long = 200_000L, data: String = "") = Song(
        id, "T$id", 1, 2020, duration, data, 0L, 1L, "Álbum", 1L, "Artista", null, null
    )

    @After
    fun tearDown() = PlaybackOriginTag.reset()

    @Test
    fun pausaYReanudacionSonUnSoloEvento() = runBlocking {
        val r = recorder()
        r.trackStarted(song(1))
        now += 40_000L
        r.trackPaused(40_000L)
        assertEquals("checkpoint al pausar", 1, dao.rows.size)
        assertEquals(0L, dao.rows.values.first().endedAt)
        now += 300_000L // tiempo en pausa: no cuenta
        r.trackResumed()
        now += 150_000L
        r.trackCompleted(190_000L)
        assertEquals(1, dao.rows.size)
        val e = dao.rows.values.first()
        assertEquals(190_000L, e.msPlayed)
        assertEquals(1, e.pauseCount)
        assertTrue(e.completed)
        assertTrue(e.endedAt > 0L)
    }

    @Test
    fun saltoRegistraLoEscuchadoYNoElOrigenDeLaSiguiente() = runBlocking {
        PlaybackOriginTag.mark(PlayEventEntity.ORIGIN_PLAYLIST, now)
        PlaybackOriginTag.onQueueOpened(now)
        val r = recorder()
        r.trackStarted(song(1))
        now += 25_000L
        r.currentOrigin = VaultPlaybackOrigin()
        r.trackStarted(song(2))
        val first = dao.rows.values.first { it.songId == 1L }
        assertTrue(first.skipped)
        assertEquals(25_000L, first.msPlayed)
        assertEquals(PlayEventEntity.ORIGIN_PLAYLIST, first.origin)
        assertEquals(PlayEventEntity.SOURCE_QUEUE, first.source)
        assertFalse(first.inVault)
    }

    @Test
    fun pausarDosVecesNoDuplicaPausas() = runBlocking {
        val r = recorder()
        r.trackStarted(song(1))
        now += 10_000L
        r.trackPaused(10_000L)
        r.trackPaused(10_000L)
        assertEquals(1, dao.rows.values.first().pauseCount)
    }

    @Test
    fun archivoComunSinMarcaQuedaManual() = runBlocking {
        val r = recorder()
        r.trackStarted(song(3, data = ""))
        now += 1_000L
        r.trackCompleted(1_000L)
        assertEquals(PlayEventEntity.ORIGIN_MANUAL, dao.rows.values.first().origin)
    }

    @Test
    fun repetirAvisaAlSinkConRepeatYCompletarSinRepeat() = runBlocking {
        val events = mutableListOf<Pair<PlayEventEntity, Boolean>>()
        val sink = TasteLearningSink { event, repeated -> events += event to repeated }
        val r = PlayEventRecorder(dao, DefaultPlaybackOrigin, null, null, sink) { now }

        r.trackStarted(song(1))
        now += 5_000L
        r.trackStarted(song(1)) // cierra la anterior como salteada y marca repeat
        assertEquals(1, events.size)
        assertTrue(events[0].second)
        assertTrue(events[0].first.skipped)

        now += 200_000L
        r.trackCompleted(200_000L)
        assertEquals(2, events.size)
        assertFalse(events[1].second)
        assertTrue(events[1].first.completed)
        assertEquals(200_000L, events[1].first.msPlayed)
    }

    @Test
    fun unSinkQueFallaNoRompeElRegistro() = runBlocking {
        val failing = TasteLearningSink { _, _ -> throw IllegalStateException("boom") }
        val r = PlayEventRecorder(dao, DefaultPlaybackOrigin, null, null, failing) { now }

        r.trackStarted(song(1))
        now += 40_000L
        r.trackCompleted(40_000L)

        assertEquals(1, dao.rows.size)
        assertTrue(dao.rows.values.first().completed)
    }

    @Test
    fun lasFeaturesDeAudioRefinanElMoodSinTexto() = runBlocking {
        val features = MemoryFeaturesDao(
            DjAudioFeaturesEntity(songId = 7L, bpm = 150, energy = 0.95f, loudness = -4f)
        )
        val r = PlayEventRecorder(dao, DefaultPlaybackOrigin, null, features, null) { now }

        r.trackStarted(song(7, data = ""))
        r.trackPaused(0L) // la pausa persiste el checkpoint que se quiere inspeccionar

        val event = dao.rows.values.first()
        assertEquals("energetic", event.mood)
        assertEquals(0.74f, event.moodConfidence, 0.001f)
    }

    private class MemoryFeaturesDao(
        private val feature: DjAudioFeaturesEntity?
    ) : DjAudioFeaturesDao {
        override suspend fun upsert(feature: DjAudioFeaturesEntity) {}
        override suspend fun upsertAll(features: List<DjAudioFeaturesEntity>) {}
        override suspend fun getForSong(songId: Long): DjAudioFeaturesEntity? =
            feature?.takeIf { it.songId == songId }
        override suspend fun getAll(): List<DjAudioFeaturesEntity> = listOfNotNull(feature)
        override fun observeAllByEnergy(): Flow<List<DjAudioFeaturesEntity>> =
            flowOf(listOfNotNull(feature))
        override suspend fun byEnergyRange(minEnergy: Float, maxEnergy: Float): List<DjAudioFeaturesEntity> =
            emptyList()
        override suspend fun byMood(mood: String): List<DjAudioFeaturesEntity> = emptyList()
        override suspend fun count(): Int = if (feature != null) 1 else 0
        override suspend fun clear() {}
    }

    private class MemoryDao : PlayEventDao {
        val rows = linkedMapOf<Long, PlayEventEntity>()
        private var next = 1L
        override suspend fun insert(event: PlayEventEntity): Long {
            val id = next++
            rows[id] = event.copy(id = id)
            return id
        }
        override suspend fun update(event: PlayEventEntity) { rows[event.id] = event }
        override suspend fun getEvents(from: Long, to: Long, includeVault: Boolean) = rows.values.toList()
        override fun observeEvents(from: Long, to: Long, includeVault: Boolean): Flow<List<PlayEventEntity>> =
            flowOf(rows.values.toList())
        override suspend fun countEvents(from: Long, to: Long, includeVault: Boolean) = rows.size
        override suspend fun genreAggregate(from: Long, to: Long, includeVault: Boolean) = emptyList<GenreAggRow>()
        override suspend fun firstEventAt(): Long? = null
        override suspend fun clearAll() = rows.clear()
    }
}
