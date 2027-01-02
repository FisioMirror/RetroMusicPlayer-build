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
package code.name.monkey.retromusic.service.stats

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * D6 — Agregador puro y determinista de estadísticas remotas de ListenBrainz.
 *
 * No toca Android, ni Room, ni red. Solo transforma [RemoteListen] en [RemoteStats].
 * Todo es determinista dadas las mismas entradas (mismo orden de top, mismos periodos,
 * mismos días UTC). minSdk 24: usa java.util.Calendar + TimeZone UTC (nunca java.time).
 */
object RemoteStatsAggregator {

    private const val SECONDS_PER_DAY = 86_400L

    private val dayFormat by lazy {
        SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
    }

    private val utcCalendar by lazy {
        Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ROOT)
    }

    fun deduplicate(listens: List<RemoteListen>): List<RemoteListen> = listens.distinctBy { listen ->
        listOf(
            listen.listenedAtEpochSec,
            listen.artist,
            listen.track,
            listen.album
        )
    }

    /**
     * Agrega [listens] en estadísticas.
     *
     * - [topN] por categoría (artistas, pistas, álbumes), orden: count desc, empate alfabético asc.
     * - Campos blank se ignoran de forma independiente (un listen con artista blank aún cuenta para
     *   pista y álbum, etc.).
     * - [periodFromEpochSec]/[periodToEpochSec] = min/máx de listenedAt (null si vacío).
     * - [dailyCounts] agrupa por día UTC (epoch / 86400) y ordena asc; el nombre es "yyyy-MM-dd".
     * - totalListens = cantidad de listens recibidos (independiente de campos blank).
     */
    fun aggregate(listens: List<RemoteListen>, topN: Int = 10): RemoteStats {
        val total = listens.size
        val periodFrom = if (listens.isEmpty()) null else listens.minOfOrNull { it.listenedAtEpochSec }
        val periodTo = if (listens.isEmpty()) null else listens.maxOfOrNull { it.listenedAtEpochSec }

        val artistCounts = mutableMapOf<String, Int>()
        val trackCounts = mutableMapOf<String, Int>()
        val albumCounts = mutableMapOf<String, Int>()
        val dailyCounts = mutableMapOf<Long, Int>()

        for (listen in listens) {
            if (listen.artist.isNotBlank()) {
                artistCounts[listen.artist] = (artistCounts[listen.artist] ?: 0) + 1
            }
            if (listen.track.isNotBlank()) {
                trackCounts[listen.track] = (trackCounts[listen.track] ?: 0) + 1
            }
            if (listen.album.isNotBlank()) {
                albumCounts[listen.album] = (albumCounts[listen.album] ?: 0) + 1
            }
            val day = listen.listenedAtEpochSec / SECONDS_PER_DAY
            dailyCounts[day] = (dailyCounts[day] ?: 0) + 1
        }

        fun topNByCount(map: Map<String, Int>): List<NameCount> =
            map.entries
                .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
                .take(topN.coerceAtLeast(0))
                .map { NameCount(it.key, it.value) }

        val daily = dailyCounts.entries
            .sortedBy { it.key }
            .map { entry ->
                utcCalendar.timeInMillis = entry.key * SECONDS_PER_DAY * 1000
                NameCount(dayFormat.format(utcCalendar.time), entry.value)
            }

        return RemoteStats(
            totalListens = total,
            periodFromEpochSec = periodFrom,
            periodToEpochSec = periodTo,
            topArtists = topNByCount(artistCounts),
            topTracks = topNByCount(trackCounts),
            topAlbums = topNByCount(albumCounts),
            dailyCounts = daily
        )
    }
}

/** Un listen remoto de ListenBrainz (epoch en segundos, como devuelve la API). */
data class RemoteListen(
    val listenedAtEpochSec: Long,
    val artist: String,
    val track: String,
    val album: String
)

/** Par nombre → conteo. */
data class NameCount(val name: String, val count: Int)

/** Resultado agregado de estadísticas remotas. */
data class RemoteStats(
    val totalListens: Int,
    val periodFromEpochSec: Long?,
    val periodToEpochSec: Long?,
    val topArtists: List<NameCount>,
    val topTracks: List<NameCount>,
    val topAlbums: List<NameCount>,
    val dailyCounts: List<NameCount>
)
