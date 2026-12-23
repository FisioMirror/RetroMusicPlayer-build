package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.network.LrclibTrack

/**
 * B5 — Proveedor de letras primario: LRCLIB (https://lrclib.net, sin API key).
 *
 * Reusa [LrclibService] existente. Devuelve `plainLyrics` y `syncedLyrics` de LRCLIB.
 * Si LRCLIB no encuentra coincidencia, devuelve [LyricsSource.NONE] (el llamador
 * puede probar el fallback NetEase).
 *
 * No hardcodea App-Id: se inyecta si se provee, de lo contrario LRCLIB funciona
 * sin ella (con rate limit más bajo).
 */
class LrclibLyricsProvider(private val service: LrclibService = LrclibService()) : LyricsProvider {

    override suspend fun fetch(
        song: Song,
        artistName: String,
        trackName: String,
        albumName: String?,
        durationSec: Int?
    ): LyricsResult {
        val track: LrclibTrack = try {
            service.get(
                artistName = artistName,
                trackName = trackName,
                albumName = albumName,
                duration = durationSec
            )
        } catch (e: Exception) {
            LrclibTrack()
        }

        val plain = track.plainLyrics?.takeIf { it.isNotBlank() }
        val synced = track.syncedLyrics?.takeIf { it.isNotBlank() }

        return when {
            plain != null || synced != null ->
                LyricsResult(plain = plain, synced = synced, source = LyricsSource.LRCLIB)
            else -> LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }
    }
}
