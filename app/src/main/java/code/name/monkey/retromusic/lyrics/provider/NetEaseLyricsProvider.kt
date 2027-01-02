package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.lyrics.LyricsFormats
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
class NetEaseLyricsProvider(
    private val service: NetEaseLyricsService,
    /**
     * B5 — Búsqueda que funciona fuera de China (`search/get` con duración). Solo se activa
     * con el cliente real; los servicios falsos de los tests siguen el camino histórico.
     */
    private val ext: NetEaseExtService? = null
) : LyricsProvider {

    /**
     * Cliente real de producción (servicio NetEase + búsqueda por duración).
     * No se usa como default de parámetro para no instanciar OkHttp al inyectar
     * un servicio falso en tests JVM puros.
     */
    constructor() : this(NetEaseLyricsService(), NetEaseExtService())

    override suspend fun fetch(
        song: Song,
        artistName: String,
        trackName: String,
        albumName: String?,
        durationSec: Int?
    ): LyricsResult = withContext(Dispatchers.IO) {
        val songId = try {
            findSongIdByDuration(artistName, trackName, durationSec)
                ?: findSongId(artistName, trackName, albumName)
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

        // B5 (fix 28-dic): `lrc` es la letra ORIGINAL sincronizada y `tlyric` la TRADUCCIÓN.
        // Antes la traducción se guardaba como «synced» y la original LRC como «plain».
        val original = NetEaseLrcCleaner.clean(response.lrc?.lyric)
        val isSynced = original != null && LyricsFormats.parseLrc(original).isNotEmpty()
        val plain = when {
            original == null -> null
            isSynced -> LyricsFormats.toPlain(original).takeIf { it.isNotBlank() }
            else -> original
        }
        val synced = if (isSynced) original else null
        val translation = NetEaseLrcCleaner.clean(response.tlyric?.lyric)

        when {
            plain != null || synced != null ->
                LyricsResult(plain = plain, synced = synced, source = LyricsSource.NETEASE, translation = translation)
            else -> LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }
    }

    /** B5 — Busca con `search/get` y exige duración compatible (±3 s) cuando se conoce. */
    private suspend fun findSongIdByDuration(artistName: String, trackName: String, durationSec: Int?): Long? {
        val client = ext ?: return null
        if (trackName.isBlank()) return null
        val songs = runCatching { client.search("$trackName $artistName".trim()) }.getOrNull()
            ?.result?.songs.orEmpty()
        val compatible = songs.filter { s ->
            val d = s.duration
            durationSec == null || durationSec <= 0 || d == null || kotlin.math.abs(d / 1000.0 - durationSec) <= 3.0
        }
        return compatible.firstOrNull { c ->
            titleMatches(trackName, c.name) && (artistName.isBlank() || artistMatches(artistName, c.artists))
        }?.id ?: compatible.firstOrNull { c -> titleMatches(trackName, c.name) }?.id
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
        val queries = mutableListOf<String>()
        if (trackName.isNotBlank() && artistName.isNotBlank()) {
            queries.add("$trackName $artistName")
        }
        if (trackName.isNotBlank() && artistName.isNotBlank() && albumName?.isNotBlank() == true) {
            queries.add("$trackName $artistName $albumName")
        }
        if (trackName.isNotBlank()) {
            queries.add(trackName)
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
            val g = normalize(a.name?.toString())
            w == g || w.contains(g) || g.contains(w)
        }
    }

    private fun normalize(value: String?): String {
        return value?.lowercase()?.trim() ?: ""
    }

    companion object {
        private const val NETEASE_CODE_SUCCESS = 200
    }
}
