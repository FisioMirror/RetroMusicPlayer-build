package code.name.monkey.retromusic.lyrics.provider

import android.content.Context
import code.name.monkey.retromusic.lyrics.LyricsFormats
import code.name.monkey.retromusic.lyrics.LyricsfileParser
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.LrclibTrack
import code.name.monkey.retromusic.network.withNetworkPolicy
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.isPublicSongPath
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit
import code.name.monkey.retromusic.network.HttpClientProvider

private const val LRCLIB_BASE = "https://lrclib.net/"
/** LRCLIB pide nombre, versión y enlace del cliente (docs, dic-2026). */
const val LYRICS_USER_AGENT = "RetroMusicPlayer-build/1.0 (https://github.com/FisioMirror/RetroMusicPlayer-build)"

/** Resumen de `/api/v2/search` (beta): sin texto de letra, solo banderas. */
data class LrclibSummary(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("trackName") val trackName: String? = null,
    @SerializedName("artistName") val artistName: String? = null,
    @SerializedName("albumName") val albumName: String? = null,
    @SerializedName("duration") val duration: Double? = null,
    @SerializedName("instrumental") val instrumental: Boolean? = null,
    @SerializedName("hasWordSync") val hasWordSync: Boolean? = null,
    @SerializedName("hasPlainLyrics") val hasPlainLyrics: Boolean? = null,
    @SerializedName("hasSyncedLyrics") val hasSyncedLyrics: Boolean? = null,
    @SerializedName("hasLyricsfile") val hasLyricsfile: Boolean? = null
)

/**
 * B3 — Endpoints de LRCLIB que no están en [code.name.monkey.retromusic.network.LrclibService]:
 * `/api/v2/search` (beta, liviano), `/api/get/{id}` y `/api/get` con `Lrclib-App-Id`.
 * Interfaz aparte para no romper las implementaciones falsas de los tests existentes.
 * El App-Id es público (docs de LRCLIB: «safe to ship in a client»); lo carga el usuario.
 */
interface LrclibV2Service {

    @GET("api/v2/search")
    suspend fun search(
        @Query("track_name") trackName: String?,
        @Query("artist_name") artistName: String?,
        @Query("album_name") albumName: String?,
        @Query("q") query: String?,
        @Header("Lrclib-App-Id") appId: String?
    ): List<LrclibSummary>

    @GET("api/get/{id}")
    suspend fun getById(
        @Path("id") id: Long,
        @Header("Lrclib-App-Id") appId: String?
    ): LrclibTrack

    @GET("api/get")
    suspend fun get(
        @Query("artist_name") artistName: String,
        @Query("track_name") trackName: String,
        @Query("album_name") albumName: String?,
        @Query("duration") duration: Int?,
        @Header("Lrclib-App-Id") appId: String?
    ): LrclibTrack

    companion object {
        private val instance: LrclibV2Service by lazy {
            val ua = Interceptor { chain ->
                chain.proceed(chain.request().newBuilder().header("User-Agent", LYRICS_USER_AGENT).build())
            }
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(ua)
                .build()
            Retrofit.Builder()
                .baseUrl(LRCLIB_BASE)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(LrclibV2Service::class.java)
        }

        operator fun invoke(): LrclibV2Service = instance
    }
}

data class NetEaseSongV2(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("artists") val artists: List<NetEaseArtist>? = null,
    @SerializedName("album") val album: NetEaseAlbum? = null,
    @SerializedName("duration") val duration: Long? = null
)

data class NetEaseSearchResultV2(@SerializedName("songs") val songs: List<NetEaseSongV2>? = null)

data class NetEaseSearchResponseV2(@SerializedName("result") val result: NetEaseSearchResultV2? = null)

data class NetEaseLyricFull(
    @SerializedName("code") val code: Int? = null,
    @SerializedName("lrc") val lrc: NetEaseLrc? = null,
    @SerializedName("tlyric") val tlyric: NetEaseLrc? = null,
    @SerializedName("romalrc") val romalrc: NetEaseLrc? = null
)

/**
 * B5 — Endpoints de NetEase verificados desde fuera de China (28-dic-2026, IP en NL):
 * `search/get/web` devuelve `result` cifrado (cadena hex) y rompe el parseo, mientras que
 * `search/get` sigue devolviendo JSON con `duration`. `song/lyric` con `rv=-1` agrega
 * `romalrc` (romanización, incluso de kanji) además de `tlyric` (traducción, casi siempre al chino).
 */
interface NetEaseExtService {

