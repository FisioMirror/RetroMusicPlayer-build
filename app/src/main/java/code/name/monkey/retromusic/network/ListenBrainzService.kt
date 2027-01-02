/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.network

import code.name.monkey.retromusic.BuildConfig
import com.google.gson.annotations.SerializedName
import okhttp3.Interceptor
import okhttp3.OkHttpClient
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
import java.util.concurrent.TimeUnit

private const val LISTENBRAINZ_BASE_URL = "https://api.listenbrainz.org/"

/**
 * E2/E3 — User-Agent obligatorio para ListenBrainz (MetaBrainz puede bloquear clientes sin él).
 * Formato exigido por la doc oficial: `Aplicacion/version ( contacto )`.
 * El fork es público, así que el contacto es la URL del repositorio (nunca datos privados).
 */
private val LISTENBRAINZ_USER_AGENT by lazy {
    "RetroMusicPlayer/" + BuildConfig.VERSION_NAME.removeSuffix(" DEBUG") +
        " ( https://github.com/retromusic/retromusicplayer )"
}

/** Metadata adicional opcional de un listen. Solo se envían los campos que existen. */
data class ListenBrainzAdditionalInfo(
    @SerializedName("duration_ms") val durationMs: Long? = null,
    @SerializedName("media_player") val mediaPlayer: String? = null,
    @SerializedName("media_player_version") val mediaPlayerVersion: String? = null,
    @SerializedName("submission_client") val submissionClient: String? = null,
    @SerializedName("submission_client_version") val submissionClientVersion: String? = null
)

/**
 * Metadata de una pista. [artistName] y [trackName] son obligatorios según la doc oficial;
 * [releaseName] es opcional y se omite si está vacío (la doc indica omitir la clave, no mandarla vacía).
 */
data class ListenBrainzTrackMetadata(
    @SerializedName("artist_name") val artistName: String,
    @SerializedName("track_name") val trackName: String,
    @SerializedName("release_name") val releaseName: String? = null,
    @SerializedName("additional_info") val additionalInfo: ListenBrainzAdditionalInfo? = null
)

/**
 * Un listen individual. [listenedAt] es epoch en SEGUNDOS (la doc de ListenBrainz es explícita:
 * timestamps UNIX UTC sin ajuste de zona) y debe ser el inicio de la reproducción.
 */
data class ListenBrainzListen(
    @SerializedName("listened_at") val listenedAt: Long,
    @SerializedName("track_metadata") val trackMetadata: ListenBrainzTrackMetadata
)

/**
 * Cuerpo de `POST /1/submit-listens`.
 * - `listen_type = "single"`: exactamente un listen (reproducción terminada en el momento).
 * - `listen_type = "import"`: uno o más listens guardados previamente (cola offline / backlog).
 *   La doc permite hasta 1000 por request; el dispatcher usa lotes mucho más chicos por cortesía.
 */
data class ListenBrainzSubmitRequest(
    @SerializedName("listen_type") val listenType: String,
    @SerializedName("payload") val payload: List<ListenBrainzListen>
)

/**
 * Respuesta tolerante de ListenBrainz: en éxito devuelve `{"status":"ok"}` (o cuerpo vacío);
 * en error devuelve `{"code":401,"error":"..."}`. Todos los campos opcionales para no romper
 * el parseo ante cambios de esquema.
 */
data class ListenBrainzSubmitResponse(
    @SerializedName("status") val status: String? = null,
    @SerializedName("code") val code: Int? = null,
    @SerializedName("error") val error: String? = null,
    @SerializedName("message") val message: String? = null
)

// ═════════════════════════════════════════════════════════════════════════════
// D6 — Modelos de respuesta de historial y stats de ListenBrainz (todos nullable/tolerantes)
// ═════════════════════════════════════════════════════════════════════════════

/** Respuesta de GET /1/user/{username}/listens. */
data class ListenBrainzListensResponse(
    @SerializedName("payload") val payload: ListensPayload? = null,
    @SerializedName("status") val status: String? = null
)

/** Cuerpo de "payload" del historial de listens. */
data class ListensPayload(
    @SerializedName("listens") val listens: List<LbListen?>? = null,
    @SerializedName("count") val count: Int? = null
)

/** Un listen del historial de usuario. */
data class LbListen(
    @SerializedName("listened_at") val listenedAt: Long? = null,
    @SerializedName("track_metadata") val trackMetadata: TrackMetadata? = null
)

/** Metadata de pista en el historial de usuario. */
data class TrackMetadata(
    @SerializedName("artist_name") val artistName: String? = null,
    @SerializedName("track_name") val trackName: String? = null,
    @SerializedName("release_name") val releaseName: String? = null
)

/** Respuesta de GET /1/stats/user/{username}/artists (público, sin token). */
data class ListenBrainzArtistStatsResponse(
    @SerializedName("payload") val payload: ArtistStatsPayload? = null,
    @SerializedName("status") val status: String? = null
)

/** Cuerpo de "payload" de stats de artistas. */
data class ArtistStatsPayload(
    @SerializedName("artists") val artists: List<ArtistEntry?>? = null,
    @SerializedName("count") val count: Int? = null
)

/** Una entrada de artista en las stats públicas. */
data class ArtistEntry(
    @SerializedName("artist") val artist: ArtistInfo? = null,
    @SerializedName("listen_count") val listenCount: Int? = null
)

/** Info de artista dentro de una entrada de stats. */
data class ArtistInfo(
    @SerializedName("name") val name: String? = null
)

