/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.glide.artistimage

import code.name.monkey.retromusic.model.Artist
import code.name.monkey.retromusic.network.AudioDbService
import code.name.monkey.retromusic.network.FanartTvService
import code.name.monkey.retromusic.network.MbArtistSearchResponse
import code.name.monkey.retromusic.network.MusicBrainzService
import code.name.monkey.retromusic.util.ArtistImageKeyProvider

/**
 * Resuelve la URL de la imagen de un artista probando varias fuentes en orden de prioridad:
 *
 * 1. Fanart.tv (fondos / logos / HD) — sólo si el usuario configuró su API key.
 * 2. TheAudioDB (fondos / thumbnails / cutouts HD) — clave pública "123" por defecto.
 * 3. Deezer (flujo actual, sin cambios; devuelve null y el fetcher lo maneja).
 *
 * El MBID del artista se resuelve vía MusicBrainz y se cachea por `artistId` para no repetir
 * la búsqueda. Toda la selección de URL/fuente es pura y testeable ([selectFanartUrl],
 * [selectAudioDbUrl], [selectMusicBrainzMbid], [selectAudioDbIdArtist]); solo la orquestación
 * (red) suspende.
 */
class ArtistImageResolver private constructor(
    private val musicBrainzService: MusicBrainzService,
    private val fanartTvService: FanartTvService,
    private val audioDbService: AudioDbService,
    private val keyProvider: ArtistImageKeyProvider
) {

    /** Cache de MBID por artistId. null = ya se buscó y no hubo resultado. */
    private val mbidCache = mutableMapOf<Long, String?>()

    /**
     * Resuelve la mejor URL de imagen para [artist]. Suspende (llamar desde un hilo/corrutina
     * adecuado). Devuelve null si ninguna fuente tuvo resultado; el llamador decide el fallback.
     * Nunca lanza: las excepciones de red se tragan y se pasa a la siguiente fuente.
     */
    suspend fun resolve(artist: Artist): String? = resolveAttribution(artist)?.url

    suspend fun resolveAttribution(artist: Artist): ArtistImageAttribution? {
        val name = artist.name
        if (name.isBlank()) return null
        val mbid = mbidFor(artist)
        if (keyProvider.hasFanartTv() && !mbid.isNullOrBlank()) {
            val fanartUrl = safe {
                fanartTvService.getArtistImages(mbid, keyProvider.fanartTvApiKey)
            }.let { selectFanartUrl(it) }
            if (!fanartUrl.isNullOrBlank()) {
                return ArtistImageAttribution.create(
                    url = fanartUrl,
                    source = "Fanart.tv",
                    localArtist = name,
                    candidateArtist = null,
                    exactIdentity = true
                )
            }
        }
        return resolveAudioDb(artist, mbid)
    }

    /**
     * A6: resuelve el logo del artista (Fanart.tv `hdlogo`/`hdmusiclogo`/`musiclogo` primero,
     * luego TheAudioDB `strArtistLogo`). Misma caché de MBID; nunca lanza.
     */
    suspend fun resolveLogo(artist: Artist): String? = resolveLogoAttribution(artist)?.url

    suspend fun resolveLogoAttribution(artist: Artist): ArtistImageAttribution? {
        val name = artist.name
        if (name.isBlank()) return null
        val mbid = mbidFor(artist)
        if (keyProvider.hasFanartTv() && !mbid.isNullOrBlank()) {
            val fanartLogo = safe {
                fanartTvService.getArtistImages(mbid, keyProvider.fanartTvApiKey)
            }.let { selectFanartLogo(it) }
            if (!fanartLogo.isNullOrBlank()) {
                return ArtistImageAttribution.create(
                    url = fanartLogo,
                    source = "Fanart.tv",
                    localArtist = name,
                    candidateArtist = null,
                    exactIdentity = true
                )
            }
        }
        val search = safe { audioDbService.searchArtist(name, keyProvider.audioDbApiKey) }
        val selected = selectAudioDbArtist(search, mbid) ?: return null
        val url = selected.strArtistLogo?.trim()?.takeIf { it.isNotBlank() } ?: return null
        return ArtistImageAttribution.create(
            url = url,
            source = "TheAudioDB",
            localArtist = name,
            candidateArtist = selected.strArtist,
            exactIdentity = !mbid.isNullOrBlank() && selected.strMusicBrainzID == mbid
        )
    }

    private suspend fun resolveAudioDb(
        artist: Artist,
        mbid: String?
    ): ArtistImageAttribution? {
        val name = artist.name
        val apiKey = keyProvider.audioDbApiKey
        val search = safe { audioDbService.searchArtist(name, apiKey) }
        val selected = selectAudioDbArtist(search, mbid) ?: return null
        val idArtist = selected.idArtist
        if (idArtist.isNullOrBlank()) return null
        val backgrounds = safe { audioDbService.getArtistBackground(idArtist, apiKey) }
        val thumbs = safe { audioDbService.getArtistThumb(idArtist, apiKey) }
        val cutouts = safe { audioDbService.getHdCutout(idArtist, apiKey) }
        val url = selectAudioDbUrl(backgrounds, thumbs, cutouts) ?: return null
        return ArtistImageAttribution.create(
            url = url,
            source = "TheAudioDB",
            localArtist = name,
            candidateArtist = selected.strArtist,
            exactIdentity = !mbid.isNullOrBlank() && selected.strMusicBrainzID == mbid
        )
    }

    private suspend fun mbidFor(artist: Artist): String? {
        if (artist.id in mbidCache) return mbidCache[artist.id]
        val resolved = selectMusicBrainzMbid(
            safe { musicBrainzService.searchArtist("artist:${artist.name}", "json") }
        )
        mbidCache[artist.id] = resolved
        return resolved
    }

    // ============================ Helpers internos ============================

    private suspend fun <T> safe(block: suspend () -> T): T? = try { block() } catch (e: Exception) { null }

    companion object {
        fun create(
            musicBrainzService: MusicBrainzService,
            fanartTvService: FanartTvService,
            audioDbService: AudioDbService,
            keyProvider: ArtistImageKeyProvider
        ): ArtistImageResolver =
            ArtistImageResolver(musicBrainzService, fanartTvService, audioDbService, keyProvider)
    }
}

