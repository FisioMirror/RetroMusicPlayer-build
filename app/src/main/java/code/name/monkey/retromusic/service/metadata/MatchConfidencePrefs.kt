/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.metadata

import android.content.Context

/** A2/C6 — Umbral de confianza combinada (0..100), en un archivo de preferencias del área. */
object MatchConfidencePrefs {
    private const val FILE = "tag_match_confidence"
    private const val KEY_THRESHOLD = "threshold"

    fun threshold(context: Context): Int =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getInt(KEY_THRESHOLD, MatchConfidence.DEFAULT_THRESHOLD)
            .coerceIn(0, 100)

    fun setThreshold(context: Context, value: Int) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt(KEY_THRESHOLD, value.coerceIn(0, 100))
            .apply()
    }
}
