/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.stats

import code.name.monkey.retromusic.repository.PlayEventRow
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.max

/**
 * Cálculos puros del Wrapped (sin Android ni Room) para poder testearlos con eventos sintéticos.
 *
 * Recibe los eventos del período y, opcionalmente, los eventos anteriores al período (para
 * detectar novedades: artistas/canciones/álbumes escuchados por primera vez) y la cantidad total
 * de pistas por álbum de la biblioteca (para el umbral de álbum escuchado ≥ 70 %).
 *
 * El llamador es responsable de filtrar el baúl con `includeVault`; acá no se consulta ni se
 * infiere privacidad por path.
 */
object WrappedMetricsCalculator {

    const val ALBUM_THRESHOLD = 0.70f
    private const val MAX_NOTABLE_ALBUMS = 10

    data class DayListening(
        val dayStartMs: Long,
        val minutes: Long,
        val plays: Int
    )

    data class Streak(
        val currentDays: Int,
        val longestDays: Int
    )

    /** Celda de heatmap: [dayOfWeek] usa la convención de Calendar (1=domingo … 7=sábado). */
    data class HeatmapCell(
        val dayOfWeek: Int,
        val hour: Int,
        val plays: Int
    )

    data class AlbumCompletion(
        val album: String,
        val artist: String,
        val playedTracks: Int,
        val totalTracks: Int,
        val ratio: Float
    )

    data class Discoveries(
        val artists: List<String>,
        val songs: List<String>,
        val albums: List<String>
    )

    data class Result(
        val minutesByDay: List<DayListening>,
        val streak: Streak,
        val heatmap: List<HeatmapCell>,
        val discoveries: Discoveries,
        val notableAlbums: List<AlbumCompletion>,
        val topHour: Int?,
        val topDayOfWeek: Int?,
        val topDay: DayListening?
    )

    fun albumKey(artist: String, album: String): String =
        artist.trim().lowercase() + "|" + album.trim().lowercase()

