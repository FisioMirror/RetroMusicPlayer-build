package code.name.monkey.retromusic.extensions

import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.session.MediaSessionCompat.QueueItem
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.util.MusicUtil

val Song.uri get() = MusicUtil.getSongFileUri(songId = id)

val Song.albumArtUri get() = MusicUtil.getMediaStoreAlbumCoverUri(albumId)

fun ArrayList<Song>.toMediaSessionQueue(
    privateTrackTitle: String,
    privateTrackSubtitle: String = ""
): List<QueueItem> {
    return map { song ->
        val isPrivate = song is VaultSong
        val mediaDescription = MediaDescriptionCompat.Builder()
            .setMediaId(song.id.toString())
            .setTitle(if (isPrivate) privateTrackTitle else song.title)
            .setSubtitle(if (isPrivate) privateTrackSubtitle else song.artistName)
            .setIconUri(if (isPrivate) null else song.albumArtUri)
            .build()
        QueueItem(mediaDescription, song.hashCode().toLong())
    }
}
