/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.preference.PreferenceManager

/**
 * Preferencias de «Estudio de apariencia»: estilos de notificación, botones extra de la
 * sesión multimedia, visualizador del reproductor y ajustes finos de los temas propios
 * (Estudio, Vinilo, Casete). Viven en las preferencias por defecto para que [MusicService]
 * y los fragments del reproductor se enteren de los cambios con su listener habitual.
 */
object PlayerLookPrefs {

    const val KEY_NOTIFICATION_STYLE = "look_notification_style"
    const val KEY_NOTIFICATION_TONE = "look_notification_tone"
    const val KEY_NOTIFICATION_SLOT_1 = "look_notification_slot_1"
    const val KEY_NOTIFICATION_SLOT_2 = "look_notification_slot_2"

    const val KEY_VISUALIZER_ENABLED = "look_visualizer_enabled"
    const val KEY_VISUALIZER_STYLE = "look_visualizer_style"
    const val KEY_VISUALIZER_PLACEMENT = "look_visualizer_placement"
    const val KEY_VISUALIZER_COLOR = "look_visualizer_color"
    const val KEY_VISUALIZER_INTENSITY = "look_visualizer_intensity"
    const val KEY_VISUALIZER_BANDS = "look_visualizer_bands"

    const val KEY_VINYL_SPEED = "look_vinyl_speed"
    const val KEY_VINYL_SCRATCH = "look_vinyl_scratch"
    const val KEY_STUDIO_BREATHE = "look_studio_breathe"

    /** Claves que obligan a reconstruir la notificación. */
    val NOTIFICATION_KEYS = setOf(
        KEY_NOTIFICATION_STYLE,
        KEY_NOTIFICATION_TONE,
        KEY_NOTIFICATION_SLOT_1,
        KEY_NOTIFICATION_SLOT_2
    )

    /** Claves que cambian el visualizador en vivo. */
    val VISUALIZER_KEYS = setOf(
        KEY_VISUALIZER_ENABLED,
        KEY_VISUALIZER_STYLE,
        KEY_VISUALIZER_PLACEMENT,
        KEY_VISUALIZER_COLOR,
        KEY_VISUALIZER_INTENSITY,
        KEY_VISUALIZER_BANDS
    )

    fun prefs(context: Context): SharedPreferences =
        PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    // ── Notificación ─────────────────────────────────────────────────────────────────────

    fun notificationStyle(context: Context): NotificationLookStyle =
        NotificationLookStyle.fromKey(prefs(context).getString(KEY_NOTIFICATION_STYLE, null))

    fun setNotificationStyle(context: Context, value: NotificationLookStyle) =
        prefs(context).edit { putString(KEY_NOTIFICATION_STYLE, value.key) }

    fun notificationTone(context: Context): NotificationTone =
        NotificationTone.fromKey(prefs(context).getString(KEY_NOTIFICATION_TONE, null))

    fun setNotificationTone(context: Context, value: NotificationTone) =
        prefs(context).edit { putString(KEY_NOTIFICATION_TONE, value.key) }

    fun notificationSlot(context: Context, slot: Int): NotificationSlotAction {
        val key = if (slot == 1) KEY_NOTIFICATION_SLOT_1 else KEY_NOTIFICATION_SLOT_2
        val fallback = if (slot == 1) NotificationSlotAction.REPEAT else NotificationSlotAction.SHUFFLE
        return NotificationSlotAction.fromKey(prefs(context).getString(key, null), fallback)
    }

    fun setNotificationSlot(context: Context, slot: Int, value: NotificationSlotAction) {
        val key = if (slot == 1) KEY_NOTIFICATION_SLOT_1 else KEY_NOTIFICATION_SLOT_2
        prefs(context).edit { putString(key, value.key) }
    }

    // ── Visualizador ─────────────────────────────────────────────────────────────────────

