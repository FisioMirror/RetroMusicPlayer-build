/*
 * Copyright (c) 2020 Hemanth Savarla.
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
 */
package code.name.monkey.retromusic.service

import android.media.MediaMetadataRetriever
import code.name.monkey.retromusic.db.DjAudioFeaturesDao
import code.name.monkey.retromusic.db.PlayEventDao
import code.name.monkey.retromusic.db.PlayEventEntity
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.ScrobbleDispatcher
import code.name.monkey.retromusic.service.djia.MoodConfidence
import code.name.monkey.retromusic.service.djia.TasteLearningSink
import code.name.monkey.retromusic.service.vault.isVaultContent
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * Registra un [PlayEventEntity] por reproducción significativa.
 *
 * D1/J2 (Room v30):
 * - La pausa **no** cierra el evento: suma una pausa ([PlayEventEntity.pauseCount]) y deja un
 *   checkpoint persistido (`ended_at = 0` mientras siga abierto) para no perder la escucha si el
 *   proceso muere. Al reanudar se sigue contando sobre el mismo evento.
 * - `ms_played` sale de [PlayClock] (tiempo real en reproducción), así un salto registra lo
 *   escuchado de verdad en lugar de 0.
 * - [PlayEventEntity.origin] se toma de [PlaybackOriginTag] o del PoC de YouTube.
 * - `in_vault`/`source` siguen viniendo de [PlaybackOrigin], nunca del path.
 *
 * Todas las operaciones se serializan con un [Mutex] porque `MusicService` las lanza en
 * corrutinas de IO independientes.
 */
