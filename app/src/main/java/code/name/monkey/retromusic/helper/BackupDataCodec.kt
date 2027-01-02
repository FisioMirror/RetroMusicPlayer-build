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
package code.name.monkey.retromusic.helper

import code.name.monkey.retromusic.db.DjAudioFeaturesEntity
import code.name.monkey.retromusic.service.vault.VaultSong
import org.json.JSONArray
import org.json.JSONObject

/**
 * G7 — Serialización JSON de los datos extra que entran al backup `.rmbak`:
 * features de DJ IA (`dj_audio_features`) y rutas de la lista negra.
 *
 * Regla 8: las features de canciones del baúl (`songId >= VaultSong.VAULT_ID_BASE`) nunca se
 * exportan ni se importan. Todo se valida y se ignoran filas rotas en lugar de abortar.
 */
object BackupDataCodec {

    fun encodeFeatures(features: List<DjAudioFeaturesEntity>): String {
        val array = JSONArray()
        features.forEach { f ->
            if (isVaultSongId(f.songId)) return@forEach
            array.put(
                JSONObject().apply {
                    put("songId", f.songId)
                    put("bpm", f.bpm)
                    put("key", f.key)
                    put("loudness", f.loudness.toDouble().finiteOr(-999.0))
                    put("energy", f.energy.toDouble().finiteOr(0.0))
                    put("mood", f.mood)
                    put("genre", f.genre)
                    put("language", f.language)
                    put("source", f.source)
                    put("analyzedAt", f.analyzedAt)
                    put("analyzerVersion", f.analyzerVersion)
                }
            )
        }
        return array.toString()
    }

    /** Devuelve entidades con `id = 0` para que Room las inserte/actualice por `song_id`. */
    fun decodeFeatures(raw: String?): List<DjAudioFeaturesEntity> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<DjAudioFeaturesEntity>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val songId = obj.optLong("songId", -1L)
            if (songId <= 0L || isVaultSongId(songId)) continue
            result.add(
                DjAudioFeaturesEntity(
                    id = 0L,
                    songId = songId,
                    bpm = obj.optInt("bpm", -1),
                    key = obj.optString("key"),
                    loudness = obj.optDouble("loudness", -999.0).toFloat(),
                    energy = obj.optDouble("energy", 0.0).toFloat(),
                    mood = obj.optString("mood"),
                    genre = obj.optString("genre"),
                    language = obj.optString("language"),
                    source = obj.optString("source").ifBlank { "tags" },
                    analyzedAt = obj.optLong("analyzedAt", System.currentTimeMillis()),
                    analyzerVersion = obj.optInt("analyzerVersion", 0)
                )
            )
        }
        return result
    }

    fun encodePaths(paths: List<String>): String {
        val array = JSONArray()
        paths.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { array.put(it) }
        return array.toString()
    }

    fun decodePaths(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<String>()
        for (i in 0 until array.length()) {
            val path = array.optString(i).trim()
            if (path.isEmpty()) continue
            // La lista negra guarda rutas canónicas absolutas; descartamos basura relativa.
            if (!path.startsWith("/")) continue
            result.add(path)
        }
        return result.distinct()
    }

    private fun isVaultSongId(songId: Long): Boolean = songId >= VaultSong.VAULT_ID_BASE

    private fun Double.finiteOr(fallback: Double): Double = if (isFinite()) this else fallback
}
