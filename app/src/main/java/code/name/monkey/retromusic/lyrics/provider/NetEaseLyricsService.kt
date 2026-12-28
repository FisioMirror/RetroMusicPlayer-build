package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.network.withNetworkPolicy
import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit
import code.name.monkey.retromusic.network.HttpClientProvider

/**
 * B5 — Servicio HTTP de NetEase Music para letras (fallback opt-in).
 *
 * Endpoints públicos (sin API key, sin login):
 *   GET https://music.163.com/api/song/lyric?id=<songId>&lv=-1&tv=-1&kv=1
 *   GET https://music.163.com/api/search/get/web?s=<query>&type=1&limit=10&offset=0&total=true
 *
 * El endpoint de búsqueda devuelve `result.songs[].id` (el songId de NetEase), que casi nunca
 * coincide con el `id` interno de RetroMusicPlayer, por eso se busca por metadatos
 * (título/artista/álbum) antes de pedir la letra.
 *
 * Devuelve JSON con `lrc.lyric` (letra original LRC) y `tlyric.lyric` (traducción, puede faltar).
 * No hay control del idioma de destino de la traducción.
 *
 * Riesgo: reverse-engineered, cambios de API sin aviso, rate limiting 429.
 * Usar solo como fallback detrás de opt-in del usuario.
 *
 * El cliente OkHttp/Retrofit se crea UNA sola vez (singleton perezoso) y se reusa en todas las
 * llamadas, en lugar de reconstruirse por cada petición (evita agotar sockets y descriptors).
 */
interface NetEaseLyricsService {

    @GET("song/lyric")
    suspend fun getLyric(
        @Query("id") songId: String,
        @Query("lv") lv: String = "-1",
        @Query("tv") tv: String = "-1",
        @Query("kv") kv: String = "1"
    ): NetEaseLyricResponse

    /** Busca canciones por texto y devuelve los candidatos con su songId de NetEase. */
    @GET("search/get/web")
    suspend fun searchSong(
        @Query("s") query: String,
        @Query("type") type: String = "1",
        @Query("limit") limit: String = "10",
        @Query("offset") offset: String = "0",
        @Query("total") total: String = "true"
    ): NetEaseSearchResponse

    companion object {
        private const val BASE_URL = "https://music.163.com/api/"

        /** Cliente compartido: se crea la primera vez que se invoca el servicio y se reusa. */
        private val instance: NetEaseLyricsService by lazy {
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            Retrofit.Builder()
                .baseUrl(BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(NetEaseLyricsService::class.java)
        }

        operator fun invoke(): NetEaseLyricsService = instance
    }
}

/** Respuesta de NetEase /api/song/lyric. */
data class NetEaseLyricResponse(
    @SerializedName("code") val code: Int = -1,
    @SerializedName("lrc") val lrc: NetEaseLrc? = null,
    @SerializedName("tlyric") val tlyric: NetEaseLrc? = null
)

data class NetEaseLrc(
    @SerializedName("lyric") val lyric: String? = null
)

/** Respuesta de NetEase /api/search/get/web. */
data class NetEaseSearchResponse(
    @SerializedName("result") val result: NetEaseSearchResult? = null
)

data class NetEaseSearchResult(
    @SerializedName("songs") val songs: List<NetEaseSong>? = null
)

data class NetEaseSong(
    @SerializedName("id") val id: Long? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("artists") val artists: List<NetEaseArtist>? = null,
    @SerializedName("album") val album: NetEaseAlbum? = null
)

data class NetEaseArtist(
    @SerializedName("name") val name: String? = null
)

data class NetEaseAlbum(
    @SerializedName("name") val name: String? = null
)

/** Código de éxito de NetEase. */
private const val NETEASE_CODE_SUCCESS = 200
