package code.name.monkey.retromusic.lyrics.provider

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * B5 — Servicio HTTP de NetEase Music para letras (fallback opt-in).
 *
 * Endpoint público (sin API key, sin login):
 *   GET https://music.163.com/api/song/lyric?id=<songId>&lv=-1&tv=-1&kv=1
 *
 * Devuelve JSON con `lrc.lyric` (letra original LRC) y `tlyric.lyric` (traducción,
 * puede faltar). No hay control del idioma de destino de la traducción.
 *
 * Riesgo: reverse-engineered, cambios de API sin aviso, rate limiting 429.
 * Usar solo como fallback detrás de opt-in del usuario.
 */
interface NetEaseLyricsService {

    @GET("song/lyric")
    suspend fun getLyric(
        @Query("id") songId: String,
        @Query("lv") lv: String = "-1",
        @Query("tv") tv: String = "-1",
        @Query("kv") kv: String = "1"
    ): NetEaseLyricResponse

    companion object {
        private const val BASE_URL = "https://music.163.com/api/"

        operator fun invoke(): NetEaseLyricsService {
            val client = OkHttpClient.Builder()
                .connectTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
                .readTimeout(20, java.util.concurrent.TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(NetEaseLyricsService::class.java)
        }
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

/** Código de éxito de NetEase. */
private const val NETEASE_CODE_SUCCESS = 200
