package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent

object PlaylistDraftLibraryAdapter {
    fun fromSongs(songs: List<Song>): List<PlaylistDraftSongCandidate> =
        songs.filterNot { it.isVaultContent() }
            .map { song ->
                PlaylistDraftSongCandidate(
                    songId = song.id,
                    title = song.title,
                    artist = song.artistName,
                    album = song.albumName.takeIf(String::isNotBlank),
                    durationSeconds = song.duration.takeIf { it > 0 }?.div(1000L)?.toInt()
                )
            }
            .distinctBy { it.songId }
}