/**
 * E2/E3 — Cliente de ListenBrainz (https://api.listenbrainz.org, solo HTTPS).
 *
 * Autenticación: header `Authorization: Token <user-token>` con el token personal del usuario
 * (listenbrainz.org/settings). El token NO se hardcodea ni se loguea: llega por parámetro desde
 * [code.name.monkey.retromusic.util.ScrobbleKeyProvider] (preferencias locales).
 *
 * Rate limit (doc oficial): 1 request/segundo por cliente; los headers de respuesta
 * `X-RateLimit-Reset-In` / `X-RateLimit-Remaining` indican cuándo se puede volver a intentar
 * un 429. El [code.name.monkey.retromusic.repository.ScrobbleDispatcher] respeta esto con
 * espaciado entre requests y backoff.
 *
 * Regla de scrobble de ListenBrainz (doc oficial): enviar cuando se escuchó la mitad de la
 * pista o 4 minutos, lo que ocurra primero. Ese filtro vive en
 * [code.name.monkey.retromusic.repository.ScrobbleRepository.shouldScrobble].
 *
 * Verificado el 21-dic-2026 con curl: `POST /1/submit-listens` sin token responde
 * HTTP 401 `{"code":401,"error":"You need to provide an Authorization header."}`.
 */
/**
 * E2/E3 — «sonando ahora» de ListenBrainz: mismo endpoint que submit-listens con
 * `listen_type = playing_now` y **sin** `listened_at` (doc oficial).
 */
data class ListenBrainzPlayingNowListen(
    @SerializedName("track_metadata") val trackMetadata: ListenBrainzTrackMetadata
)

data class ListenBrainzPlayingNowRequest(
    @SerializedName("listen_type") val listenType: String = "playing_now",
    @SerializedName("payload") val payload: List<ListenBrainzPlayingNowListen>
)

/** E2/E3 — respuesta de `GET 1/metadata/lookup/` (todos los campos tolerantes). */
data class ListenBrainzMetadataLookup(
    @SerializedName("recording_mbid") val recordingMbid: String? = null,
    @SerializedName("recording_name") val recordingName: String? = null,
    @SerializedName("artist_credit_name") val artistCreditName: String? = null
)

/** E2/E3 — favorito: `score = 1` ama, `score = 0` quita el feedback. */
data class ListenBrainzFeedbackRequest(
    @SerializedName("recording_mbid") val recordingMbid: String,
    @SerializedName("score") val score: Int
)

interface ListenBrainzService {

    /**
     * Envía listens. Devuelve [Response] (no el tipo directo) para poder inspeccionar
     * 401 (token inválido), 429 (rate limit, con headers) y 5xx sin excepciones.
     */
    @POST("1/submit-listens")
    suspend fun submitListens(
        @Header("Authorization") authorization: String,
        @Body request: ListenBrainzSubmitRequest
    ): Response<ListenBrainzSubmitResponse>

    /**
     * D6 — Historial de listens del usuario (requiere Authorization: Token <token>).
     * Paginación con max_ts (solo listens anteriores a ese timestamp, epoch segundos).
     */
    /** E2/E3 — «sonando ahora». Best-effort: no se encola ni se reintenta. */
    @POST("1/submit-listens")
    suspend fun submitPlayingNow(
        @Header("Authorization") authorization: String,
        @Body request: ListenBrainzPlayingNowRequest
    ): Response<ListenBrainzSubmitResponse>

    /** E2/E3 — busca el MBID de la grabación para poder marcarla como favorita. */
    @GET("1/metadata/lookup/")
    suspend fun lookupRecording(
        @Header("Authorization") authorization: String,
        @Query("artist_name") artistName: String,
        @Query("recording_name") recordingName: String
    ): Response<ListenBrainzMetadataLookup>

    /** E2/E3 — favorito (love) o quitarlo (score 0). */
    @POST("1/feedback/recording-feedback")
    suspend fun recordingFeedback(
        @Header("Authorization") authorization: String,
        @Body request: ListenBrainzFeedbackRequest
    ): Response<ListenBrainzSubmitResponse>

    @GET("1/user/{username}/listens")
    suspend fun getListens(
        @Header("Authorization") authorization: String,
        @Path("username") username: String,
        @Query("max_ts") maxTs: Long?,
        @Query("count") count: Int?
    ): Response<ListenBrainzListensResponse>

    /**
     * D6 — Stats públicas de artistas de un usuario (sin token).
     * range: month | year | all_time (entre otros).
     */
    @GET("1/stats/user/{username}/artists")
    suspend fun getArtistStats(
        @Path("username") username: String,
        @Query("range") range: String?
    ): Response<ListenBrainzArtistStatsResponse>

    companion object {
        operator fun invoke(): ListenBrainzService {
            // Cliente propio: el global de la app tiene timeouts de 1 s (no sirve acá)
            // y un interceptor de logging que NUNCA debe verse el body (lleva el token).
            val userAgentInterceptor = Interceptor { chain ->
                val original = chain.request()
                val request = if (original.header("User-Agent").isNullOrBlank()) {
                    original.newBuilder()
                        .header("User-Agent", LISTENBRAINZ_USER_AGENT)
                        .build()
                } else {
                    original
                }
                chain.proceed(request)
            }
            val client = HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .addInterceptor(userAgentInterceptor)
                .build()
            return Retrofit.Builder()
                .baseUrl(LISTENBRAINZ_BASE_URL)
                .callFactory(client)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create()
        }
    }
}