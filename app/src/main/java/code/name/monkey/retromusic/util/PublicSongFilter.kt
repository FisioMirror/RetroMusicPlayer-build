package code.name.monkey.retromusic.util

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import java.io.File

internal fun filterPublicSongs(
    songs: List<Song>,
    context: Context
): List<Song> = songs.filterNot { song ->
    try {
        song.isVaultContent(context) || !isPublicSongPath(context, song.data)
    } catch (_: Exception) {
        true
    }
}

internal fun isPublicSongPath(context: Context, path: String?): Boolean {
    if (path.isNullOrBlank()) return false
    return try {
        val root = File(context.applicationContext.filesDir, "vault").canonicalFile
        val candidate = File(path).canonicalFile
        val insideVault = candidate.path == root.path ||
            candidate.path.startsWith(root.path + File.separator)
        !insideVault
    } catch (_: Exception) {
        false
    }
}