class PlayEventRecorder(
    private val dao: PlayEventDao,
    private val origin: PlaybackOrigin,
    /**
     * E2/E3/E4 — destino del push de scrobbling. Es opcional a propósito: si el
     * scrobbler no está disponible (o el usuario nunca cargó sus claves), la
     * grabación de estadísticas sigue funcionando igual.
     */
    private val scrobbleDispatcher: ScrobbleDispatcher? = null,
    /** D3 — features locales (BPM/energía/loudness) para refinar el mood. Opcional. */
    private val audioFeaturesDao: DjAudioFeaturesDao? = null,
    /** N8 — aprendizaje local por saltos/repite. Opcional (sin sink no aprende). */
    private val tasteSink: TasteLearningSink? = null,
    private val clockSource: () -> Long = { System.currentTimeMillis() }
) {
    /** Origen de reproducción actual (mutable para cambiar entre cola normal y baúl). */
    @Volatile
    var currentOrigin: PlaybackOrigin = origin

    private val mutex = Mutex()
    private val clock = PlayClock()

    /** Último evento abierto (pista sonando o pausada) o null si no hay evento activo. */
    @Volatile
    private var current: PlayEventEntity? = null

    /** Abre el evento de una pista; si había otro abierto, lo cierra como salteado. */
    suspend fun trackStarted(song: Song, playing: Boolean = true) {
        val tags = resolveTags(song)
        val genre = tags.first
        val lyrics = tags.second
        // D3 — señales de audio locales ya calculadas (si existen) para refinar el mood.
        val audioSignals = try {
            audioFeaturesDao?.getForSong(song.id)?.let { MoodConfidence.AudioSignals.fromFeature(it) }
        } catch (e: Exception) {
            null
        }
        val mood = MoodConfidence.analyze(song.title, genre, lyrics, audioSignals)
        var closed: PlayEventEntity? = null
        mutex.withLock {
            val now = clockSource()
            closed = closeCurrentLocked(now, completed = false, skipped = true, progressMs = -1L)
            val source = currentOrigin.currentSource
            val inVault = currentOrigin.isCurrentInVault
            current = PlayEventEntity(
                songId = song.id,
                title = song.title,
                artist = song.artistName,
                album = song.albumName,
                // D2/D3: el género alimenta «Top géneros» y el mapeo género→emoción.
                genre = genre,
                startedAt = now,
                durationMs = song.duration,
                source = source,
                inVault = inVault,
                origin = PlayOriginResolver.resolve(PlaybackOriginTag.queueOrigin, song.data),
                mood = mood.mood.name.lowercase(),
                moodConfidence = mood.confidence
            )
            clock.start(now, playing)
        }
        closed?.let { finished ->
            notifyScrobbler(finished)
            // N8: repetir la misma pista (volver a empezarla) es una señal positiva.
            notifyTasteLearning(finished, repeated = finished.songId == song.id)
        }
        // E2/E3: «sonando ahora» solo si de verdad arrancó a sonar (dedupe en el dispatcher).
        if (playing) current?.let { scrobbleDispatcher?.onNowPlaying(it) }
    }

    /**
     * Lee género (vía [MediaMetadataRetriever]) y letra embebida (vía jaudiotagger, frame USLT/LYRICS)
     * del archivo. Devuelve pares vacíos si el archivo no tiene tags, no es legible o el formato no
     * los expone: nunca rompe el registro. `MediaMetadataRetriever` no expone la letra (no existe
     * `METADATA_KEY_LYRICS` en el SDK), por eso la letra se lee con jaudiotagger como en el resto de
     * la app.
     */
    private fun resolveTags(song: Song): Pair<String, String> {
        val path = song.data
        if (path.isBlank()) return "" to ""
        val genre = try {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(path)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE)
                    ?.trim()
                    .orEmpty()
            } finally {
                retriever.release()
            }
        } catch (e: Exception) {
            ""
        }
        // Regla 9: lectura pura. `tag` (no `tagOrCreateDefault`) no crea ni modifica nada.
        val lyrics = runCatching {
            AudioFileIO.read(File(path))
                .tag
                ?.getFirst(FieldKey.LYRICS)
                ?.trim()
                .orEmpty()
        }.getOrDefault("")
        return genre to lyrics
    }

    /**
     * Pausa voluntaria: suma una pausa y persiste un checkpoint. El evento sigue abierto;
     * [trackResumed] retoma el conteo. [progressMs] es la posición, solo como respaldo.
     */
    suspend fun trackPaused(progressMs: Long) {
        mutex.withLock {
            val event = current ?: return
            val now = clockSource()
            if (!clock.pause(now)) return // ya estaba pausado: no contar dos veces
            val played = playedMs(now, progressMs)
            current = persistLocked(
                event.copy(
                    msPlayed = played,
                    pauseCount = event.pauseCount + 1
                )
            )
        }
    }

    /** Reanudación tras pausa (o primer play de una pista abierta sin reproducir). */
    suspend fun trackResumed() {
        val event = mutex.withLock {
            val event = current ?: return
            clock.resume(clockSource())
            event
        }
        // Primer play de una pista restaurada pausada: «sonando ahora» (el dispatcher deduplica).
        scrobbleDispatcher?.onNowPlaying(event)
    }

    /**
     * E2/E3 — el reproductor informó el estado de favorito de [song]. El dispatcher decide si
     * fue un cambio real y si corresponde sincronizarlo (opt-in, nunca el baúl).
     */
    fun onFavoriteState(song: Song, loved: Boolean) {
        if (song.id < 0) return
        scrobbleDispatcher?.onFavoriteChanged(
            songId = song.id,
            title = song.title,
            artist = song.artistName,
            loved = loved,
            inVault = song.isVaultContent() || currentOrigin.isCurrentInVault
        )
    }

    /** Cierra el evento actual como completado (fin natural de pista). */
    suspend fun trackCompleted(progressMs: Long) {
        var closed: PlayEventEntity? = null
        mutex.withLock {
            closed = closeCurrentLocked(clockSource(), completed = true, skipped = false, progressMs = progressMs)
        }
        // E2/E3/E4 — push al scrobbler. El propio dispatcher filtra el baúl
        // (ScrobbleRepository.shouldScrobble) y degrada solo si no hay red ni claves.
        closed?.let {
            notifyScrobbler(it)
            notifyTasteLearning(it, repeated = false)
        }
    }

    /** Devuelve true si hay un evento abierto (pista sonando o pausada). */
    fun hasCurrent(): Boolean = current != null

    private suspend fun closeCurrentLocked(
        now: Long,
        completed: Boolean,
        skipped: Boolean,
        progressMs: Long
    ): PlayEventEntity? {
        val event = current ?: return null
        clock.pause(now)
        val played = playedMs(now, progressMs)
        val finished = if (completed) {
            val duration = event.durationMs.coerceAtLeast(0L)
            val reallyCompleted = PlayEventRules.isCompleted(played, duration)
            event.copy(
                endedAt = now,
                msPlayed = played,
                durationMs = if (duration > 0) duration else played,
                completed = reallyCompleted,
                skipped = false
            )
        } else {
            event.copy(
                endedAt = now,
                msPlayed = played,
                completed = false,
                skipped = skipped
            )
        }
        current = null
        return persistLocked(finished)
    }

    private fun playedMs(now: Long, progressMs: Long): Long {
        val real = clock.elapsed(now)
        return if (real > 0L) real else progressMs.coerceAtLeast(0L)
    }

    private suspend fun persistLocked(event: PlayEventEntity): PlayEventEntity =
        if (event.id == 0L) {
            event.copy(id = dao.insert(event))
        } else {
            dao.update(event)
            event
        }

    private suspend fun notifyScrobbler(event: PlayEventEntity) {
        scrobbleDispatcher?.onTrackFinished(event)
    }

    private suspend fun notifyTasteLearning(event: PlayEventEntity, repeated: Boolean) {
        val sink = tasteSink ?: return
        try {
            sink.onPlaybackClosed(event, repeated)
        } catch (e: Exception) {
            // El aprendizaje nunca debe interferir con la reproducción.
        }
    }

    companion object {
        const val SOURCE_QUEUE = PlayEventEntity.SOURCE_QUEUE
        const val SOURCE_VAULT = PlayEventEntity.SOURCE_VAULT
    }
}

/** Reglas puras de cierre de evento (testeables). */
object PlayEventRules {
    /**
     * Fin natural de pista: completada si se escuchó ≥ 90 % o ≥ 30 s (misma regla que antes
     * de v30, para no cambiar la tasa de completadas histórica).
     */
    fun isCompleted(playedMs: Long, durationMs: Long): Boolean =
        playedMs >= 30_000L || (durationMs > 0 && playedMs >= (durationMs * 0.9).toLong())
}
