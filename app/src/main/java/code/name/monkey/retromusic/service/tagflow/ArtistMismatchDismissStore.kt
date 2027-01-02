/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagflow

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/** Preferencias privadas para recordar las discrepancias de artista descartadas por el usuario. */
class ArtistMismatchDismissStore(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )
    private val gson = Gson()

    var songIds: Set<Long>
        get() {
            val json = preferences.getString(KEY_SONG_IDS, "[]")
            return try {
                gson.fromJson(json, object : TypeToken<Set<Long>>() {}.type) ?: emptySet()
            } catch (_: Exception) {
                emptySet()
            }
        }
        set(value) = preferences.edit().putString(KEY_SONG_IDS, gson.toJson(value)).apply()

    fun isDismissed(songId: Long): Boolean = songId in songIds

    fun dismiss(songId: Long) {
        songIds = songIds + songId
    }

    fun undismiss(songId: Long) {
        songIds = songIds - songId
    }

    private companion object {
        const val PREFS_NAME = "artist_mismatch_dismissed"
        const val KEY_SONG_IDS = "song_ids"
    }
}
