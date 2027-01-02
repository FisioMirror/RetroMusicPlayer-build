package code.name.monkey.retromusic.service.staging

import code.name.monkey.retromusic.model.Song

object PlaylistDraftImportPolicy {
    fun resolveSongs(
        selected: List<PlaylistDraftTrack>,
        librarySongs: List<Song>,
        isVault: (Song) -> Boolean
    ): List<Song>? {
        if (selected.isEmpty()) return null
        if (selected.any { it.status != PlaylistDraftStatus.MATCHED || it.matchedSongId == null }) {
            return null
        }
        val songs = selected.mapNotNull { track ->
            librarySongs.firstOrNull { it.id == track.matchedSongId }
        }
        if (songs.size != selected.size) return null
        val hasPrivateSong = try {
            songs.any(isVault)
        } catch (_: Exception) {
            true
        }
        if (hasPrivateSong) return null
        return songs
    }
}
