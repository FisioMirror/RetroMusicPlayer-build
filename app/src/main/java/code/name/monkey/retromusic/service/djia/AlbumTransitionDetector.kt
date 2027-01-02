package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song

enum class AlbumTransition {
    CONTINUOUS_ALBUM,
    ALBUM_OPENING,
    ALBUM_ENDING,
    ALBUM_TRANSITION,
    SPECIAL_MIX,
    SINGLE
}

object AlbumTransitionDetector {
    fun classify(
        current: Song?,
        next: Song?,
        currentAlbumTrackCount: Int? = null
    ): AlbumTransition {
        if (current == null || next == null || current == Song.emptySong || next == Song.emptySong) {
            return AlbumTransition.SINGLE
        }
        if (isSpecialMix(current) || isSpecialMix(next)) return AlbumTransition.SPECIAL_MIX
        val sameAlbum = current.albumId == next.albumId && current.albumId > 0L
        if (sameAlbum && current.trackNumber > 0 && next.trackNumber == current.trackNumber + 1) {
            return AlbumTransition.CONTINUOUS_ALBUM
        }
        if (!sameAlbum && next.trackNumber == 1) return AlbumTransition.ALBUM_OPENING
        if (!sameAlbum && currentAlbumTrackCount != null && currentAlbumTrackCount > 0 &&
            current.trackNumber >= currentAlbumTrackCount
        ) {
            return AlbumTransition.ALBUM_ENDING
        }
        return AlbumTransition.ALBUM_TRANSITION
    }

    fun shouldCrossfade(current: Song, next: Song): Boolean =
        shouldCrossfade(current, next, currentAlbumTrackCount = null)

    fun shouldCrossfade(
        current: Song,
        next: Song,
        currentAlbumTrackCount: Int?
    ): Boolean = when (classify(current, next, currentAlbumTrackCount)) {
        AlbumTransition.CONTINUOUS_ALBUM,
        AlbumTransition.SPECIAL_MIX -> false
        AlbumTransition.SINGLE,
        AlbumTransition.ALBUM_OPENING,
        AlbumTransition.ALBUM_ENDING,
        AlbumTransition.ALBUM_TRANSITION -> true
    }

    private fun isSpecialMix(song: Song): Boolean {
        val text = " ${song.albumName} ${song.title} ".lowercase()
        return listOf(
            " live ", " en vivo ", "directo", "dj set", "dj mix",
            "continuous mix", "mixed", "megamix", "concept", "conceptual",
            " full album ", "álbum completo", "album completo"
        ).any(text::contains)
    }
}
