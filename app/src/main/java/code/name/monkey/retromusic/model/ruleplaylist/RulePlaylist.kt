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

import androidx.annotation.StringRes
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.PlaylistWithSongs
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.model.Song
import org.json.JSONArray
import org.json.JSONObject

/** Cómo ordenar el resultado de una lista por reglas. */
enum class RuleSort(val key: String, @StringRes val labelRes: Int) {
    TITLE_ASC("title_asc", R.string.rule_sort_title_asc),
    TITLE_DESC("title_desc", R.string.rule_sort_title_desc),
    ARTIST_ASC("artist_asc", R.string.rule_sort_artist_asc),
    YEAR_NEWEST("year_newest", R.string.rule_sort_year_newest),
    YEAR_OLDEST("year_oldest", R.string.rule_sort_year_oldest),
    DURATION_ASC("duration_asc", R.string.rule_sort_duration_asc),
    DURATION_DESC("duration_desc", R.string.rule_sort_duration_desc),
    RECENTLY_MODIFIED("recently_modified", R.string.rule_sort_recently_modified);

    companion object {
        fun fromKey(key: String?): RuleSort =
            values().firstOrNull { it.key == key } ?: TITLE_ASC
    }
}

/**
 * G4 — Lista inteligente definida por reglas del usuario.
 *
 * Los campos vacíos/nulos significan «sin filtro». El resultado se calcula en vivo contra la
 * biblioteca ([RulePlaylistEngine]); no se guarda la lista de canciones, sólo la definición.
 * El [id] siempre es negativo para no colisionar con los IDs autoincrementales de Room.
 */
data class RulePlaylist(
    val id: Long = 0L,
    val name: String,
    val text: String = "",
    val artist: String = "",
    val album: String = "",
    val yearMin: Int? = null,
    val yearMax: Int? = null,
    val durationMinSec: Int? = null,
    val durationMaxSec: Int? = null,
    val sort: RuleSort = RuleSort.TITLE_ASC,
    val limit: Int = 0
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("text", text)
        put("artist", artist)
        put("album", album)
        yearMin?.let { put("yearMin", it) }
        yearMax?.let { put("yearMax", it) }
        durationMinSec?.let { put("durationMinSec", it) }
        durationMaxSec?.let { put("durationMaxSec", it) }
        put("sort", sort.key)
        put("limit", limit)
    }

    companion object {
        fun fromJson(json: JSONObject): RulePlaylist? {
            val name = json.optString("name").trim()
            if (name.isEmpty()) return null
            return RulePlaylist(
                id = json.optLong("id", 0L),
                name = name,
                text = json.optString("text"),
                artist = json.optString("artist"),
                album = json.optString("album"),
                yearMin = json.optionalInt("yearMin"),
                yearMax = json.optionalInt("yearMax"),
                durationMinSec = json.optionalInt("durationMinSec"),
                durationMaxSec = json.optionalInt("durationMaxSec"),
                sort = RuleSort.fromKey(json.optString("sort")),
                limit = json.optInt("limit", 0).coerceAtLeast(0)
            )
        }

        fun listToJson(rules: List<RulePlaylist>): String {
            val array = JSONArray()
            rules.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun listFromJson(raw: String?): List<RulePlaylist> {
            if (raw.isNullOrBlank()) return emptyList()
            val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            val result = mutableListOf<RulePlaylist>()
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                RulePlaylist.fromJson(obj)?.let { result.add(it) }
            }
            return result
        }

        private fun JSONObject.optionalInt(key: String): Int? {
            if (!has(key) || isNull(key)) return null
            return optInt(key)
        }
    }
}

/** Adapta una lista por reglas al modelo que usa el adaptador de playlists. */
fun RulePlaylist.toPlaylistWithSongs(songs: List<Song>): PlaylistWithSongs {
    val evaluated = RulePlaylistEngine.evaluate(songs, this)
    return PlaylistWithSongs(
        playlistEntity = PlaylistEntity(playListId = id, playlistName = name),
        songs = evaluated.map { it.toSongEntity(id) }
    )
}
