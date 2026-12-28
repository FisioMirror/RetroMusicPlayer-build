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
 */
package code.name.monkey.retromusic.repository

import android.content.Context
import code.name.monkey.retromusic.network.ListenBrainzArtistStatsResponse
import code.name.monkey.retromusic.network.ListenBrainzListensResponse
import code.name.monkey.retromusic.network.ListenBrainzService
import code.name.monkey.retromusic.network.LbListen
import code.name.monkey.retromusic.network.TrackMetadata
import code.name.monkey.retromusic.service.stats.RemoteListen
import code.name.monkey.retromusic.service.stats.RemoteStats
import code.name.monkey.retromusic.service.stats.RemoteStatsAggregator
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.min

/**
 * D6 — Repositorio de stats remotas de ListenBrainz.
 *
 * - [sync] trae el historial del usuario paginando (max_ts, count=100, 1 req/s entre páginas,
 *   máx maxListens o 2 páginas) y agrega con [RemoteStatsAggregator]. Cachea el resultado
 *   (JSON Gson + timestamp) en SharedPreferences. Devuelve null en error/401/429 sin lanzar
 *   excepciones hacia afuera.
 * - [cachedStats] lee el cache (null si no hay o está corrupto).
 * - [lastSyncEpochSec] devuelve el timestamp del último sync (0 si nunca).
 *
 * Todo opt-in manual: se requiere [ScrobbleKeyProvider.hasListenBrainz] y
 * [ScrobbleKeyProvider.hasListenBrainzUsername]. El username/token solo vive en prefs locales.
 */
class RemoteStatsRepository(
    private val context: Context,
    private val listenBrainzService: ListenBrainzService,
    private val keyProvider: ScrobbleKeyProvider,
) {

    private val prefs = context.applicationContext.getSharedPreferences("remote_stats", Context.MODE_PRIVATE)
    private val gson = Gson()

    private companion object {
        const val CACHE_KEY = "remote_stats_cache"
        const val CACHE_LISTENS_KEY = "remote_stats_listens"
        const val CACHE_USERNAME_KEY = "remote_stats_username"
        const val SYNCED_AT_KEY = "remote_stats_synced_at"
        const val PAGE_COUNT = 100
        const val MAX_PAGES = 2
        const val MAX_CACHED_LISTENS = 5_000
        const val SPACING_MS = 1_100L
    }

    /**
     * Sincroniza el historial remoto del usuario de ListenBrainz.
     *
     * Requiere ListenBrainz activado + token + username. Nunca fetch automático: el llamador
     * (UI) lo invoca a petición explícita del usuario.
     */
    suspend fun sync(maxListens: Int = 200): RemoteStats? {
        if (!keyProvider.hasListenBrainz() || !keyProvider.hasListenBrainzUsername()) {
            return null
        }

        val username = keyProvider.listenBrainzUsername
        val authorization = "Token ${keyProvider.listenBrainzToken}"

        val allListens = mutableListOf<RemoteListen>()
        var maxTs: Long? = null
        var pages = 0

        while (pages < MAX_PAGES && allListens.size < maxListens) {
            pages++
            val remaining = maxListens - allListens.size
            val count = min(PAGE_COUNT, remaining).coerceAtLeast(1)

            val response: retrofit2.Response<ListenBrainzListensResponse> = try {
                listenBrainzService.getListens(authorization, username, maxTs, count)
            } catch (e: Exception) {
                // Red/timeout/transitorio: no propagar.
                return null
            }

            if (!response.isSuccessful) {
                // 401 (token inválido), 429 (rate limit), 404, etc.
                return null
            }

            val body = response.body() ?: return null
            val payload = body.payload ?: return null
            val listens = payload.listens ?: return null

            var added = 0
            for (lb in listens) {
                val listen = lb ?: continue
                val meta = listen.trackMetadata ?: continue
                val listenedAt = listen.listenedAt ?: continue
                val artist = meta.artistName.orEmpty()
                val track = meta.trackName.orEmpty()
                val album = meta.releaseName.orEmpty()
                // Campos blank se ignoran de forma independiente (el agregador los descarta por campo).
                if (artist.isBlank() && track.isBlank() && album.isBlank()) {
                    continue
                }
                allListens.add(RemoteListen(listenedAt, artist, track, album))
                added++
            }

            if (added == 0) break
            if (allListens.size >= maxListens) break

            // Paginación: max_ts = último listenedAt - 1 (solo listens anteriores).
            maxTs = allListens.last().listenedAtEpochSec - 1
            delay(SPACING_MS)
        }

        val mergedListens = RemoteStatsAggregator.deduplicate(cachedListens(username) + allListens)
            .sortedBy { it.listenedAtEpochSec }
            .takeLast(MAX_CACHED_LISTENS)
        val stats = RemoteStatsAggregator.aggregate(mergedListens)

        // Cachear resultado (JSON) + timestamp.
        try {
            val json = gson.toJson(stats)
            prefs.edit()
                .putString(CACHE_KEY, json)
                .putString(CACHE_LISTENS_KEY, gson.toJson(mergedListens))
                .putString(CACHE_USERNAME_KEY, username)
                .putLong(SYNCED_AT_KEY, System.currentTimeMillis() / 1000)
                .apply()
        } catch (_: Exception) {
            // No crítico: el retorno sigue siendo válido.
        }

        return stats
    }

    private fun cachedListens(username: String): List<RemoteListen> {
        if (prefs.getString(CACHE_USERNAME_KEY, null) != username) return emptyList()
        val json = prefs.getString(CACHE_LISTENS_KEY, null) ?: return emptyList()
        return try {
            gson.fromJson(json, Array<RemoteListen>::class.java)?.toList().orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
    }

    /** Lee el cache local (null si no hay o está corrupto). */
    fun cachedStats(): RemoteStats? {
        val json = prefs.getString(CACHE_KEY, null) ?: return null
        return try {
            gson.fromJson(json, RemoteStats::class.java)
        } catch (_: Exception) {
            null
        }
    }

    /** Timestamp (epoch segundos) del último sync exitoso, o 0 si nunca se sincronizó. */
    fun lastSyncEpochSec(): Long = prefs.getLong(SYNCED_AT_KEY, 0)
}
