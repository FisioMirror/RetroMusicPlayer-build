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
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

private const val AUDIODB_BASE_URL = "https://www.theaudiodb.com/api/v1/json/"
private const val AUDIODB_PUBLIC_KEY = "123"
private const val AUDIODB_TIMEOUT_S = 20L

/**
 * TheAudioDB — búsqueda de artista y sus imágenes (fondos, thumbnails, cutouts HD) por id.
 *
 * El endpoint de búsqueda es `search.php?s={nombre}` (NO `searchphp.php`, que devuelve 404).
 * Las imágenes de artista se piden por `idArtist` con `artistbackground.php`, `artistthumb.php`
 * y `hdcutout.php`. Modelos tolerantes: cualquier clave ausente → lista vacía / null.
 */
interface AudioDbService {

    @GET("search.php")
    suspend fun searchArtist(
        @Query("s") artist: String,
        @Query("apikey") apiKey: String = AUDIODB_PUBLIC_KEY
    ): AudioDbSearchResponse

    @GET("artistbackground.php")
    suspend fun getArtistBackground(
        @Query("i") idArtist: String,
        @Query("apikey") apiKey: String = AUDIODB_PUBLIC_KEY
    ): AudioDbImageResponse

    @GET("artistthumb.php")
    suspend fun getArtistThumb(
        @Query("i") idArtist: String,
        @Query("apikey") apiKey: String = AUDIODB_PUBLIC_KEY
    ): AudioDbImageResponse

    @GET("hdcutout.php")
    suspend fun getHdCutout(
        @Query("i") idArtist: String,
        @Query("apikey") apiKey: String = AUDIODB_PUBLIC_KEY
    ): AudioDbImageResponse

    /** Resultado de `search.php`. */
    data class AudioDbSearchResponse(
        @SerializedName("artists") val artists: List<AudioDbArtist>? = null
    )

    /** Un artista de TheAudioDB. */
    data class AudioDbArtist(
        @SerializedName("idArtist") val idArtist: String? = null,
        @SerializedName("strArtist") val strArtist: String? = null,
        @SerializedName("strArtistThumb") val strArtistThumb: String? = null,
        @SerializedName("strArtistFanart") val strArtistFanart: String? = null,
        @SerializedName("strArtistLogo") val strArtistLogo: String? = null,
        @SerializedName("strArtistClearart") val strArtistClearart: String? = null,
        @SerializedName("strArtistBanner") val strArtistBanner: String? = null,
        @SerializedName("strMusicBrainzID") val strMusicBrainzID: String? = null
    )

    /** Respuesta de los endpoints de imagen (`artistbackground.php`, etc.). */
    data class AudioDbImageResponse(
        @SerializedName("backgrounds") val backgrounds: List<AudioDbImageItem>? = null,
        @SerializedName("thumbs") val thumbs: List<AudioDbImageItem>? = null,
        @SerializedName("cutouts") val cutouts: List<AudioDbImageItem>? = null
    ) {
        fun urls(): List<String> {
            val urls = mutableListOf<String>()
            addNonBlank(urls, backgrounds)
            addNonBlank(urls, thumbs)
            addNonBlank(urls, cutouts)
            return urls
        }

        private fun addNonBlank(urls: MutableList<String>, list: List<AudioDbImageItem>?) {
            list?.forEach { item ->
                val u = item.url?.trim()?.takeIf { it.isNotBlank() } ?: return@forEach
                urls.add(u)
            }
        }
    }

    data class AudioDbImageItem(
        @SerializedName("url") val url: String? = null
    )

    companion object {
        operator fun invoke(client: OkHttpClient): AudioDbService {
            return Retrofit.Builder()
                .baseUrl(AUDIODB_BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create()
        }

        fun createDefaultClient(): OkHttpClient = HttpClientProvider.default.newBuilder()
            .withNetworkPolicy()
            .connectTimeout(AUDIODB_TIMEOUT_S, TimeUnit.SECONDS)
            .readTimeout(AUDIODB_TIMEOUT_S, TimeUnit.SECONDS)
            .build()
    }
}
