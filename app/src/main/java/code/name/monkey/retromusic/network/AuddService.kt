package code.name.monkey.retromusic.network

import com.google.gson.JsonElement
import com.google.gson.annotations.SerializedName
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

data class AuddResponse(
    @SerializedName("status") val status: String? = null,
    @SerializedName("result") val result: JsonElement? = null,
    @SerializedName("error") val error: JsonElement? = null
)

class AuddService {
    private val api: Api

    constructor() {
        val client = HttpClientProvider.default.newBuilder()
            .withNetworkPolicy()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(45, TimeUnit.SECONDS)
            .build()
        api = Retrofit.Builder()
            .baseUrl(ENDPOINT)
            .callFactory(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(Api::class.java)
    }

    internal constructor(api: Api) {
        this.api = api
    }

    suspend fun recognizeFile(token: String, file: File): AuddResponse {
        if (token.isBlank()) throw IllegalArgumentException("AudD token is required")
        if (file.length() > MAX_FILE_BYTES) {
            throw IOException("AudD standard recognition accepts files up to 10 MB")
        }
        val audio = file.readBytes().toRequestBody(AUDIO_MEDIA_TYPE)
        val filePart = MultipartBody.Part.createFormData("file", "audio", audio)
        return api.recognize(
            token.toRequestBody(TEXT_MEDIA_TYPE),
            filePart,
            METADATA.toRequestBody(TEXT_MEDIA_TYPE)
        )
    }

    interface Api {
        @Multipart
        @POST("https://api.audd.io/")
        suspend fun recognize(
            @Part("api_token") token: RequestBody,
            @Part file: MultipartBody.Part,
            @Part("return") metadata: RequestBody
        ): AuddResponse
    }

    companion object {
        const val ENDPOINT = "https://api.audd.io/"
        const val MAX_FILE_BYTES = 10L * 1024L * 1024L
        private val AUDIO_MEDIA_TYPE = "application/octet-stream".toMediaType()
        private val TEXT_MEDIA_TYPE = "text/plain".toMediaType()
        private const val METADATA = "apple_music,musicbrainz"

        operator fun invoke(): AuddService = AuddService()
    }
}
