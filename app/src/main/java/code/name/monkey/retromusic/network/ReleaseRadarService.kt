package code.name.monkey.retromusic.network

import com.google.gson.annotations.SerializedName
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.create
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

private const val RELEASE_RADAR_BASE_URL = "https://musicbrainz.org/"
private const val RELEASE_RADAR_USER_AGENT = "RetroMusicPlayer-ReleaseRadar/1.0 (offline local player)"

data class MbReleaseBrowseResponse(
    @SerializedName("releases") val releases: List<MbReleaseBrowseItem>? = null
)

data class MbReleaseBrowseItem(
    @SerializedName("id") val id: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("date") val date: String? = null,
    @SerializedName("release-group") val releaseGroup: MbReleaseGroup? = null
)

data class MbReleaseGroup(
    @SerializedName("id") val id: String? = null,
    @SerializedName("title") val title: String? = null,
    @SerializedName("primary-type") val primaryType: String? = null,
    @SerializedName("first-release-date") val firstReleaseDate: String? = null
)

interface ReleaseRadarService {
    @GET("ws/2/artist")
    suspend fun searchArtist(
        @Query("query") query: String,
        @Query("fmt") fmt: String = "json",
        @Query("limit") limit: Int = 5,
        @Header("User-Agent") userAgent: String = RELEASE_RADAR_USER_AGENT
    ): MbArtistSearchResponse

    @GET("ws/2/release")
    suspend fun getArtistReleases(
        @Query("artist") artist: String,
        @Query("inc") inc: String = "release-groups",
        @Query("fmt") fmt: String = "json",
        @Query("limit") limit: Int = 100,
        @Query("offset") offset: Int = 0,
        @Header("User-Agent") userAgent: String = RELEASE_RADAR_USER_AGENT
    ): MbReleaseBrowseResponse

    companion object {
        operator fun invoke(): ReleaseRadarService {
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build()
            return Retrofit.Builder()
                .baseUrl(RELEASE_RADAR_BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create()
        }
    }
}
