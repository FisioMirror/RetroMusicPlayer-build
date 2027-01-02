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
package code.name.monkey.retromusic.repository

import android.util.LruCache
import code.name.monkey.retromusic.lyrics.provider.LyricsOrchestrator
import code.name.monkey.retromusic.lyrics.provider.LrclibLyricsProvider
import code.name.monkey.retromusic.lyrics.provider.NetEaseLyricsProvider
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.network.LrclibTrack
import code.name.monkey.retromusic.network.MbRecording
import code.name.monkey.retromusic.network.MbSearchRecord
import code.name.monkey.retromusic.network.MusicBrainzSearchService
import code.name.monkey.retromusic.network.MusicBrainzService
import code.name.monkey.retromusic.network.OnlineTrackCandidate
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.TitleCleaner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs

/** Metadatos online de una pista. `null` en un campo significa «no disponible», nunca «falló». */
data class TrackMetadata(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    val genre: String?,
    val mbid: String?,
    val coverUrl: String?,
    val lyrics: String?,
    val syncedLyrics: String?,
    val wordSynced: Boolean,
    val source: String
)

internal fun isVaultMetadataSong(context: android.content.Context?, song: Song): Boolean {
    if (song.isVaultContent()) return true
    val ctx = context ?: return true
    return song.isVaultContent(ctx)
}

/**
 * A4/B3/A5 — Orquesta metadata textual (MusicBrainz → iTunes → Deezer), letras
 * (LRCLIB) y portadas (CAA → Deezer → iTunes) para el reproductor local.
 *
 * Reglas:
 * - Todo se ejecuta en [Dispatchers.IO] y nunca lanza excepciones hacia la UI: error = null.
 * - I4 activo: cada llamada externa pasa por [HttpRateLimiter], que espera el intervalo
 *   mínimo por servicio (MusicBrainz ~1 req/s, LRCLIB ~45/min) y reintenta con backoff
 *   exponencial + jitter cuando la API pide tolerancia (429/503/502/408), respetando
 *   `Retry-After`. Si tras los intentos sigue mal, devolvemos null y la UI degrada.
 * - Caché LRU en memoria y en disco privado para no repetir consultas.
 * - Las claves se normalizan (lowercase + trim, sin acentos) para no duplicar por mayúsculas.
 */
