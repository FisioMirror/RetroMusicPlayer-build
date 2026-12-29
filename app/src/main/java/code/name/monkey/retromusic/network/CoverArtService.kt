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

import android.net.Uri
import code.name.monkey.retromusic.repository.CoverDiskCache
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.random.Random

private const val COVER_USER_AGENT = "RetroMusicPlayer-DJIA/1.0 (offline local player)"

data class DownloadedImage(
    val bytes: ByteArray,
    val mimeType: String
)

/** A5 — portada candidata validada, con la fuente que la propuso. */
data class CoverCandidate(
    val url: String,
    val source: String,
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationSeconds: Int? = null,
    val mbid: String? = null
)

data class OnlineTrackCandidate(
    val title: String?,
    val artist: String?,
    val album: String?,
    val year: Int?,
    val genre: String?,
    val durationSeconds: Int?,
    val coverUrl: String?,
    val source: String,
    val previewUrl: String? = null,
    val providerId: String? = null
)

/**
 * A5 — Cadena de fallback de portadas (de mayor a menor fidelidad al release):
 *
 * 1. Cover Art Archive (MusicBrainz): `https://coverartarchive.org/release/{mbid}/front-500`
 *    → es la portada del release exacto identificado, por eso va primero.
 * 2. Deezer: `https://api.deezer.com/search?q=...&limit=1` → `album.cover_xl` (1000 px).
 *    Se usa sólo si no hay MBID o CAA no responde imagen.
 * 3. iTunes Search API: `https://itunes.apple.com/search?term=...&entity=album&limit=1`
 *    → `artworkUrl100`, con `100x100bb` reemplazado por `1000x1000bb`.
 *
 * NO se descarga la imagen: sólo se validan headers (HEAD, o GET con rango de 1 byte si el
 * servidor rechaza HEAD) y se devuelve la URL para que Glide la cargue con su propio cache.
 * `downloadImage` (usado al escribir portadas en tags) pasa por [CoverDiskCache] con TTL (I5).
 * Ninguna de estas APIs requiere API key.
 */