    fun visualizerEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VISUALIZER_ENABLED, false)

    fun setVisualizerEnabled(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_VISUALIZER_ENABLED, value) }

    fun visualizerStyle(context: Context): VisualizerLookStyle =
        VisualizerLookStyle.fromKey(prefs(context).getString(KEY_VISUALIZER_STYLE, null))

    fun setVisualizerStyle(context: Context, value: VisualizerLookStyle) =
        prefs(context).edit { putString(KEY_VISUALIZER_STYLE, value.key) }

    fun visualizerPlacement(context: Context): VisualizerPlacement =
        VisualizerPlacement.fromKey(prefs(context).getString(KEY_VISUALIZER_PLACEMENT, null))

    fun setVisualizerPlacement(context: Context, value: VisualizerPlacement) =
        prefs(context).edit { putString(KEY_VISUALIZER_PLACEMENT, value.key) }

    fun visualizerColor(context: Context): VisualizerColorSource =
        VisualizerColorSource.fromKey(prefs(context).getString(KEY_VISUALIZER_COLOR, null))

    fun setVisualizerColor(context: Context, value: VisualizerColorSource) =
        prefs(context).edit { putString(KEY_VISUALIZER_COLOR, value.key) }

    /** 10..100. */
    fun visualizerIntensity(context: Context): Int =
        prefs(context).getInt(KEY_VISUALIZER_INTENSITY, 75).coerceIn(10, 100)

    fun setVisualizerIntensity(context: Context, value: Int) =
        prefs(context).edit { putInt(KEY_VISUALIZER_INTENSITY, value.coerceIn(10, 100)) }

    fun visualizerBands(context: Context): Int =
        prefs(context).getInt(KEY_VISUALIZER_BANDS, 32).let { if (it in BAND_OPTIONS) it else 32 }

    fun setVisualizerBands(context: Context, value: Int) =
        prefs(context).edit { putInt(KEY_VISUALIZER_BANDS, if (value in BAND_OPTIONS) value else 32) }

    val BAND_OPTIONS = listOf(16, 24, 32, 48)

    // ── Temas propios ────────────────────────────────────────────────────────────────────

    fun vinylSpeed(context: Context): VinylSpeed =
        VinylSpeed.fromKey(prefs(context).getString(KEY_VINYL_SPEED, null))

    fun setVinylSpeed(context: Context, value: VinylSpeed) =
        prefs(context).edit { putString(KEY_VINYL_SPEED, value.key) }

    fun vinylScratch(context: Context): Boolean =
        prefs(context).getBoolean(KEY_VINYL_SCRATCH, true)

    fun setVinylScratch(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_VINYL_SCRATCH, value) }

    fun studioBreathe(context: Context): Boolean =
        prefs(context).getBoolean(KEY_STUDIO_BREATHE, true)

    fun setStudioBreathe(context: Context, value: Boolean) =
        prefs(context).edit { putBoolean(KEY_STUDIO_BREATHE, value) }
}

/** Estilo visual de la notificación de reproducción. */
enum class NotificationLookStyle(val key: String) {
    /** Vistas propias originales de Retro Music (comportamiento previo, por defecto). */
    RETRO("retro"),
    /** Plantilla multimedia del sistema, sin vistas propias (la más integrada en Android 13+). */
    SYSTEM("system"),
    /** Tarjeta con portada grande, color tonal, progreso y favorito. */
    COVER("cover"),
    /** Una línea: título, artista y controles mínimos, sin portada. */
    MINIMAL("minimal");

    /** Usa RemoteViews propias. */
    val usesCustomViews: Boolean get() = this != SYSTEM

    /** Usa los layouts propios de «Estudio de apariencia» (no los originales). */
    val usesLookLayouts: Boolean get() = this == COVER || this == MINIMAL

    companion object {
        fun fromKey(key: String?): NotificationLookStyle = values().firstOrNull { it.key == key } ?: RETRO
    }
}

/** Color de fondo de las notificaciones propias. */
enum class NotificationTone(val key: String) {
    THEME("theme"),
    COVER("cover"),
    NEUTRAL("neutral");

    companion object {
        fun fromKey(key: String?): NotificationTone = values().firstOrNull { it.key == key } ?: THEME
    }
}

/** Botones extra que la sesión multimedia publica (Android 13+ los muestra en el reproductor del sistema). */
enum class NotificationSlotAction(val key: String) {
    REPEAT("repeat"),
    SHUFFLE("shuffle"),
    FAVORITE("favorite"),
    REWIND_10("rewind_10"),
    FORWARD_10("forward_10"),
    CLOSE("close"),
    NONE("none");

    companion object {
        fun fromKey(key: String?, fallback: NotificationSlotAction): NotificationSlotAction =
            values().firstOrNull { it.key == key } ?: fallback
    }
}

enum class VisualizerLookStyle(val key: String) {
    BARS("bars"),
    MIRROR("mirror"),
    WAVE("wave"),
    DOTS("dots"),
    LINE("line");

    companion object {
        fun fromKey(key: String?): VisualizerLookStyle = values().firstOrNull { it.key == key } ?: BARS
    }
}

enum class VisualizerPlacement(val key: String) {
    /** Franja inferior sobre la portada. */
    COVER_BOTTOM("cover_bottom"),
    /** Toda la portada, con menor opacidad. */
    COVER_FULL("cover_full");

    companion object {
        fun fromKey(key: String?): VisualizerPlacement = values().firstOrNull { it.key == key } ?: COVER_BOTTOM
    }
}

enum class VisualizerColorSource(val key: String) {
    ACCENT("accent"),
    COVER("cover"),
    MONO("mono");

    companion object {
        fun fromKey(key: String?): VisualizerColorSource = values().firstOrNull { it.key == key } ?: ACCENT
    }
}

/** Velocidad de giro del disco en el tema Vinilo. */
enum class VinylSpeed(val key: String, val secondsPerTurn: Float) {
    CALM("calm", 6f),
    RPM_33("rpm33", 1.8f),
    RPM_45("rpm45", 1.33f);

    companion object {
        fun fromKey(key: String?): VinylSpeed = values().firstOrNull { it.key == key } ?: CALM
    }
}
