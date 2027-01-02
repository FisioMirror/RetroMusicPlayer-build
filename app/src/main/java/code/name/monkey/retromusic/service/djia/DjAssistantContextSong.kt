package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent

fun DjAssistantContextStore.updateSong(
    song: Song,
    privateTitle: String,
    privateSubtitle: String
) {
    val isVault = song.isVaultContent()
    update { context ->
        context.copy(
            currentTrack = if (song.id == -1L) {
                null
            } else {
                DjTrackContext(
                    id = song.id,
                    title = if (isVault) privateTitle else song.title,
                    artist = if (isVault) privateSubtitle else song.artistName,
                    isVault = isVault
                )
            }
        )
    }
}