// ============================ Parte pura (testeable, nivel superior) ============================

/** Elige la mejor URL de Fanart.tv: fondos/logos/HD primero, luego thumbnails/portadas. */
fun selectFanartUrl(response: FanartTvService.FanartTvResponse?): String? =
    response?.urls()?.firstOrNull { it.isNotBlank() }

/** A6: logo de Fanart.tv en orden de preferencia (hdLogo, hdMusicLogo, musicLogo). */
fun selectFanartLogo(response: FanartTvService.FanartTvResponse?): String? {
    if (response == null) return null
    return listOfNotNull(response.hdLogo, response.hdMusicLogo, response.musicLogo)
        .flatten()
        .mapNotNull { it.url?.trim()?.takeIf { u -> u.isNotBlank() } }
        .firstOrNull()
}

/** A6: logo de TheAudioDB (`strArtistLogo`) del artista que coincide con el MBID si existe. */
fun selectAudioDbLogo(search: AudioDbService.AudioDbSearchResponse?, mbid: String?): String? =
    selectAudioDbArtist(search, mbid)?.strArtistLogo?.trim()?.takeIf { it.isNotBlank() }

fun selectAudioDbArtist(
    search: AudioDbService.AudioDbSearchResponse?,
    mbid: String?
): AudioDbService.AudioDbArtist? {
    val artists = search?.artists ?: return null
    return if (!mbid.isNullOrBlank()) {
        artists.firstOrNull { it.strMusicBrainzID == mbid } ?: artists.firstOrNull()
    } else {
        artists.firstOrNull()
    }
}

/** Elige la mejor URL de TheAudioDB: backgrounds, thumbs, cutouts (en ese orden). */
fun selectAudioDbUrl(
    backgrounds: AudioDbService.AudioDbImageResponse?,
    thumbs: AudioDbService.AudioDbImageResponse?,
    cutouts: AudioDbService.AudioDbImageResponse?
): String? {
    backgrounds?.urls()?.firstOrNull { it.isNotBlank() }?.let { return it }
    thumbs?.urls()?.firstOrNull { it.isNotBlank() }?.let { return it }
    cutouts?.urls()?.firstOrNull { it.isNotBlank() }?.let { return it }
    return null
}

/**
 * Extrae el MBID del primer artista de MusicBrainz con id no blanco (respuesta ya
 * viene ordenada por score descendente de la API).
 */
fun selectMusicBrainzMbid(response: MbArtistSearchResponse?): String? =
    response?.artists?.firstOrNull { !it.id.isNullOrBlank() }?.id

/**
 * Extrae idArtist de la búsqueda de TheAudioDB, preferiendo el que coincida con [mbid]
 * si se conoce, o el primero por defecto.
 */
fun selectAudioDbIdArtist(
    search: AudioDbService.AudioDbSearchResponse?,
    mbid: String?
): String? = selectAudioDbArtist(search, mbid)?.idArtist
