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
package code.name.monkey.retromusic.service.scrobble

import code.name.monkey.retromusic.network.LastFmSigner

/**
 * E4 — motivo legible del último fallo de un scrobble en cola. Se deriva del código técnico
 * que guarda el dispatcher (`lb_401`, `lfm_29`, `lb_net`…); nunca contiene credenciales.
 */
enum class ScrobbleFailureKind {
    NETWORK, RATE_LIMIT, AUTH, CONFIG, BAD_REQUEST, SERVER, UNKNOWN;

    companion object {
        fun fromCode(code: String?): ScrobbleFailureKind? {
            if (code.isNullOrBlank()) return null
            return when {
                code.endsWith("_net") || code == "lfm_malformed" -> NETWORK
                code == "lb_429" || code == "lfm_29" -> RATE_LIMIT
                code == "lb_401" || code == "lfm_9" -> AUTH
                code == "lfm_10" || code == "lfm_13" || code == "lfm_26" -> CONFIG
                code == "lb_400" || code.startsWith("lfm_malformed_4") -> BAD_REQUEST
                code.startsWith("lfm_http_5") || code.matches(Regex("lb_5\\d\\d")) ||
                    code == "lfm_11" || code == "lfm_16" -> SERVER
                else -> UNKNOWN
            }
        }
    }
}

/** Servicio de destino, para acciones por servicio (J6) y la UI de pendientes (E4). */
enum class ScrobbleService { LISTENBRAINZ, LASTFM }

/** Reglas puras de E2/E3 (sonando ahora y favoritos). */
object ScrobbleExtras {

    /** Nunca para el baúl (Regla 8), ni sin opt-in, ni sin destino, ni sin artista/título. */
    fun shouldSendExtra(
        inVault: Boolean,
        optIn: Boolean,
        hasDestination: Boolean,
        artist: String,
        title: String
    ): Boolean = !inVault && optIn && hasDestination && artist.isNotBlank() && title.isNotBlank()

    /**
     * Favoritos: solo se sincroniza un **cambio** visto sobre la misma canción. La primera
     * notificación de cada canción (al cambiar de pista) solo registra el estado.
     */
    fun isRealFavoriteChange(
        previousSongId: Long?,
        previousLoved: Boolean?,
        songId: Long,
        loved: Boolean
    ): Boolean = previousSongId == songId && previousLoved != null && previousLoved != loved

    /** Campos firmados de `track.updateNowPlaying` (duración en segundos, opcional). */
    fun lastFmNowPlayingFields(
        artist: String,
        title: String,
        album: String,
        durationMs: Long,
        apiKey: String,
        sessionKey: String,
        apiSecret: String
    ): Map<String, String> {
        val signable = LinkedHashMap<String, String>()
        signable["method"] = "track.updateNowPlaying"
        signable["api_key"] = apiKey
        signable["sk"] = sessionKey
        signable["artist"] = artist
        signable["track"] = title
        if (album.isNotBlank()) signable["album"] = album
        if (durationMs > 0) signable["duration"] = (durationMs / 1000).toString()
        return signed(signable, apiSecret)
    }

    /** Campos firmados de `track.love` / `track.unlove`. */
    fun lastFmLoveFields(
        artist: String,
        title: String,
        loved: Boolean,
        apiKey: String,
        sessionKey: String,
        apiSecret: String
    ): Map<String, String> {
        val signable = LinkedHashMap<String, String>()
        signable["method"] = if (loved) "track.love" else "track.unlove"
        signable["api_key"] = apiKey
        signable["sk"] = sessionKey
        signable["artist"] = artist
        signable["track"] = title
        return signed(signable, apiSecret)
    }

    private fun signed(signable: LinkedHashMap<String, String>, apiSecret: String): Map<String, String> {
        val fields = LinkedHashMap(signable)
        fields["api_sig"] = LastFmSigner.sign(signable, apiSecret)
        fields["format"] = "json" // después de firmar: la spec lo excluye de la firma
        return fields
    }
}
