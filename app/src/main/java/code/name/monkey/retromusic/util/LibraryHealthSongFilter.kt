package code.name.monkey.retromusic.util

import android.content.Context
import code.name.monkey.retromusic.model.Song

internal fun filterPublicLibraryHealthSongs(
    songs: List<Song>,
    context: Context
): List<Song> = filterPublicSongs(songs, context)