    fun calculate(
        events: List<PlayEventRow>,
        priorEvents: List<PlayEventRow> = emptyList(),
        albumTotalTracks: Map<String, Int> = emptyMap(),
        nowMs: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Result {
        val ordered = events.sortedBy { it.startedAt }

        val dayMillis = linkedMapOf<Long, Long>()
        val dayPlays = linkedMapOf<Long, Int>()
        for (event in ordered) {
            val day = dayStart(event.startedAt, timeZone)
            dayMillis[day] = (dayMillis[day] ?: 0L) + event.msPlayed.coerceAtLeast(0L)
            dayPlays[day] = (dayPlays[day] ?: 0) + 1
        }
        val days = dayMillis.keys.sorted().map { day ->
            DayListening(day, (dayMillis[day] ?: 0L) / 60_000L, dayPlays[day] ?: 0)
        }

        val heatCounts = mutableMapOf<Pair<Int, Int>, Int>()
        for (event in ordered) {
            val calendar = Calendar.getInstance(timeZone).apply { timeInMillis = event.startedAt }
            val key = calendar.get(Calendar.DAY_OF_WEEK) to calendar.get(Calendar.HOUR_OF_DAY)
            heatCounts[key] = (heatCounts[key] ?: 0) + 1
        }
        val heatmap = heatCounts.map { (key, plays) ->
            HeatmapCell(key.first, key.second, plays)
        }.sortedWith(compareBy<HeatmapCell> { it.dayOfWeek }.thenBy { it.hour })
        val topHeat = heatmap.maxWithOrNull(
            compareBy<HeatmapCell> { it.plays }.thenByDescending { it.dayOfWeek }.thenByDescending { it.hour }
        )
        val topDay = days.maxWithOrNull(
            compareBy<DayListening> { it.minutes }.thenBy { it.plays }.thenByDescending { it.dayStartMs }
        )

        val priorArtists = priorEvents.map { normalize(it.artist) }.filter { it.isNotEmpty() }.toHashSet()
        val priorSongs = priorEvents.map { songKey(it) }.filter { it.isNotEmpty() }.toHashSet()
        val priorAlbums = priorEvents.map { albumKey(it.artist, it.album) }.filter { it != "|" }.toHashSet()
        val newArtists = linkedMapOf<String, String>()
        val newSongs = linkedMapOf<String, String>()
        val newAlbums = linkedMapOf<String, String>()
        for (event in ordered) {
            val artistKey = normalize(event.artist)
            if (artistKey.isNotEmpty() && artistKey !in priorArtists && artistKey !in newArtists.keys) {
                newArtists[artistKey] = event.artist.trim()
            }
            val sKey = songKey(event)
            if (sKey.isNotEmpty() && sKey !in priorSongs && sKey !in newSongs.keys) {
                newSongs[sKey] = event.title.trim() + " — " + event.artist.trim()
            }
            val aKey = albumKey(event.artist, event.album)
            if (event.album.isNotBlank() && aKey != "|" && aKey !in priorAlbums && aKey !in newAlbums.keys) {
                newAlbums[aKey] = event.album.trim() + " — " + event.artist.trim()
            }
        }

        val playedByAlbum = mutableMapOf<String, MutableSet<Long>>()
        val albumInfo = mutableMapOf<String, Pair<String, String>>()
        for (event in ordered) {
            if (event.album.isBlank()) continue
            val key = albumKey(event.artist, event.album)
            playedByAlbum.getOrPut(key) { linkedSetOf() }.add(event.songId)
            albumInfo.putIfAbsent(key, event.album.trim() to event.artist.trim())
        }
        val notableAlbums = playedByAlbum.mapNotNull { (key, playedIds) ->
            val total = albumTotalTracks[key]?.takeIf { it > 0 } ?: return@mapNotNull null
            val played = playedIds.size
            val effectiveTotal = max(total, played)
            val ratio = played.toFloat() / effectiveTotal
            if (ratio + 0.0001f < ALBUM_THRESHOLD) return@mapNotNull null
            val info = albumInfo.getValue(key)
            AlbumCompletion(
                album = info.first,
                artist = info.second,
                playedTracks = played,
                totalTracks = effectiveTotal,
                ratio = ratio.coerceAtMost(1f)
            )
        }.sortedWith(
            compareByDescending<AlbumCompletion> { it.ratio }
                .thenByDescending { it.playedTracks }
                .thenBy { it.album }
        ).take(MAX_NOTABLE_ALBUMS)

        return Result(
            minutesByDay = days,
            streak = computeStreak(days.map { it.dayStartMs }, nowMs, timeZone),
            heatmap = heatmap,
            discoveries = Discoveries(
                artists = newArtists.values.toList(),
                songs = newSongs.values.toList(),
                albums = newAlbums.values.toList()
            ),
            notableAlbums = notableAlbums,
            topHour = topHeat?.hour,
            topDayOfWeek = topHeat?.dayOfWeek,
            topDay = topDay
        )
    }

    fun computeStreak(activeDayStarts: List<Long>, nowMs: Long, timeZone: TimeZone): Streak {
        val days = activeDayStarts.distinct().sorted()
        if (days.isEmpty()) return Streak(0, 0)

        var longest = 1
        var run = 1
        for (index in 1 until days.size) {
            if (nextDayStart(days[index - 1], timeZone) == days[index]) {
                run++
            } else {
                run = 1
            }
            if (run > longest) longest = run
        }

        val today = dayStart(nowMs, timeZone)
        val yesterday = previousDayStart(today, timeZone)
        val last = days.last()
        var current = 0
        if (last == today || last == yesterday) {
            current = 1
            var cursor = last
            for (index in days.size - 2 downTo 0) {
                if (previousDayStart(cursor, timeZone) == days[index]) {
                    current++
                    cursor = days[index]
                } else {
                    break
                }
            }
        }
        return Streak(current, longest)
    }

    private fun normalize(value: String): String = value.trim().lowercase()

    private fun songKey(event: PlayEventRow): String {
        val title = normalize(event.title)
        val artist = normalize(event.artist)
        if (title.isEmpty()) return ""
        return "$artist|$title"
    }

    fun dayStart(millis: Long, timeZone: TimeZone): Long =
        Calendar.getInstance(timeZone).apply {
            timeInMillis = millis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun nextDayStart(dayStartMs: Long, timeZone: TimeZone): Long =
        shiftDay(dayStartMs, 1, timeZone)

    fun previousDayStart(dayStartMs: Long, timeZone: TimeZone): Long =
        shiftDay(dayStartMs, -1, timeZone)

    private fun shiftDay(dayStartMs: Long, amount: Int, timeZone: TimeZone): Long {
        val calendar = Calendar.getInstance(timeZone).apply {
            timeInMillis = dayStartMs
            add(Calendar.DAY_OF_YEAR, amount)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return calendar.timeInMillis
    }
}
