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
    suspend fun resolve(artist: Artist): String? {
        val name = artist.name
        if (name.isBlank()) return null

        // (a) Resolver MBID vía MusicBrainz (cacheado por artistId).
        val mbid = mbidCache[artist.id] ?: run {
            val resolved = selectMusicBrainzMbid(
                safe { musicBrainzService.searchArtist("artist:$name", "json") }
            )
            mbidCache[artist.id] = resolved
            resolved
        }

        // (b) Fanart.tv si hay key configurada.
        if (keyProvider.hasFanartTv() && !mbid.isNullOrBlank()) {
            val fanartUrl = safe {
                fanartTvService.getArtistImages(mbid, keyProvider.fanartTvApiKey)
            }.let { selectFanartUrl(it) }
            if (!fanartUrl.isNullOrBlank()) return fanartUrl
        }

        // (c) TheAudioDB (clave pública por defecto).
        val audioDbUrl = resolveAudioDb(name, mbid, keyProvider.audioDbApiKey)
        if (!audioDbUrl.isNullOrBlank()) return audioDbUrl

        // (d) null → el llamador (fetcher) usa Deezer como fallback.
        return null
    }

    /**
     * A6: resuelve el logo del artista (Fanart.tv `hdlogo`/`hdmusiclogo`/`musiclogo` primero,
     * luego TheAudioDB `strArtistLogo`). Misma caché de MBID; nunca lanza.
     */
    suspend fun resolveLogo(artist: Artist): String? {
        val name = artist.name
        if (name.isBlank()) return null
        val mbid = mbidCache[artist.id] ?: run {
            val resolved = selectMusicBrainzMbid(
                safe { musicBrainzService.searchArtist("artist:$name", "json") }
            )
            mbidCache[artist.id] = resolved
            resolved
        }
        if (keyProvider.hasFanartTv() && !mbid.isNullOrBlank()) {
            val fanartLogo = safe {
                fanartTvService.getArtistImages(mbid, keyProvider.fanartTvApiKey)
            }.let { selectFanartLogo(it) }
            if (!fanartLogo.isNullOrBlank()) return fanartLogo
        }
        val search = safe { audioDbService.searchArtist(name, keyProvider.audioDbApiKey) }
        return selectAudioDbLogo(search, mbid)
    }

    private suspend fun resolveAudioDb(
        name: String,
        mbid: String?,
        apiKey: String
    ): String? {
        // TheAudioDB no expone búsqueda por MBID: se busca por nombre para obtener idArtist.
        val search = safe { audioDbService.searchArtist(name, apiKey) }
        val idArtist = selectAudioDbIdArtist(search, mbid)
        if (idArtist.isNullOrBlank()) return null
        val backgrounds = safe { audioDbService.getArtistBackground(idArtist, apiKey) }
        val thumbs = safe { audioDbService.getArtistThumb(idArtist, apiKey) }
        val cutouts = safe { audioDbService.getHdCutout(idArtist, apiKey) }
        return selectAudioDbUrl(backgrounds, thumbs, cutouts)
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
fun selectAudioDbLogo(search: AudioDbService.AudioDbSearchResponse?, mbid: String?): String? {
    val artists = search?.artists ?: return null
    val selected = if (!mbid.isNullOrBlank()) {
        artists.firstOrNull { it.strMusicBrainzID == mbid } ?: artists.firstOrNull()
    } else {
        artists.firstOrNull()
    }
    return selected?.strArtistLogo?.trim()?.takeIf { it.isNotBlank() }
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
): String? {
    val artists = search?.artists ?: return null
    return if (!mbid.isNullOrBlank()) {
        artists.firstOrNull { it.strMusicBrainzID == mbid }?.idArtist
            ?: artists.firstOrNull()?.idArtist
    } else {
        artists.firstOrNull()?.idArtist
    }
}