class CoverArtService private constructor(
    private val client: OkHttpClient,
    private val cache: CoverDiskCache? = null
) {

    constructor() : this(
        HttpClientProvider.default.newBuilder()
            .withNetworkPolicy()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    )

    /**
     * TagFlow parity — query direct music catalogs when MusicBrainz has no confident match.
     * iTunes is tried before Deezer; callers score all returned candidates against the local
     * title, artist, and duration before presenting any suggestion.
     */
    suspend fun searchTrackCandidates(title: String, artist: String): List<OnlineTrackCandidate> =
        withContext(Dispatchers.IO) {
            if (title.isBlank() || !PreferenceUtil.networkMetadataEnabled) {
                return@withContext emptyList()
            }
            val term = listOf(title, artist).filter(String::isNotBlank).joinToString(" ")
            buildList {
                searchITunesTracks(term).forEach(::add)
                searchDeezerTracks(term).forEach(::add)
            }
        }

    suspend fun fetchBestCover(
        mbid: String? = null,
        title: String,
        artist: String? = null
    ): String? = withContext(Dispatchers.IO) {
        findCoverCandidates(mbid, title, artist).firstOrNull()?.url
    }

    /**
     * A5 — todas las portadas candidatas válidas, en orden de calidad:
     * CAA (release exacto) → Deezer (cover_xl) → iTunes (1000 px).
     * Cada URL se valida con HEAD / GET con rango antes de ofrecerla.
     */
    suspend fun findCoverCandidates(
        mbid: String? = null,
        title: String,
        artist: String? = null
    ): List<CoverCandidate> = withContext(Dispatchers.IO) {
        if (!PreferenceUtil.networkMetadataEnabled) return@withContext emptyList()
        try {
            val deezer = deezerCoverCandidate(title, artist)
            val itunes = iTunesCoverCandidate(title, artist)
            val plan = coverCandidatePlan(
                mbid = mbid,
                deezerUrl = deezer?.coverUrl,
                itunesUrl = itunes?.coverUrl,
                caaResolution = PreferenceUtil.coverArtMinResolution
            )
            plan.map { candidate ->
                when (candidate.source) {
                    "CAA" -> candidate.copy(mbid = mbid)
                    "Deezer" -> deezer?.let { CoverCandidate(
                        url = candidate.url,
                        source = candidate.source,
                        title = it.title,
                        artist = it.artist,
                        album = it.album,
                        durationSeconds = it.durationSeconds
                    ) } ?: candidate
                    "iTunes" -> itunes?.let { CoverCandidate(
                        url = candidate.url,
                        source = candidate.source,
                        title = it.title,
                        artist = it.artist,
                        album = it.album,
                        durationSeconds = it.durationSeconds
                    ) } ?: candidate
                    else -> candidate
                }
            }.filter { isImageUrl(it.url) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best-effort: la app funciona sin portada online.
            emptyList()
        }
    }

    suspend fun downloadImage(url: String): DownloadedImage? = withContext(Dispatchers.IO) {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) {
            return@withContext null
        }
        // I5: una portada ya descargada y vigente se sirve desde la caché binaria privada
        // aunque la red esté desactivada (no hay tráfico saliente en ese caso).
        cache?.get(url)?.let { return@withContext it }
        if (!PreferenceUtil.networkMetadataEnabled) return@withContext null
        try {
            HttpRateLimiter.acquire(HttpRateLimiter.COVER_ART, HttpRateLimiter.COVER_ART_INTERVAL_MS)
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", COVER_USER_AGENT)
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                val body = response.body
                if (!response.isSuccessful || body == null ||
                    body.contentLength() > MAX_IMAGE_BYTES.toLong()
                ) {
                    return@withContext null
                }
                val contentType = response.header("Content-Type")
                    ?.substringBefore(';')
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                if (contentType?.startsWith("image/") != true) return@withContext null
                val input = body.byteStream()
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                var total = 0
                input.use { stream ->
                    while (true) {
                        val count = stream.read(buffer)
                        if (count < 0) break
                        total += count
                        if (total > MAX_IMAGE_BYTES) return@withContext null
                        output.write(buffer, 0, count)
                    }
                }
                output.toByteArray().takeIf { it.isNotEmpty() }?.let {
                    val image = DownloadedImage(it, contentType.orEmpty())
                    cache?.put(url, image)
                    image
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /** Consulta de búsqueda de álbum en iTunes (la URL de la imagen se extrae del JSON). */
    fun iTunesUrl(term: String): String =
        "https://itunes.apple.com/search?term=${Uri.encode(term)}&entity=album&limit=1"

    private fun iTunesTrackUrl(term: String): String =
        "https://itunes.apple.com/search?term=${Uri.encode(term)}&entity=song&limit=5"

    private suspend fun deezerCoverCandidate(title: String, artist: String?): OnlineTrackCandidate? {
        val term = listOf(title, artist).filter { !it.isNullOrBlank() }.joinToString(" ")
        val url = "https://api.deezer.com/search?q=${Uri.encode(term)}&limit=1"
        val json = getJson(url, HttpRateLimiter.DEEZER, HttpRateLimiter.DEEZER_INTERVAL_MS) ?: return null
        val track = JsonParser.parseString(json).asJsonObject
            .getAsJsonArray("data")?.firstOrNull()?.asJsonObject ?: return null
        val artistName = track.get("artist")?.takeIf { it.isJsonObject }?.asJsonObject
            ?.stringOrNull("name")
        val album = track.get("album")?.takeIf { it.isJsonObject }?.asJsonObject
        val cover = listOf("cover_xl", "cover_big", "cover_medium")
            .mapNotNull { key -> album?.get(key)?.asString?.takeIf { it.isNotBlank() } }
            .firstOrNull() ?: return null
        return OnlineTrackCandidate(
            title = track.stringOrNull("title"),
            artist = artistName,
            album = album?.stringOrNull("title"),
            year = null,
            genre = null,
            durationSeconds = track.numberOrNull("duration")?.toInt(),
            coverUrl = cover,
            source = "Deezer"
        )
    }

    private suspend fun iTunesCoverCandidate(title: String, artist: String?): OnlineTrackCandidate? {
        val term = listOf(title, artist).filter { !it.isNullOrBlank() }.joinToString(" ")
        if (term.isBlank()) return null
        val json = getJson(
            iTunesUrl(term),
            HttpRateLimiter.ITUNES,
            HttpRateLimiter.ITUNES_INTERVAL_MS
        ) ?: return null
        val result = JsonParser.parseString(json).asJsonObject
            .getAsJsonArray("results")?.firstOrNull()?.asJsonObject ?: return null
        val artwork = result.get("artworkUrl100")?.asString?.takeIf { it.isNotBlank() } ?: return null
        val album = result.stringOrNull("collectionName")
        return OnlineTrackCandidate(
            title = result.stringOrNull("trackName") ?: album,
            artist = result.stringOrNull("artistName"),
            album = album,
            year = null,
            genre = null,
            durationSeconds = result.numberOrNull("trackTimeMillis")?.let { it / 1000L }?.toInt(),
            coverUrl = artwork.replace("100x100bb", "1000x1000bb"),
            source = "iTunes"
        )
    }

    private suspend fun searchITunesTracks(term: String): List<OnlineTrackCandidate> {
        val json = getJson(
            iTunesTrackUrl(term),
            HttpRateLimiter.ITUNES,
            HttpRateLimiter.ITUNES_INTERVAL_MS
        ) ?: return emptyList()
        return try {
            JsonParser.parseString(json).asJsonObject
                .getAsJsonArray("results")
                ?.mapNotNull { item ->
                    val track = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    OnlineTrackCandidate(
                        title = track.stringOrNull("trackName"),
                        artist = track.stringOrNull("artistName"),
                        album = track.stringOrNull("collectionName"),
                        year = track.stringOrNull("releaseDate")?.take(4)?.toIntOrNull(),
                        genre = track.stringOrNull("primaryGenreName"),
                        durationSeconds = track.numberOrNull("trackTimeMillis")?.div(1000L)?.toInt(),
                        coverUrl = track.stringOrNull("artworkUrl100")
                            ?.replace("100x100bb", "1000x1000bb"),
                        previewUrl = track.stringOrNull("previewUrl"),
                        source = "iTunes",
                        providerId = track.numberOrNull("trackId")?.toString()
                    )
                }
                .orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private suspend fun searchDeezerTracks(term: String): List<OnlineTrackCandidate> {
        val json = getJson(
            "https://api.deezer.com/search?q=${Uri.encode(term)}&limit=5",
            HttpRateLimiter.DEEZER,
            HttpRateLimiter.DEEZER_INTERVAL_MS
        ) ?: return emptyList()
        return try {
            JsonParser.parseString(json).asJsonObject
                .getAsJsonArray("data")
                ?.mapNotNull { item ->
                    val track = item.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val artist = track.get("artist")
                        ?.takeIf { it.isJsonObject }
                        ?.asJsonObject
                    val album = track.get("album")
                        ?.takeIf { it.isJsonObject }
                        ?.asJsonObject
                    OnlineTrackCandidate(
                        title = track.stringOrNull("title"),
                        artist = artist?.stringOrNull("name"),
                        album = album?.stringOrNull("title"),
                        year = album?.stringOrNull("release_date")?.take(4)?.toIntOrNull(),
                        genre = null,
                        durationSeconds = track.numberOrNull("duration")?.toInt(),
                        coverUrl = album?.stringOrNull("cover_xl")
                            ?: album?.stringOrNull("cover_big"),
                        previewUrl = track.stringOrNull("preview"),
                        source = "Deezer",
                        providerId = track.numberOrNull("id")?.toString()
                    )
                }
                .orEmpty()
        } catch (e: Exception) {
            emptyList()
        }
    }

    private suspend fun getJson(
        url: String,
        service: String,
        intervalMs: Long
    ): String? {
        repeat(MAX_ATTEMPTS) { attempt ->
            HttpRateLimiter.acquire(service, intervalMs)
            try {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", COVER_USER_AGENT)
                    .build()
                var retryAfterMs = 0L
                val body = client.newCall(request).execute().use { response ->
                    if (response.code in RETRYABLE_CODES) {
                        retryAfterMs = response.header("Retry-After")
                            ?.toLongOrNull()
                            ?.times(1000L)
                            ?: 0L
                        null
                    } else if (response.isSuccessful) {
                        response.body?.string()
                    } else {
                        return null
                    }
                }
                if (retryAfterMs == 0L && body != null) return body
                if (attempt == MAX_ATTEMPTS - 1) return null
                val backoffMs = retryAfterMs.takeIf { it > 0L }
                    ?: BASE_RETRY_MS * (1L shl attempt)
                delay(backoffMs + Random.nextLong(0L, RETRY_JITTER_MS))
            } catch (e: IOException) {
                if (attempt == MAX_ATTEMPTS - 1) return null
                delay(BASE_RETRY_MS * (1L shl attempt) + Random.nextLong(0L, RETRY_JITTER_MS))
            }
        }
        return null
    }

    private fun com.google.gson.JsonObject.stringOrNull(key: String): String? =
        get(key)?.takeIf { !it.isJsonNull }?.asString?.takeIf(String::isNotBlank)

    private fun com.google.gson.JsonObject.numberOrNull(key: String): Long? =
        get(key)?.takeIf { !it.isJsonNull }?.asLong

    /**
     * Valida que la URL sirva una imagen sin cargarla en memoria.
     * Algunos CDNs (p. ej. CAA tras redirect) responden 405/403/501 a HEAD: en ese caso
     * se reintenta con GET + `Range: bytes=0-0` y se cierra el body sin leerlo.
     */
    private suspend fun isImageUrl(url: String): Boolean = try {
        val head = Request.Builder().url(url).header("User-Agent", COVER_USER_AGENT).head().build()
        client.newCall(head).execute().use { response ->
            if (isImageResponse(response)) {
                true
            } else if (response.code in setOf(403, 405, 501)) {
                val ranged = Request.Builder()
                    .url(url)
                    .header("User-Agent", COVER_USER_AGENT)
                    .header("Range", "bytes=0-0")
                    .build()
                client.newCall(ranged).execute().use { rangedResponse -> isImageResponse(rangedResponse) }
            } else {
                false
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        false
    }

    private fun isImageResponse(response: Response): Boolean {
        if (!response.isSuccessful && response.code != 206) return false
        val contentType = response.header("Content-Type")
            ?.substringBefore(';')
            ?.trim()
            ?.lowercase(Locale.ROOT)
        return contentType?.startsWith("image/") == true
    }

    companion object {
        private const val MAX_ATTEMPTS = 3
        private const val BASE_RETRY_MS = 1000L
        private const val RETRY_JITTER_MS = 400L
        private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024
        private val RETRYABLE_CODES = setOf(429, 503, 502, 408)

        /** URL directa de Cover Art Archive para un MBID de release (resolución 500 por defecto). */
        fun caaUrl(mbid: String): String =
            caaUrl(mbid, 500)

        /** URL de Cover Art Archive con resolución específica (500, 1200, etc.). */
        fun caaUrl(mbid: String, resolution: Int): String =
            "https://coverartarchive.org/release/${mbid.trim()}/front-$resolution"

        /** URLs de fallback de CAA: primero la resolución alta, luego la estándar. */
        fun caaUrls(mbid: String): List<String> =
            listOf(caaUrl(mbid, 1200), caaUrl(mbid, 500))

        /**
         * A5 — arma la lista ordenada de candidatas sin tocar la red (CAA → Deezer → iTunes).
         * Las URLs repetidas se conservan una sola vez (gana la fuente de mayor prioridad).
         */
        fun coverCandidatePlan(
            mbid: String?,
            deezerUrl: String?,
            itunesUrl: String?,
            caaResolution: Int = 500
        ): List<CoverCandidate> {
            val out = LinkedHashMap<String, String>()
            if (!mbid.isNullOrBlank()) {
                putCandidate(out, caaUrl(mbid, caaResolution), "CAA")
            }
            deezerUrl?.takeIf { it.isNotBlank() }?.let { putCandidate(out, it, "Deezer") }
            itunesUrl?.takeIf { it.isNotBlank() }?.let { putCandidate(out, it, "iTunes") }
            return out.map { CoverCandidate(url = it.key, source = it.value) }
        }

        private fun putCandidate(out: MutableMap<String, String>, url: String, source: String) {
            val current = out[url]
            if (current == null || sourcePriority(source) > sourcePriority(current)) {
                out[url] = source
            }
        }

        private fun sourcePriority(source: String): Int = when (source) {
            "CAA" -> 3
            "Deezer" -> 2
            else -> 1
        }

        operator fun invoke(cache: CoverDiskCache? = null): CoverArtService = CoverArtService(
            HttpClientProvider.default.newBuilder()
                .withNetworkPolicy()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(20, TimeUnit.SECONDS)
                .build(),
            cache
        )
    }
}
