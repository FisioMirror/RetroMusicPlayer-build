/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.create
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import code.name.monkey.retromusic.BuildConfig
import com.google.gson.annotations.SerializedName
import java.util.concurrent.TimeUnit

private const val ELEVENLABS_BASE_URL = "https://api.elevenlabs.io/"

/** Configuración de voz enviada al endpoint de TTS de ElevenLabs. */
data class ElevenLabsVoiceSettings(
    val stability: Double = 0.5,
    val similarity_boost: Double = 0.75
)

/** Cuerpo de POST /v1/text-to-speech/{voice_id}. */
data class ElevenLabsTtsRequest(
    val text: String,
    val voice_settings: ElevenLabsVoiceSettings = ElevenLabsVoiceSettings()
)

/** Una voz devuelta por GET /v1/voices (modelo tolerante: campos opcionales). */
data class ElevenLabsVoice(
    @SerializedName("voice_id") val voiceId: String? = null,
    @SerializedName("name") val name: String? = null,
    @SerializedName("category") val category: String? = null
)

/** Respuesta de GET /v1/voices. */
data class ElevenLabsVoicesResponse(
    @SerializedName("voices") val voices: List<ElevenLabsVoice>? = null
)

/**
 * Cliente de ElevenLabs (https://api.elevenlabs.io, solo HTTPS).
 *
 * Autenticación: header `xi-api-key: <API Key del usuario>`. La clave llega por
 * parámetro desde [code.name.monkey.retromusic.util.ElevenLabsKeyProvider] (prefs locales).
 * Nunca se hardcodea ni se loguea.
 *
 * Endpoints usados:
 *  - GET  v1/voices         — listado de voces disponibles (modelo tolerante).
 *  - POST v1/text-to-speech/{voice_id} — síntesis TTS, devuelve MP3 en bytes.
 */
interface ElevenLabsService {

    /**
     * Listado de voces. Devuelve [Response] para inspeccionar 401/429/5xx sin excepciones.
     */
    @GET("v1/voices")
    suspend fun listVoices(
        @Header("xi-api-key") apiKey: String
    ): Response<ElevenLabsVoicesResponse>

    /**
     * Síntesis de texto a voz. Devuelve [Response] con [ResponseBody] como cuerpo
     * (bytes MP3) para inspeccionar el código de estado sin lanzar excepciones.
     */
    @POST("v1/text-to-speech/{voice_id}")
    suspend fun synthesize(
        @Header("xi-api-key") apiKey: String,
        @Path("voice_id") voiceId: String,
        @Query("output_format") outputFormat: String,
        @Body request: ElevenLabsTtsRequest
    ): Response<okhttp3.ResponseBody>

    companion object {
        operator fun invoke(): ElevenLabsService {
            val logging = HttpLoggingInterceptor().apply {
                level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
            }
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(60, TimeUnit.SECONDS)
                .addInterceptor(logging)
                .build()
            return Retrofit.Builder()
                .baseUrl(ELEVENLABS_BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create()
        }
    }
}
