package code.name.monkey.retromusic.service

import android.content.Context
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import code.name.monkey.retromusic.extensions.albumArtUri
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.forExternalPresentation

class PersistentStorage(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun saveSong(song: Song) {
        val presented = song.forExternalPresentation(appContext)
        val exposeRealMetadata = presented === song
        prefs.edit {
            putLong("song_id", if (exposeRealMetadata) song.id else 0L)
            putString("song_title", presented.title)
            putString("song_artist", presented.artistName)
            putString("song_cover", if (exposeRealMetadata) song.albumArtUri.toString() else "")
        }
    }

    fun recentSong(): MediaBrowserCompat.MediaItem {
        val songId = prefs.getLong("song_id", 0L)
        val cover = prefs.getString("song_cover", "")?.takeIf(String::isNotBlank)?.toUri()
        return MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder()
                .setMediaId(songId.toString())
                .setTitle(prefs.getString("song_title", ""))
                .setSubtitle(prefs.getString("song_artist", ""))
                .setIconUri(cover)
                .build(),
            if (songId == 0L) 0 else MediaBrowserCompat.MediaItem.FLAG_PLAYABLE
        )
    }

    companion object {
        const val PREFERENCES_NAME = "retro_recent"

        @Volatile
        private var instance: PersistentStorage? = null

        fun getInstance(context: Context) =
            instance ?: synchronized(this) {
                instance ?: PersistentStorage(context).also { instance = it }
            }
    }
}