package code.name.monkey.retromusic.youtube

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import code.name.monkey.retromusic.YOUTUBE_DOWNLOAD_ENABLED
import code.name.monkey.retromusic.YOUTUBE_DOWNLOAD_FOLDER
import code.name.monkey.retromusic.util.PreferenceUtil

/**
 * Preferencias para la descarga de YouTube (PoC).
 *
 * Todas son opt-in y default OFF. Ninguna clave de API se hardcodea.
 */
object YouTubeDownloadPrefs {

    /** Si la función de descarga de YouTube está habilitada. */
    val youtubeDownloadEnabled: Boolean
        get() = PreferenceUtil.youtubeDownloadEnabled

    /** Calidad de audio por defecto para descargas. */
    val youtubeDownloadQuality: AudioQuality
        get() {
            val key = PreferenceUtil.youtubeDownloadQuality
            return AudioQuality.values().firstOrNull { it.name == key } ?: AudioQuality.MEDIUM
        }

    /** Carpeta de destino de descargas (null = directorio privado de la app). */
    val youtubeDownloadFolder: String?
        get() = PreferenceUtil.youtubeDownloadFolder

    /** URI SAF de la carpeta elegida, si aplica. */
    val safDownloadFolder: Uri?
        get() = youtubeDownloadFolder
            ?.takeIf { YouTubeDownloadDestination.classify(it) == YouTubeDownloadDestination.Kind.SAF_TREE }
            ?.let(Uri::parse)

    /** true si el usuario eligió una carpeta propia, SAF o path legacy. */
    val hasCustomFolder: Boolean
        get() = YouTubeDownloadDestination.classify(youtubeDownloadFolder) != YouTubeDownloadDestination.Kind.MEDIA_STORE

    fun setDownloadFolder(context: Context, uri: Uri) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(YOUTUBE_DOWNLOAD_FOLDER, uri.toString())
        }
    }

    fun useMediaStore(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putString(YOUTUBE_DOWNLOAD_FOLDER, YouTubeDownloadDestination.MEDIA_STORE_VALUE)
        }
    }

    fun clearDownloadFolder(context: Context) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            remove(YOUTUBE_DOWNLOAD_FOLDER)
        }
    }

    /** N4: opt-in leído con un Context (misma default SharedPreferences que PreferenceUtil). */
    fun isEnabled(context: Context): Boolean =
        PreferenceManager.getDefaultSharedPreferences(context)
            .getBoolean(YOUTUBE_DOWNLOAD_ENABLED, false)

    /** Activa o desactiva el opt-in de descarga de YouTube. */
    fun setEnabled(context: Context, enabled: Boolean) {
        PreferenceManager.getDefaultSharedPreferences(context).edit {
            putBoolean(YOUTUBE_DOWNLOAD_ENABLED, enabled)
        }
    }
}