    @GET("search/get")
    suspend fun search(
        @Query("s") query: String,
        @Query("type") type: String = "1",
        @Query("limit") limit: String = "10"
    ): NetEaseSearchResponseV2

    @GET("song/lyric")
    suspend fun lyric(
        @Query("id") id: String,
        @Query("lv") lv: String = "-1",
        @Query("tv") tv: String = "-1",
        @Query("rv") rv: String = "-1",
        @Query("kv") kv: String = "-1"
    ): NetEaseLyricFull

    companion object {
        private val instance: NetEaseExtService by lazy {
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            Retrofit.Builder()
                .baseUrl("https://music.163.com/api/")
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(NetEaseExtService::class.java)
        }

        operator fun invoke(): NetEaseExtService = instance
    }
}

/** Limpieza de LRC de NetEase: créditos («作词 : …») y aviso de instrumental. */
object NetEaseLrcCleaner {
    private val CREDIT = Regex("""^\[[^\]]*]\s*(作词|作曲|编曲|制作人|混音|母带|和声|吉他|贝斯|鼓|词|曲|lyrics|composer|producer)\s*[:：].*$""", RegexOption.IGNORE_CASE)
    private val INSTRUMENTAL = Regex("""纯音乐，?请(欣赏|您欣赏)""")

    fun isInstrumental(lrc: String?): Boolean = lrc != null && INSTRUMENTAL.containsMatchIn(lrc)

    fun clean(lrc: String?): String? {
        if (lrc.isNullOrBlank()) return null
        val out = lrc.lines().filterNot { CREDIT.matches(it.trim()) }.joinToString("\n").trim()
        return out.ifBlank { null }
    }
}

/**
 * B3/B5 — Búsqueda de candidatas y resolución de la letra elegida.
 *
 * Respeta los mismos cortes que [LyricsOrchestrator]: baúl (tipo/ID y ruta canónica, fallo
 * cerrado), `lyrics_remote_enabled`, corte global de red y opt-in de NetEase.
 */
