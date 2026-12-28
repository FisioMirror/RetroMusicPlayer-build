/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import com.google.gson.annotations.SerializedName
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.create
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

private const val FANARTTV_BASE_URL = "https://webservice.fanart.tv/v3/"
private const val FANARTTV_TIMEOUT_S = 20L

/**
 * Fanart.tv — imágenes de artista (fondos, logos, HD) por MBID.
 *
 * `api_key` se pasa como query (la key personal del usuario viene de [ArtistImageKeyProvider]).
 * Modelos tolerantes: cualquier clave ausente se interpreta como lista vacía, y los campos
 * individuales (`url`, `like`) son opcionales.
 */
interface FanartTvService {

    @GET("music/{mbid}")
    suspend fun getArtistImages(
        @Path("mbid") mbid: String,
        @Query("api_key") apiKey: String
    ): FanartTvResponse

    /** Fondo del artista (artistbackground). */
    data class FanartTvImage(
        @SerializedName("url") val url: String? = null,
        @SerializedName("like") val like: String? = null
    )

    data class FanartTvResponse(
        @SerializedName("albumcover") val albumCover: List<FanartTvImage>? = null,
        @SerializedName("artistbackground") val artistBackground: List<FanartTvImage>? = null,
        @SerializedName("artistthumb") val artistThumb: List<FanartTvImage>? = null,
        @SerializedName("hdlogo") val hdLogo: List<FanartTvImage>? = null,
        @SerializedName("hdmusiclogo") val hdMusicLogo: List<FanartTvImage>? = null,
        @SerializedName("musiclogo") val musicLogo: List<FanartTvImage>? = null,
        @SerializedName("cdart") val cdArt: List<FanartTvImage>? = null,
        @SerializedName("clearart") val clearArt: List<FanartTvImage>? = null,
        @SerializedName("banner") val banner: List<FanartTvImage>? = null,
        @SerializedName("albumcoverhd") val albumCoverHd: List<FanartTvImage>? = null,
        @SerializedName("artistthumbhd") val artistThumbHd: List<FanartTvImage>? = null,
        @SerializedName("artistbackgroundhd") val artistBackgroundHd: List<FanartTvImage>? = null
    ) {
        /** Todas las URLs de imagen disponibles (fondos, logos, thumbnails), en orden de preferencia. */
        fun urls(): List<String> {
            val urls = mutableListOf<String>()
            addNonBlank(urls, artistBackground)
            addNonBlank(urls, artistBackgroundHd)
            addNonBlank(urls, hdLogo)
            addNonBlank(urls, hdMusicLogo)
            addNonBlank(urls, artistThumb)
            addNonBlank(urls, artistThumbHd)
            addNonBlank(urls, albumCoverHd)
            addNonBlank(urls, albumCover)
            addNonBlank(urls, musicLogo)
            addNonBlank(urls, cdArt)
            addNonBlank(urls, clearArt)
            addNonBlank(urls, banner)
            return urls
        }

        private fun addNonBlank(urls: MutableList<String>, list: List<FanartTvImage>?) {
            list?.forEach { image ->
                val u = image.url?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                urls.add(u)
            }
        }
    }

    companion object {
        operator fun invoke(client: OkHttpClient): FanartTvService {
            return Retrofit.Builder()
                .baseUrl(FANARTTV_BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create()
        }

        fun createDefaultClient(): OkHttpClient = HttpClientProvider.default.newBuilder()
            .withNetworkPolicy()
            .connectTimeout(FANARTTV_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(FANARTTV_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
}
