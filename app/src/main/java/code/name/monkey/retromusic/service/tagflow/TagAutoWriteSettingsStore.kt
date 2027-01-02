/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagflow

import android.content.Context

/**
 * Persistencia de las preferencias de escritura automática de etiquetas (C5) y del resumen
 * de la última corrida del worker. Archivo propio en SharedPreferences, separado del resto.
 */
class TagAutoWriteSettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun load(): TagAutoWriteSettings = TagAutoWriteSettings(
        enabled = prefs.getBoolean(KEY_ENABLED, false),
        threshold = prefs.getFloat(KEY_THRESHOLD, TagAutoWriteSettings.DEFAULT_THRESHOLD),
        maxPerRun = prefs.getInt(KEY_MAX_PER_RUN, TagAutoWriteSettings.DEFAULT_MAX_PER_RUN),
        fillOnlyMissingFields = prefs.getBoolean(KEY_FILL_ONLY_MISSING, true)
    ).sanitized()

    fun save(settings: TagAutoWriteSettings) {
        val safe = settings.sanitized()
        prefs.edit()
            .putBoolean(KEY_ENABLED, safe.enabled)
            .putFloat(KEY_THRESHOLD, safe.threshold)
            .putInt(KEY_MAX_PER_RUN, safe.maxPerRun)
            .putBoolean(KEY_FILL_ONLY_MISSING, safe.fillOnlyMissingFields)
            .apply()
    }

    fun recordRun(
        written: Int,
        failed: Int,
        review: Int,
        at: Long = System.currentTimeMillis()
    ) {
        prefs.edit()
            .putLong(KEY_LAST_AT, at)
            .putInt(KEY_LAST_WRITTEN, written.coerceAtLeast(0))
            .putInt(KEY_LAST_FAILED, failed.coerceAtLeast(0))
            .putInt(KEY_LAST_REVIEW, review.coerceAtLeast(0))
            .apply()
    }

    fun lastRun(): TagAutoWriteLastRun = TagAutoWriteLastRun(
        at = prefs.getLong(KEY_LAST_AT, 0L),
        written = prefs.getInt(KEY_LAST_WRITTEN, 0).coerceAtLeast(0),
        failed = prefs.getInt(KEY_LAST_FAILED, 0).coerceAtLeast(0),
        review = prefs.getInt(KEY_LAST_REVIEW, 0).coerceAtLeast(0)
    )

    fun clearLastRun() {
        prefs.edit()
            .remove(KEY_LAST_AT)
            .remove(KEY_LAST_WRITTEN)
            .remove(KEY_LAST_FAILED)
            .remove(KEY_LAST_REVIEW)
            .apply()
    }

    companion object {
        const val PREFS_NAME = "tag_auto_write_prefs"
        private const val KEY_ENABLED = "enabled"
        private const val KEY_THRESHOLD = "threshold"
        private const val KEY_MAX_PER_RUN = "max_per_run"
        private const val KEY_FILL_ONLY_MISSING = "fill_only_missing"
        private const val KEY_LAST_AT = "last_run_at"
        private const val KEY_LAST_WRITTEN = "last_written"
        private const val KEY_LAST_FAILED = "last_failed"
        private const val KEY_LAST_REVIEW = "last_review"
    }
}
