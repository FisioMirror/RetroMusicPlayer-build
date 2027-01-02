/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagclean

import android.content.Context
import code.name.monkey.retromusic.util.TitleCleaner

/**
 * A1 — Persistencia de [TitleCleanRules] en un archivo de preferencias propio del área
 * (`tag_clean_rules`), para no tocar `PreferenceUtil`. Al guardar se publica en
 * [TitleCleaner.rules] para que identificación, metadatos y lote usen lo mismo.
 */
object TagCleanPrefs {
    private const val FILE = "tag_clean_rules"
    private const val KEY_MARKERS = "markers"
    private const val KEY_FEAT = "feat_mode"
    private const val KEY_CUSTOM = "custom_markers"
    private const val KEY_EXCEPTIONS = "exceptions"
    private const val KEY_CONFIGURED = "configured"

    fun read(context: Context): TitleCleanRules {
        val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_CONFIGURED, false)) return TitleCleanRules.DEFAULT
        val markers = prefs.getString(KEY_MARKERS, "").orEmpty()
            .split(',')
            .mapNotNull { CleanMarker.fromKey(it.trim()) }
            .toSet()
        return TitleCleanRules(
            enabledMarkers = markers,
            featMode = FeatMode.fromKey(prefs.getString(KEY_FEAT, null)),
            customMarkers = splitLines(prefs.getString(KEY_CUSTOM, "")),
            exceptions = splitLines(prefs.getString(KEY_EXCEPTIONS, ""))
        )
    }

    fun write(context: Context, rules: TitleCleanRules) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_CONFIGURED, true)
            .putString(KEY_MARKERS, rules.enabledMarkers.joinToString(",") { it.key })
            .putString(KEY_FEAT, rules.featMode.key)
            .putString(KEY_CUSTOM, rules.customMarkers.joinToString("\n"))
            .putString(KEY_EXCEPTIONS, rules.exceptions.joinToString("\n"))
            .apply()
        TitleCleaner.rules = rules
    }

    fun reset(context: Context) {
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().clear().apply()
        TitleCleaner.rules = TitleCleanRules.DEFAULT
    }

    fun splitLines(value: String?): List<String> =
        value.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}
