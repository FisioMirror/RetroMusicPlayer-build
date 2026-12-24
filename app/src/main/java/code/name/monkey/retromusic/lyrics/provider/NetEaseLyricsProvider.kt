package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * B5 — Proveedor de letras de respaldo: NetEase Music.
 *
 * Solo se usa si [PreferenceUtil.lyricsNetEaseFallback] está activado (opt-in).
 * Busca el songId de NetEase por metadatos (título/artista/álbum) en vez de usar el
 * `id` interno de RetroMusicPlayer (casi nunca coincide con el catálogo de NetEase).
 *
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
    ): LyricsResult = withContext(Dispatchers.IO) {
        val songId = try {
            findSongId(artistName, trackName, albumName)
        } catch (e: Exception) {
            return@withContext LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        if (songId == null) {
            return@withContext LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        val response: NetEaseLyricResponse = try {
            service.getLyric(songId = songId.toString())
        } catch (e: Exception) {
            return@withContext LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        if (response.code != NETEASE_CODE_SUCCESS) {
            return@withContext LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        val plain = response.lrc?.lyric?.takeIf { it.isNotBlank() }
        val synced = response.tlyric?.lyric?.takeIf { it.isNotBlank() }

        when {
            plain != null || synced != null ->
                LyricsResult(plain = plain, synced = synced, source = LyricsSource.NETEASE)
            else -> LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }
    }

    /**
     * Busca el songId de NetEase por metadatos. Intenta combinaciones progresivas:
     * 1) «título artista»
     * 2) «título artista álbum»
     * 3) solo «título»
     *
     * Devuelve el primer resultado cuyo título/artista coincidan razonablemente,
     * o el primer candidato si no hay forma de discriminar.
     */
    private suspend fun findSongId(
        artistName: String,
        trackName: String,
        albumName: String?
    ): Long? = withContext(Dispatchers.IO) {
        val queries = buildList<String>()
        if (trackName.isNotBlank() && artistName.isNotBlank()) {
            queries += "$trackName $artistName"
        }
        if (trackName.isNotBlank() && artistName.isNotBlank() && albumName?.isNotBlank() == true) {
            queries += "$trackName $artistName $albumName"
        }
        if (trackName.isNotBlank()) {
            queries += trackName
        }

        var found: Long? = null
        for (query in queries) {
            if (found != null) break
            val response = try {
                service.searchSong(query = query)
            } catch (e: Exception) {
                null
            }
            val songs = response?.result?.songs ?: emptyList()
            found = songs.firstOrNull { candidate ->
                titleMatches(trackName, candidate.name) &&
                    (artistName.isBlank() || artistMatches(artistName, candidate.artists))
            }?.id
                ?: songs.firstOrNull { candidate -> titleMatches(trackName, candidate.name) }?.id
                ?: songs.firstOrNull()?.id
        }
        found
    }

    private fun titleMatches(wanted: String?, got: String?): Boolean {
        if (wanted.isNullOrBlank() || got.isNullOrBlank()) return false
        val w = normalize(wanted)
        val g = normalize(got)
        return w == g || w.contains(g) || g.contains(w)
    }

    private fun artistMatches(wanted: String?, artists: List<NetEaseArtist>?): Boolean {
        if (wanted.isNullOrBlank() || artists.isNullOrEmpty()) return false
        val w = normalize(wanted)
        return artists.any { a ->
            val g = normalize(a.name?.toString()) ?: return@any false
            w == g || w.contains(g) || g.contains(w)
        }
    }

    private fun normalize(value: String?): String? {
        if (value == null) return null
        return value.lowercase().trim()
    }

    companion object {
        private const val NETEASE_CODE_SUCCESS = 200
    }
}
