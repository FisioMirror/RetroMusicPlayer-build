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
package code.name.monkey.retromusic.repository

import android.content.Context
import android.util.LruCache
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.network.AcoustidReleaseGroup
import code.name.monkey.retromusic.network.AcoustidService
import code.name.monkey.retromusic.network.AuddService
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.HttpRateLimiter
import code.name.monkey.retromusic.network.MbRelease
import code.name.monkey.retromusic.network.MusicBrainzService
import code.name.monkey.retromusic.service.djia.MusicTextSimilarity
import code.name.monkey.retromusic.service.identify.FingerprintService
import code.name.monkey.retromusic.service.metadata.ReleaseGroupSelector
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.util.IdentifyKeyProvider
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.TitleCleaner
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import java.util.Locale

/** Resultado de identificar un archivo. Nunca expone credenciales ni la huella cruda. */
data class IdentifyResult(
    val ok: Boolean,
    val track: IdentifiedTrack? = null,
    val error: String? = null,
    val fromCache: Boolean = false
)

data class IdentifyCandidatesResult(
    val candidates: List<IdentifiedTrack> = emptyList(),
    val error: String? = null
)

data class IdentifiedTrack(
    val acoustId: String?,
    val mbid: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val genre: String?,
    val year: Int?,
    val score: Float,
    val durationSeconds: Int,
    val coverUrl: String? = null,
    val source: String = "AcoustID",
    val previewUrl: String? = null
)

internal fun hasHighConfidenceArtistMismatch(
    currentTitle: String,
    currentArtist: String,
    identified: IdentifiedTrack
): Boolean {
    val identifiedTitle = identified.title ?: return false
    val identifiedArtist = identified.artist ?: return false
    if (identified.score < MIN_ARTIST_MISMATCH_SCORE) return false

    val normalizedCurrentTitle = normalizeIdentity(currentTitle)
    if (normalizedCurrentTitle.isBlank() ||
        normalizedCurrentTitle != normalizeIdentity(identifiedTitle)
    ) {
        return false
    }

    val normalizedIdentifiedArtist = normalizeIdentity(identifiedArtist)
    if (normalizedIdentifiedArtist.isBlank()) return false

    val normalizedCurrentArtist = normalizeIdentity(currentArtist)
    if (normalizedCurrentArtist.isBlank() || normalizedCurrentArtist == normalizedIdentifiedArtist) {
        return false
    }
    val artistCredits = currentArtist.split(ARTIST_CREDIT_SEPARATOR)
        .map(::normalizeIdentity)
        .filter(String::isNotBlank)
    return normalizedIdentifiedArtist !in artistCredits
}

private fun normalizeIdentity(value: String): String =
    Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "")
        .lowercase(Locale.ROOT)
        .filter(Char::isLetterOrDigit)

private const val MIN_ARTIST_MISMATCH_SCORE = 85f
private const val ACOUSTID_ERROR_USER_KEY_REQUIRED = 21
private val ARTIST_CREDIT_SEPARATOR =
    Regex("""(?i)\s*(?:[,;]|&|\bfeat(?:uring)?\.?|\bft\.?|\bwith\b|\band\b)\s*""")

internal fun isVaultIdentificationFile(context: Context?, file: File): Boolean {
    val ctx = context ?: return true
    return try {
        VaultCryptoStore.isVaultPath(ctx, file.absolutePath)
    } catch (_: Exception) {
        true
    }
}

/**
 * C1 — Identifica audio con AudD cuando el usuario habilitó el envío, conserva AcoustID
 * como proveedor legado explícito y siempre ofrece búsqueda textual como fallback.
 * Los archivos del baúl se bloquean antes de cualquier llamada de red.
 */