class MetadataRepository(
    private val mb: MusicBrainzService,
    private val lrclib: LrclibService,
    private val covers: CoverArtService,
    // Parámetro opcional para poder inyectar un mock en tests; por defecto crea su propio cliente.
    private val mbSearch: MusicBrainzSearchService = MusicBrainzSearchService(),
    private val context: android.content.Context? = null
) {
    private val diskCache = context?.let { MetadataDiskCache(it) }
    private val metadataCache = LruCache<String, TrackMetadata>(32)
    private val lyricsCache = LruCache<String, String>(32)
    // La letra y su flag van en cachés separadas para respetar el contrato LruCache<String, String>.
    private val wordSyncCache = LruCache<String, Boolean>(32)

    // Orquestador remoto: LRCLIB (primario) → NetEase (fallback opt-in).
    // Reusa el LrclibService ya inyectado y el cliente NetEase compartido (singleton).
    private val lyricsOrchestrator = LyricsOrchestrator(
        primary = LrclibLyricsProvider(lrclib),
        fallback = NetEaseLyricsProvider(),
        remoteEnabled = PreferenceUtil.lyricsRemoteEnabled,
        neteaseFallback = PreferenceUtil.lyricsNetEaseFallback,
        context = context
    )

    /** Ruta tipada para callers que ya tienen la canción; nunca envía metadatos del baúl. */
    suspend fun searchByText(
        song: Song,
        durationSeconds: Int? = (song.duration / 1000L).toInt().takeIf { it > 0 }
    ): TrackMetadata? {
        if (isVaultMetadataSong(context, song)) return null
        return searchByText(song.title, song.artistName, durationSeconds)
    }

    /**
     * B3 — Busca una pista por título/artista en MusicBrainz y la enriquece por MBID.
     * No consulta letras: esas se piden con [fetchLyrics] para no duplicar tráfico.
     */
    suspend fun searchByText(
        title: String,
        artist: String,
        durationSeconds: Int? = null
    ): TrackMetadata? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        val searchTitle = TitleCleaner.clean(title)
        val searchArtist = artist.trim()
        val key = cacheKey(searchTitle, searchArtist, null, durationSeconds)
        metadataCache.get(key)?.let { return@withContext it }
        diskCache?.getMetadata(key)?.let {
            metadataCache.put(key, it)
            return@withContext it
        }
        if (!PreferenceUtil.networkMetadataEnabled) return@withContext null

        try {
            // limit=5 (el default del servicio es 1) para poder elegir por scoring.
            // I4: cada llamada pasa por el limitador (MusicBrainz pide ~1 req/s).
            val response = try {
                HttpRateLimiter.withRetryOnRateLimit {
                    HttpRateLimiter.acquire(
                        HttpRateLimiter.MUSICBRAINZ,
                        HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS
                    )
                    mbSearch.searchRecordings(buildMbQuery(searchTitle, searchArtist), limit = 5)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return@withContext searchAlternativeTracks(searchTitle, searchArtist, durationSeconds, key)
            val candidates = response.results.orEmpty()
            val best = candidates.maxByOrNull {
                scoreMb(it, searchTitle, searchArtist, durationSeconds)
            } ?: return@withContext searchAlternativeTracks(searchTitle, searchArtist, durationSeconds, key)
            if (best.id.isNullOrBlank() || scoreMb(best, searchTitle, searchArtist, durationSeconds) <= 0.5) {
                return@withContext searchAlternativeTracks(searchTitle, searchArtist, durationSeconds, key)
            }

            // Enriquecimiento best-effort: si falla (o nos bannean), nos quedamos con
            // lo que dio la búsqueda. El 429 ya lo absorbe el limitador devolviendo null.
            val enriched: MbRecording? = try {
                HttpRateLimiter.withRetryOnRateLimit {
                    HttpRateLimiter.acquire(
                        HttpRateLimiter.MUSICBRAINZ,
                        HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS
                    )
                    mb.getRecording(best.id!!)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

            val artistName = enriched?.artistCredit?.firstOrNull()?.let {
                it.name ?: it.artist?.name
            }?.takeIf { it.isNotBlank() }
                ?: best.artistCredit?.firstOrNull()?.let { it.name ?: it.artist?.name }
                ?: searchArtist.takeIf { it.isNotBlank() }

            val release = enriched?.releases?.firstOrNull()
            val genre = enriched?.genres
                ?.filter { !it.name.isNullOrBlank() }
                ?.maxByOrNull { it.count ?: 0 }
                ?.name
            val year = enriched?.firstReleaseDate?.take(4)?.toIntOrNull()
                ?: release?.date?.take(4)?.toIntOrNull()

            val coverUrl = try {
                HttpRateLimiter.withRetryOnRateLimit {
                    HttpRateLimiter.acquire(
                        HttpRateLimiter.COVER_ART,
                        HttpRateLimiter.COVER_ART_INTERVAL_MS
                    )
                    covers.fetchBestCover(
                        mbid = best.id,
                        title = enriched?.title?.takeIf { it.isNotBlank() } ?: best.title ?: searchTitle,
                        artist = artistName
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }

            val metadata = TrackMetadata(
                title = enriched?.title?.takeIf { it.isNotBlank() } ?: best.title ?: searchTitle,
                artist = artistName,
                album = release?.title?.takeIf { it.isNotBlank() }
                    ?: best.releases?.firstOrNull()?.title,
                year = year,
                genre = genre,
                mbid = best.id,
                coverUrl = coverUrl,
                lyrics = null,
                syncedLyrics = null,
                wordSynced = false,
                source = "MusicBrainz"
            )
            metadataCache.put(key, metadata)
            diskCache?.putMetadata(key, metadata)
            metadata
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            // La búsqueda alternativa ya tuvo oportunidad antes de llegar acá.
            null
        } catch (e: Exception) {
            null
        }
    }

    /** Ruta tipada para letras; el baúl queda fuera de caché y proveedores remotos. */
    suspend fun fetchLyrics(
        song: Song,
        album: String? = song.albumName.takeIf(String::isNotBlank),
        durationSeconds: Int? = (song.duration / 1000L).toInt().takeIf { it > 0 }
    ): Pair<String, Boolean>? {
        if (isVaultMetadataSong(context, song)) return null
        return fetchLyrics(song.title, song.artistName, album, durationSeconds)
    }

    /**
     * A4 — Obtiene letra de LRCLIB. Devuelve `Pair(letra, wordSynced)`.
     * Prefiere la sincronizada (LRC); si no hay, usa la plana. Instrumentales → `[Instrumental]`.
     */
    suspend fun fetchLyrics(
        title: String,
        artist: String,
        album: String?,
        durationSeconds: Int?
    ): Pair<String, Boolean>? = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext null
        val key = cacheKey(title, artist, album, durationSeconds)
        lyricsCache.get(key)?.let { text ->
            return@withContext text to (wordSyncCache.get(key) == true)
        }
        diskCache?.getLyrics(key)?.let { cached ->
            lyricsCache.put(key, cached.first)
            wordSyncCache.put(key, cached.second)
            return@withContext cached
        }
        if (!PreferenceUtil.networkMetadataEnabled) return@withContext null

        // Orquestador remoto: LRCLIB (primario) → NetEase (fallback opt-in),
        // respetando lyricsRemoteEnabled y lyricsNetEaseFallback.
        val remote = try {
            lyricsOrchestrator.fetchLyrics(
                song = code.name.monkey.retromusic.model.Song.emptySong,
                artistName = artist,
                trackName = title,
                albumName = album,
                durationSec = durationSeconds
            )
        } catch (e: Exception) {
            null
        }

        remote?.let { (lyrics, wordSynced) ->
            lyricsCache.put(key, lyrics)
            wordSyncCache.put(key, wordSynced)
            diskCache?.putLyrics(key, lyrics, wordSynced)
            return@withContext lyrics to wordSynced
        }

        return@withContext null
    }

    /** Libera las tres cachés (útil al cambiar de biblioteca o cerrar sesión). */
    fun clearCache() {
        metadataCache.evictAll()
        lyricsCache.evictAll()
        wordSyncCache.evictAll()
        diskCache?.clear()
    }

    private fun cacheKey(title: String, artist: String, album: String?, duration: Int?): String =
        normalize("$title|$artist|$album|${duration ?: ""}")

    /** Normaliza para comparar: lowercase + trim + sin acentos (tildes no cambian la identidad). */
    private fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    }

    /** Consulta Lucene segura: escapa comillas y barras para no romper el query de MusicBrainz. */
    private fun buildMbQuery(title: String, artist: String): String {
        fun escape(value: String) = value.replace("\\", "\\\\").replace("\"", "\\\"")
        return buildString {
            append("recording:\"").append(escape(title.trim())).append('"')
            if (artist.isNotBlank()) {
                append(" AND artist:\"").append(escape(artist.trim())).append('"')
            }
        }
    }

    /** Scoring: título exacto > título parcial, artista exacto > artista parcial, duración cercana. */
    private fun scoreMb(record: MbSearchRecord, title: String, artist: String, duration: Int?): Double {
        val wantedTitle = normalize(title)
        val gotTitle = normalize(record.title)
        val wantedArtist = normalize(artist)
        val gotArtist = normalize(record.artistCredit?.firstOrNull()?.let { it.name ?: it.artist?.name })
        var score = when {
            wantedTitle.isNotBlank() && gotTitle == wantedTitle -> 3.0
            wantedTitle.isNotBlank() && (gotTitle.contains(wantedTitle) || wantedTitle.contains(gotTitle)) -> 1.5
            else -> 0.0
        }
        score += when {
            wantedArtist.isNotBlank() && gotArtist == wantedArtist -> 2.0
            wantedArtist.isNotBlank() && (gotArtist.contains(wantedArtist) || wantedArtist.contains(gotArtist)) -> 1.0
            else -> 0.0
        }
        // score de MB viene en 0..100; lo mapeamos a 0..2 para que no domine el resultado.
        score += (record.score ?: 0) / 50.0
        if (duration != null && record.length != null && record.length > 0) {
            val diff = abs(record.length / 1000 - duration)
            score += when {
                diff <= 2 -> 2.0
                diff <= 10 -> 0.5
                else -> -1.0
            }
        }
        return score
    }

    private fun scoreLrclib(track: LrclibTrack, title: String, artist: String, duration: Int?): Double {
        val wantedTitle = normalize(title)
        val gotTitle = normalize(track.trackName ?: track.name)
        val wantedArtist = normalize(artist)
        val gotArtist = normalize(track.artistName)
        var score = when {
            wantedTitle.isNotBlank() && gotTitle == wantedTitle -> 3.0
            wantedTitle.isNotBlank() && (gotTitle.contains(wantedTitle) || wantedTitle.contains(gotTitle)) -> 1.5
            else -> 0.0
        }
        score += when {
            wantedArtist.isNotBlank() && gotArtist == wantedArtist -> 2.0
            wantedArtist.isNotBlank() && (gotArtist.contains(wantedArtist) || wantedArtist.contains(gotArtist)) -> 1.0
            else -> 0.0
        }
        if (duration != null && track.duration != null) {
            val diff = abs(track.duration - duration)
            score += when {
                diff <= 2.0 -> 1.0
                diff <= 10.0 -> 0.3
                else -> -0.5
            }
        }
        return score
    }

    /**
     * TagFlow parity — iTunes and Deezer provide independent candidate matches when MusicBrainz
     * has no confident result. Candidates are cached only after title/artist/duration scoring.
     */
    private suspend fun searchAlternativeTracks(
        title: String,
        artist: String,
        durationSeconds: Int?,
        key: String
    ): TrackMetadata? {
        val best = covers.searchTrackCandidates(title, artist)
            .mapNotNull { candidate ->
                val score = scoreAlternative(candidate, title, artist, durationSeconds)
                if (score < 3.0) return@mapNotNull null
                candidate to score
            }
            .maxByOrNull { it.second }
            ?.first
            ?: return null
        val metadata = TrackMetadata(
            title = best.title ?: title,
            artist = best.artist ?: artist.takeIf(String::isNotBlank),
            album = best.album,
            year = best.year,
            genre = best.genre,
            mbid = null,
            coverUrl = best.coverUrl,
            lyrics = null,
            syncedLyrics = null,
            wordSynced = false,
            source = best.source
        )
        metadataCache.put(key, metadata)
        diskCache?.putMetadata(key, metadata)
        return metadata
    }

    private fun scoreAlternative(
        candidate: OnlineTrackCandidate,
        title: String,
        artist: String,
        durationSeconds: Int?
    ): Double {
        val wantedTitle = normalize(title)
        val foundTitle = normalize(candidate.title)
        if (wantedTitle.isBlank() || foundTitle.isBlank()) return 0.0
        var score = when {
            wantedTitle == foundTitle -> 3.0
            wantedTitle.contains(foundTitle) || foundTitle.contains(wantedTitle) -> 1.5
            else -> 0.0
        }
        if (score == 0.0) return score

        val wantedArtist = normalize(artist)
        val foundArtist = normalize(candidate.artist)
        score += when {
            wantedArtist.isBlank() || foundArtist.isBlank() -> 0.5
            wantedArtist == foundArtist -> 2.0
            wantedArtist.contains(foundArtist) || foundArtist.contains(wantedArtist) -> 1.0
            else -> -2.0
        }
        if (durationSeconds != null && candidate.durationSeconds != null) {
            val difference = abs(candidate.durationSeconds - durationSeconds)
            score += when {
                difference <= 2 -> 2.0
                difference <= 10 -> 0.5
                else -> -1.0
            }
        }
        return score
    }

    /**
     * Heurística sobre el YAML de `lyricsfile`: la clave `words:` o una secuencia con
     * pares `t:`/`w:` indica timing palabra por palabra (no sólo líneas LRC).
     */
    private fun isWordSynced(yaml: String?): Boolean {
        if (yaml.isNullOrBlank()) return false
        val lower = yaml.lowercase(Locale.ROOT)
        return lower.contains("word") || lower.contains("syllable") ||
            (lower.contains("w:") && lower.contains("t:"))
    }
}