class LyricsRemoteSearch(
    private val remoteEnabled: Boolean,
    private val networkEnabled: Boolean,
    private val neteaseEnabled: Boolean,
    private val appId: String? = null,
    private val context: Context? = null,
    private val lrclib: LrclibV2Service = LrclibV2Service(),
    private val netease: NetEaseExtService = NetEaseExtService()
) {

    fun isBlocked(song: Song): Boolean {
        if (song.isVaultContent() || !remoteEnabled || !networkEnabled) return true
        val ctx = context ?: return true
        return !isPublicSongPath(ctx, song.data)
    }

    private val cleanAppId: String? get() = appId?.trim()?.takeIf { it.isNotEmpty() }

    /** Busca en LRCLIB v2 (y NetEase si está activado) y ordena con [LyricsCandidateRanker]. */
    suspend fun searchCandidates(
        song: Song,
        title: String,
        artist: String,
        album: String?,
        durationSec: Int?,
        toleranceSec: Int = LyricsCandidateRanker.DEFAULT_TOLERANCE_SEC,
        includeMismatched: Boolean = false
    ): List<RankedCandidate> = withContext(Dispatchers.IO) {
        if (isBlocked(song) || title.isBlank()) return@withContext emptyList()
        val out = ArrayList<LyricsCandidate>()
        val structured = runCatching {
            lrclib.search(title, artist.takeIf { it.isNotBlank() }, null, null, cleanAppId)
        }.getOrNull().orEmpty()
        val loose = if (structured.size < 3) runCatching {
            lrclib.search(null, null, null, "$title $artist".trim(), cleanAppId)
        }.getOrNull().orEmpty() else emptyList()
        (structured + loose).forEach { s ->
            val id = s.id ?: return@forEach
            out += LyricsCandidate(
                source = LyricsSource.LRCLIB,
                remoteId = id,
                trackName = s.trackName.orEmpty(),
                artistName = s.artistName.orEmpty(),
                albumName = s.albumName,
                durationSec = s.duration,
                hasPlain = s.hasPlainLyrics == true,
                hasSynced = s.hasSyncedLyrics == true,
                hasWordSync = s.hasWordSync == true,
                instrumental = s.instrumental == true
            )
        }
        if (neteaseEnabled) out += neteaseCandidates(title, artist)
        LyricsCandidateRanker.rank(out, title, artist, album, durationSec, toleranceSec, !includeMismatched)
    }

    private suspend fun neteaseCandidates(title: String, artist: String): List<LyricsCandidate> {
        val response = runCatching { netease.search("$title $artist".trim()) }.getOrNull()
        return response?.result?.songs.orEmpty().mapNotNull { s ->
            val id = s.id ?: return@mapNotNull null
            LyricsCandidate(
                source = LyricsSource.NETEASE,
                remoteId = id,
                trackName = s.name.orEmpty(),
                artistName = s.artists.orEmpty().mapNotNull { it.name }.joinToString(", "),
                albumName = s.album?.name,
                durationSec = s.duration?.let { it / 1000.0 },
                hasPlain = true,
                hasSynced = true,
                hasWordSync = false,
                instrumental = false
            )
        }
    }

    /** Descarga el texto de la candidata elegida. */
    suspend fun resolve(candidate: LyricsCandidate): ResolvedLyrics? = withContext(Dispatchers.IO) {
        when (candidate.source) {
            LyricsSource.LRCLIB -> runCatching { lrclib.getById(candidate.remoteId, cleanAppId) }
                .getOrNull()?.let { fromLrclib(it) }
            LyricsSource.NETEASE -> resolveNetEase(candidate.remoteId, candidate.durationSec)
            LyricsSource.NONE -> null
        }
    }

    private suspend fun resolveNetEase(id: Long, durationSec: Double?): ResolvedLyrics? {
        val full = runCatching { netease.lyric(id.toString()) }.getOrNull() ?: return null
        if (full.code != null && full.code != 200) return null
        val raw = full.lrc?.lyric
        if (NetEaseLrcCleaner.isInstrumental(raw)) {
            return ResolvedLyrics(LyricsSource.NETEASE, id, "[Instrumental]", null, false, instrumental = true)
        }
        val lrc = NetEaseLrcCleaner.clean(raw) ?: return null
        val synced = lrc.takeIf { LyricsFormats.parseLrc(it).isNotEmpty() }
        return ResolvedLyrics(
            source = LyricsSource.NETEASE,
            remoteId = id,
            plain = LyricsFormats.toPlain(lrc),
            synced = synced,
            wordSynced = false,
            translation = NetEaseLrcCleaner.clean(full.tlyric?.lyric),
            romanized = NetEaseLrcCleaner.clean(full.romalrc?.lyric),
            durationSec = durationSec
        )
    }

    /** Convierte un registro v1 de LRCLIB; prefiere el Lyricsfile si trae tiempos por palabra. */
    fun fromLrclib(track: LrclibTrack): ResolvedLyrics? {
        val plain = track.plainLyrics?.takeIf { it.isNotBlank() }
        var synced = track.syncedLyrics?.takeIf { it.isNotBlank() }
        var word = false
        val lf = track.lyricsfile
        if (!lf.isNullOrBlank() && (track.hasWordSync || lf.contains("words:"))) {
            val lines = LyricsfileParser.parse(lf)
            if (LyricsFormats.hasWordSync(lines)) {
                synced = LyricsFormats.toLrc(lines, withWords = true)
                word = true
            }
        }
        if (track.instrumental && plain == null && synced == null) {
            return ResolvedLyrics(LyricsSource.LRCLIB, track.id, "[Instrumental]", null, false, true, durationSec = track.duration)
        }
        if (plain == null && synced == null) return null
        return ResolvedLyrics(
            source = LyricsSource.LRCLIB,
            remoteId = track.id,
            plain = plain ?: synced?.let { LyricsFormats.toPlain(it) },
            synced = synced,
            wordSynced = word,
            durationSec = track.duration
        )
    }

    /**
     * Mejor letra automática: `/api/get` exacto (con duración), luego la mejor candidata dentro
     * de la tolerancia y, si está activado, NetEase. Nunca lanza.
     */
    suspend fun fetchBest(
        song: Song,
        title: String,
        artist: String,
        album: String?,
        durationSec: Int?,
        toleranceSec: Int = LyricsCandidateRanker.DEFAULT_TOLERANCE_SEC
    ): ResolvedLyrics? = withContext(Dispatchers.IO) {
        if (isBlocked(song) || title.isBlank()) return@withContext null
        val exact = runCatching {
            lrclib.get(artist, title, album, durationSec?.takeIf { it in 1..3600 }, cleanAppId)
        }.getOrNull()?.let { fromLrclib(it) }
        if (exact != null && exact.synced != null) return@withContext exact
        val ranked = searchCandidates(song, title, artist, album, durationSec, toleranceSec)
        for (r in ranked.take(3)) {
            if (!r.candidate.hasSynced && !r.candidate.hasPlain && r.candidate.source == LyricsSource.LRCLIB) continue
            val resolved = resolve(r.candidate) ?: continue
            if (resolved.synced != null || exact == null) return@withContext resolved
        }
        exact
    }
}
