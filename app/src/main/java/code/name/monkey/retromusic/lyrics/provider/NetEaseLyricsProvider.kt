package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song

/**
 * B5 — Proveedor de letras de respaldo: NetEase Music.
 *
 * Solo se usa si [PreferenceUtil.lyricsNetEaseFallback] está activado (opt-in).
 * Devuelve letra original (`lrc.lyric`) y traducción (`tlyric.lyric`) si las hay.
 *
 * No hardcodea claves: el endpoint es público. Rate limiting y bloqueos regionales
 * son posibles; se degrada a [LyricsSource.NONE] sin lanzar.
 */
class NetEaseLyricsProvider(private val service: NetEaseLyricsService = NetEaseLyricsService()) : LyricsProvider {

    override suspend fun fetch(
        song: Song,
        artistName: String,
        trackName: String,
        albumName: String?,
        durationSec: Int?
    ): LyricsResult {
        val response: NetEaseLyricResponse = try {
            service.getLyric(songId = song.id.toString())
        } catch (e: Exception) {
            return LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        if (response.code != 200) {
            return LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        val plain = response.lrc?.lyric?.takeIf { it.isNotBlank() }
        val synced = response.tlyric?.lyric?.takeIf { it.isNotBlank() }

        return when {
            plain != null || synced != null ->
                LyricsResult(plain = plain, synced = synced, source = LyricsSource.NETEASE)
            else -> LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }
    }
}