class IdentifyRepository(
    private val acoustid: AcoustidService,
    private val audd: AuddService,
    private val musicBrainz: MusicBrainzService,
    private val keys: IdentifyKeyProvider,
    private val covers: CoverArtService = CoverArtService(),
    private val context: Context? = null,
    private val persistentCache: IdentifyCacheRepository? = null
) {
    private val cache = LruCache<String, IdentifyResult>(32)
    private val candidateCache = LruCache<String, IdentifyCandidatesResult>(32)

    suspend fun identify(file: File): IdentifyResult = withContext(Dispatchers.IO) {
        if (isVault(file)) {
            return@withContext IdentifyResult(ok = false, error = "Identificación no disponible para el baúl.")
        }
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        cache.get(cacheKey)?.let { return@withContext it.copy(fromCache = true) }
        if (!PreferenceUtil.networkMetadataEnabled) {
            return@withContext IdentifyResult(
                ok = false,
                error = context?.getString(R.string.network_metadata_disabled)
                    ?: "La red de metadatos está desactivada."
            )
        }
        val primary = identifyPrimary(file)
        if (primary.ok) return@withContext primary
        val fallback = identifyText(file)
        if (fallback.ok) fallback else primary
    }

    private suspend fun identifyPrimary(file: File): IdentifyResult = when {
        keys.canIdentifyWithAudd() -> identifyAudd(file)
        keys.canIdentifyWithAcoustid() -> identifyAcoustid(file)
        else -> IdentifyResult(
            ok = false,
            error = "Configurá AudD con tu token y autorizá el envío del audio, o elegí AcoustID como proveedor legado."
        )
    }

    private suspend fun identifyAudd(file: File): IdentifyResult = withContext(Dispatchers.IO) {
        if (file.length() > AuddService.MAX_FILE_BYTES) {
            return@withContext IdentifyResult(
                ok = false,
                error = "AudD no admite archivos de más de 10 MB en reconocimiento estándar."
            )
        }
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        cache.get(cacheKey)?.let { return@withContext it.copy(fromCache = true) }
        persistentCache?.resultFor(file)
            ?.takeIf { it.ok && it.track?.source?.equals("AudD", ignoreCase = true) == true }
            ?.let { cached ->
                cache.put(cacheKey, cached)
                return@withContext cached
            }
        val response = try {
            HttpRateLimiter.acquire(HttpRateLimiter.AUDD, HttpRateLimiter.AUDD_INTERVAL_MS)
            audd.recognizeFile(keys.auddToken, file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext IdentifyResult(
                ok = false,
                error = "AudD no respondió (${e.javaClass.simpleName}). No se reintentó el envío automáticamente."
            )
        }
        if (!response.status.equals("success", ignoreCase = true)) {
            return@withContext IdentifyResult(
                ok = false,
                error = "AudD: ${AuddResponseMapper.errorMessage(response) ?: "error desconocido"}"
            )
        }
        val track = AuddResponseMapper.toTrack(response) ?: return@withContext IdentifyResult(
            ok = false,
            error = "Sin coincidencias en AudD."
        )
        val result = IdentifyResult(ok = true, track = track)
        cache.put(cacheKey, result)
        persistentCache?.saveResult(file, null, result)
        result
    }

    private suspend fun identifyAcoustid(file: File): IdentifyResult = withContext(Dispatchers.IO) {
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        cache.get(cacheKey)?.let { return@withContext it.copy(fromCache = true) }
        persistentCache?.resultFor(file)
            ?.takeIf { it.ok && it.track?.source?.equals("AcoustID", ignoreCase = true) == true }
            ?.let { cached ->
                cache.put(cacheKey, cached)
                return@withContext cached
            }

        if (!keys.hasAppKey()) {
            val r = IdentifyResult(
                ok = false,
                error = "Falta la key de AcoustID. Configurala en Preferencias → DJ IA."
            )
            cache.put(cacheKey, r)
            return@withContext r
        }

        val fingerprint = persistentCache?.fingerprintFor(file)
            ?: FingerprintService.generateFingerprint(file)
            ?: return@withContext IdentifyResult(
                ok = false,
                error = FingerprintService.lastError()
                    ?: "No se pudo generar la huella (librería nativa no disponible o archivo ilegible)."
            )
        persistentCache?.saveFingerprint(file, fingerprint)
        val (duration, fp) = fingerprint

        val response = try {
            // I4: AcoustID recomienda no superar ~3 req/s. El limitador encadena las
            // llamadas y absorbe 429/503 con backoff; si se agotan los intentos devuelve null.
            HttpRateLimiter.withRetryOnRateLimit {
                HttpRateLimiter.acquire(
                    HttpRateLimiter.ACOUSTID,
                    HttpRateLimiter.ACOUSTID_INTERVAL_MS
                )
                acoustid.lookupPost(
                    client = keys.appKey,
                    fingerprint = fp,
                    duration = duration,
                    user = keys.userKey.ifBlank { null },
                    appKey = keys.appKey,
                    userKey = keys.userKey.ifBlank { null }
                )
            } ?: return@withContext IdentifyResult(
                ok = false,
                error = "AcoustID está limitando pedidos; probá de nuevo en unos segundos."
            )
        } catch (e: Exception) {
            // No logueamos la excepción: podría incluir la URL con la huella.
            return@withContext IdentifyResult(
                ok = false,
                error = "AcoustID no respondió (${e.javaClass.simpleName})."
            )
        }

        if (!response.status.equals("ok", ignoreCase = true)) {
            return@withContext IdentifyResult(
                ok = false,
                error = acoustidErrorMessage(response)
            )
        }

        val bestResult = response.results?.maxByOrNull { it.score ?: 0.0 }
        val bestRecording = bestResult?.recordings?.maxByOrNull { it.sources ?: 0 }
        if (bestRecording?.id.isNullOrBlank()) {
            return@withContext IdentifyResult(ok = false, error = "Sin coincidencias en AcoustID.")
        }

        val mbid = bestRecording!!.id!!
        val enriched = try {
            // I4: MusicBrainz exige ~1 req/s; comparte cupo con MetadataRepository.
            HttpRateLimiter.withRetryOnRateLimit {
                HttpRateLimiter.acquire(
                    HttpRateLimiter.MUSICBRAINZ,
                    HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS
                )
                musicBrainz.getRecording(mbid)
            }
        } catch (e: Exception) {
            null // El enriquecimiento es best-effort; AcoustID ya nos dio título/artista/álbum.
        }

        val genre = enriched?.genres
            ?.filter { !it.name.isNullOrBlank() }
            ?.maxByOrNull { it.count ?: 0 }
            ?.name
        val year = enriched?.firstReleaseDate?.take(4)?.toIntOrNull()

        val track = IdentifiedTrack(
            acoustId = bestResult?.id,
            mbid = mbid,
            title = enriched?.title?.takeIf { it.isNotBlank() } ?: bestRecording.title,
            artist = enriched?.artistCredit?.firstOrNull()?.let {
                it.name ?: it.artist?.name
            }?.takeIf { it.isNotBlank() }
                ?: bestRecording.artists?.firstOrNull()?.name,
            album = bestReleaseTitleFromAcoustid(bestRecording.releaseGroups)
                ?: bestReleaseTitle(enriched?.releases),
            genre = genre,
            year = year,
            score = ((bestResult?.score ?: 0.0) * 100).toFloat(),
            durationSeconds = duration
        )
        val result = IdentifyResult(ok = true, track = track)
        cache.put(cacheKey, result)
        persistentCache?.saveResult(file, fingerprint, result)
        result
    }

    suspend fun identifyCandidates(file: File): IdentifyCandidatesResult = withContext(Dispatchers.IO) {
        if (isVault(file)) {
            return@withContext IdentifyCandidatesResult(error = "Identificación no disponible para el baúl.")
        }
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        candidateCache.get(cacheKey)?.let { return@withContext it }
        if (!PreferenceUtil.networkMetadataEnabled) {
            return@withContext IdentifyCandidatesResult(
                error = context?.getString(R.string.network_metadata_disabled)
                    ?: "La red de metadatos está desactivada."
            )
        }
        val primary = identifyPrimaryCandidates(file)
        if (primary.candidates.isNotEmpty()) return@withContext primary
        val fallback = textCandidates(file)
        if (fallback.isEmpty()) return@withContext primary
        val result = IdentifyCandidatesResult(candidates = fallback)
        candidateCache.put("${file.absolutePath}:${file.lastModified()}", result)
        result
    }

    private suspend fun identifyPrimaryCandidates(file: File): IdentifyCandidatesResult = when {
        keys.canIdentifyWithAudd() -> {
            val identified = identifyAudd(file)
            val track = identified.track
            if (identified.ok && track != null) {
                IdentifyCandidatesResult(candidates = listOf(track))
            } else {
                IdentifyCandidatesResult(error = identified.error)
            }
        }
        keys.canIdentifyWithAcoustid() -> identifyAcoustidCandidates(file)
        else -> IdentifyCandidatesResult(
            error = "Configurá AudD con tu token y autorizá el envío del audio, o elegí AcoustID como proveedor legado."
        )
    }

    private suspend fun identifyAcoustidCandidates(file: File): IdentifyCandidatesResult = withContext(Dispatchers.IO) {
        val cacheKey = "${file.absolutePath}:${file.lastModified()}"
        candidateCache.get(cacheKey)?.let { return@withContext it }
        persistentCache?.candidatesFor(file)
            ?.takeIf { result -> result.candidates.isNotEmpty() &&
                result.candidates.all { it.source.equals("AcoustID", ignoreCase = true) } }
            ?.let { cached ->
                candidateCache.put(cacheKey, cached)
                return@withContext cached
            }
        if (!keys.hasAppKey()) {
            return@withContext IdentifyCandidatesResult(
                error = "Falta la key de AcoustID. Configurala en Preferencias → DJ IA."
            )
        }
        val fingerprint = persistentCache?.fingerprintFor(file)
            ?: FingerprintService.generateFingerprint(file)
            ?: return@withContext IdentifyCandidatesResult(
                error = FingerprintService.lastError()
                    ?: "No se pudo generar la huella (librería nativa no disponible o archivo ilegible)."
            )
        persistentCache?.saveFingerprint(file, fingerprint)
        val (duration, fp) = fingerprint
        val response = try {
            HttpRateLimiter.withRetryOnRateLimit {
                HttpRateLimiter.acquire(
                    HttpRateLimiter.ACOUSTID,
                    HttpRateLimiter.ACOUSTID_INTERVAL_MS
                )
                acoustid.lookupPost(
                    client = keys.appKey,
                    fingerprint = fp,
                    duration = duration,
                    user = keys.userKey.ifBlank { null },
                    appKey = keys.appKey,
                    userKey = keys.userKey.ifBlank { null }
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return@withContext IdentifyCandidatesResult(
                error = "AcoustID no respondió (${e.javaClass.simpleName})."
            )
        } ?: return@withContext IdentifyCandidatesResult(
            error = "AcoustID está limitando pedidos; probá de nuevo en unos segundos."
        )
        if (!response.status.equals("ok", ignoreCase = true)) {
            return@withContext IdentifyCandidatesResult(
                error = acoustidErrorMessage(response)
            )
        }
        val candidates = response.results.orEmpty().flatMap { result ->
            val score = ((result.score ?: 0.0) * 100).toFloat()
            result.recordings.orEmpty().mapNotNull { recording ->
                if (recording.id.isNullOrBlank()) return@mapNotNull null
                IdentifiedTrack(
                    acoustId = result.id,
                    mbid = recording.id,
                    title = recording.title,
                    artist = recording.artists?.firstOrNull()?.name,
                    album = bestReleaseTitleFromAcoustid(recording.releaseGroups),
                    genre = null,
                    year = null,
                    score = score,
                    durationSeconds = duration
                )
            }
        }.sortedWith(
            compareByDescending<IdentifiedTrack> { it.score }
                .thenBy { it.title.orEmpty() }
                .thenBy { it.artist.orEmpty() }
        ).distinctBy { it.mbid }.take(5)
        val result = if (candidates.isEmpty()) {
            IdentifyCandidatesResult(error = "Sin coincidencias en AcoustID.")
        } else {
            IdentifyCandidatesResult(candidates = candidates)
        }
        candidateCache.put(cacheKey, result)
        persistentCache?.saveCandidates(file, fingerprint, result)
        result
    }

    /**
     * C1: mensaje de error de AcoustID. El código 21 (`user_key_required`) indica que falta
     * la user key personal (obligatoria desde el 1-ene-2027); se explica dónde cargarla en
     * lugar de mostrar el mensaje crudo de la API.
     */
    private fun acoustidErrorMessage(response: code.name.monkey.retromusic.network.AcoustidResponse): String {
        val code = response.error?.code
        if (code == ACOUSTID_ERROR_USER_KEY_REQUIRED) {
            return context?.getString(R.string.identify_acoustid_user_key_required)
                ?: "AcoustID requiere tu user key personal. Cargala en el editor de etiquetas → Identificar (AcoustID legado)."
        }
        return "AcoustID: ${response.error?.message ?: "error ${code ?: "desconocido"}"}"
    }

    /** A3: selecciona el mejor release de MusicBrainz (id, título, fecha) en lugar de tomar el primero. */
    private fun bestReleaseTitle(releases: List<MbRelease>?): String? {
        if (releases.isNullOrEmpty()) return null
        val candidates = releases.map { r ->
            val date = r.date.orEmpty()
            ReleaseGroupSelector.ReleaseInfo(
                id = r.id.orEmpty(),
                title = r.title.orEmpty(),
                type = "",
                year = date.take(4).toIntOrNull() ?: 0,
                country = "",
                isOfficial = true,
                date = date
            )
        }
        return ReleaseGroupSelector.selectBestRelease(candidates)?.selected?.title
    }

    /** A3: selecciona el mejor release group de AcoustID (id, título, tipo) en lugar de tomar el primero. */
    private fun bestReleaseTitleFromAcoustid(groups: List<AcoustidReleaseGroup>?): String? {
        if (groups.isNullOrEmpty()) return null
        val candidates = groups.map { g ->
            ReleaseGroupSelector.ReleaseInfo(
                id = g.id.orEmpty(),
                title = g.title.orEmpty(),
                type = g.type.orEmpty()
            )
        }
        return ReleaseGroupSelector.selectBestRelease(candidates)?.selected?.title
    }

    private fun isVault(file: File): Boolean = isVaultIdentificationFile(context, file)

    private suspend fun identifyText(file: File): IdentifyResult {
        val track = textCandidates(file).firstOrNull() ?: return IdentifyResult(ok = false)
        val result = IdentifyResult(ok = true, track = track)
        cache.put("${file.absolutePath}:${file.lastModified()}", result)
        return result
    }

    private suspend fun textCandidates(file: File): List<IdentifiedTrack> {
        val (localTitle, localArtist) = readLocalIdentity(file)
        if (localTitle.isBlank()) return emptyList()
        val candidates = try {
            covers.searchTrackCandidates(localTitle, localArtist)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
        return candidates.map { candidate ->
            val artistScore = MusicTextSimilarity.artistScore(localArtist, candidate.artist)
            val titleScore = MusicTextSimilarity.titleScore(localTitle, candidate.title)
            val durationScore = MusicTextSimilarity.durationScore(null, candidate.durationSeconds)
            val score = ((artistScore * 0.50f + titleScore * 0.35f + durationScore * 0.15f) * 100f)
                .coerceIn(0f, 100f)
            IdentifiedTrack(
                acoustId = null,
                mbid = null,
                title = candidate.title,
                artist = candidate.artist,
                album = candidate.album,
                genre = candidate.genre,
                year = candidate.year,
                score = score,
                durationSeconds = candidate.durationSeconds ?: 0,
                coverUrl = candidate.coverUrl,
                source = candidate.source
            )
        }.sortedWith(
            compareByDescending<IdentifiedTrack> { it.score }
                .thenBy { it.title.orEmpty() }
                .thenBy { it.artist.orEmpty() }
        ).distinctBy {
            listOf(it.title, it.artist, it.album)
        }.take(5)
    }

    private fun readLocalIdentity(file: File): Pair<String, String> {
        val fallbackTitle = TitleCleaner.clean(file.nameWithoutExtension)
        return try {
            val tag = AudioFileIO.read(file).tag
            val title = tag.getFirst(FieldKey.TITLE)?.trim().orEmpty()
            val artist = tag.getFirst(FieldKey.ARTIST)?.trim().orEmpty()
            (title.ifBlank { fallbackTitle }) to artist
        } catch (_: Exception) {
            fallbackTitle to ""
        }
    }

    suspend fun enrichCandidate(track: IdentifiedTrack): IdentifiedTrack = withContext(Dispatchers.IO) {
        val mbid = track.mbid?.takeIf(String::isNotBlank) ?: return@withContext track
        persistentCache?.trackForMbid(mbid)?.let { cached -> return@withContext cached }
        val enriched = try {
            HttpRateLimiter.withRetryOnRateLimit {
                HttpRateLimiter.acquire(
                    HttpRateLimiter.MUSICBRAINZ,
                    HttpRateLimiter.MUSICBRAINZ_INTERVAL_MS
                )
                musicBrainz.getRecording(mbid)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val release = enriched?.releases?.firstOrNull()
        val title = enriched?.title?.takeIf(String::isNotBlank) ?: track.title
        val artist = enriched?.artistCredit?.firstOrNull()?.let {
            it.name ?: it.artist?.name
        }?.takeIf(String::isNotBlank) ?: track.artist
        val genre = enriched?.genres
            ?.filter { !it.name.isNullOrBlank() }
            ?.maxByOrNull { it.count ?: 0 }
            ?.name
            ?: track.genre
        val year = enriched?.firstReleaseDate?.take(4)?.toIntOrNull()
            ?: release?.date?.take(4)?.toIntOrNull()
            ?: track.year
        val coverUrl = try {
            HttpRateLimiter.withRetryOnRateLimit {
                HttpRateLimiter.acquire(
                    HttpRateLimiter.COVER_ART,
                    HttpRateLimiter.COVER_ART_INTERVAL_MS
                )
                covers.fetchBestCover(
                    mbid = release?.id ?: mbid,
                    title = title.orEmpty(),
                    artist = artist
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            track.coverUrl
        }
        track.copy(
            title = title,
            artist = artist,
            album = release?.title?.takeIf(String::isNotBlank) ?: track.album,
            genre = genre,
            year = year,
            coverUrl = coverUrl ?: track.coverUrl,
            source = track.source
        )
    }

    suspend fun clearCache() {
        cache.evictAll()
        candidateCache.evictAll()
        persistentCache?.clear()
    }
}
