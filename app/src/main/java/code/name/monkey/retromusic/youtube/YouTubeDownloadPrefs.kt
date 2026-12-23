package code.name.monkey.retromusic.youtube

import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * Preferencias para la descarga de YouTube (PoC).
 *
 * Todas son opt-in y default OFF. Ninguna clave de API se hardcodea.
 */
object YouTubeDownloadPrefs {

    /** Si la función de descarga de YouTube está habilitada. */
    val youtubeDownloadEnabled: Boolean
        get() = PreferenceUtil.sharedPreferences.getBoolean("youtube_download_enabled", false)

    /** Calidad de audio por defecto para descargas. */
    val youtubeDownloadQuality: AudioQuality
        get() {
            val key = PreferenceUtil.sharedPreferences.getString("youtube_download_quality", "MEDIUM")
            return AudioQuality.values().firstOrNull { it.name == key } ?: AudioQuality.MEDIUM
        }

    /** Carpeta de destino de descargas (null = directorio privado de la app). */
    val youtubeDownloadFolder: String?
        get() = PreferenceUtil.sharedPreferences.getString("youtube_download_folder", null)
}
