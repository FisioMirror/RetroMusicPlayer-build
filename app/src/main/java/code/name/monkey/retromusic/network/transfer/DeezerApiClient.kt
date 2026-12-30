/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonObject

/**
 * Conector oficial de Deezer (REST API + OAuth implícito para apps móviles).
 *
 * La API de Deezer puede devolver errores de negocio con HTTP 200 y un objeto `error`; por eso
 * todas las respuestas pasan por [checked], que los convierte en [TransferApiException].
 */
class DeezerApiClient(
    private val http: TransferHttpClient
) : RemotePlaylistConnector {
    override val kind: ConnectorKind = ConnectorKind.DEEZER

    override fun searchTracks(accessToken: String, query: String): List<ConnectorRemoteTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = "$API_BASE/search/track?q=${encodeQuery(clean)}&limit=5"
        val json = checked(http.request("GET", url, serviceName = SERVICE))
        val data = json.array("data") ?: return emptyList()
        return data.mapNotNull { element ->
            val obj = element.asObjectOrNull() ?: return@mapNotNull null
            val id = obj.stringOrNull("id") ?: return@mapNotNull null
            val title = obj.stringOrNull("title") ?: return@mapNotNull null
            val artist = obj.obj("artist")?.stringOrNull("name").orEmpty()
            val album = obj.obj("album")?.stringOrNull("title").orEmpty()
            ConnectorRemoteTrack(id = id, title = title, artist = artist, album = album)
        }
    }

    override fun myPlaylists(accessToken: String): List<ConnectorPlaylistRef> {
        val result = mutableListOf<ConnectorPlaylistRef>()
        var url: String? = "$API_BASE/user/me/playlists?limit=100&access_token=${encodeQuery(accessToken)}"
        var pages = 0
        while (!url.isNullOrBlank() && pages < 5) {
            val json = checked(http.request("GET", url, serviceName = SERVICE))
            val data = json.array("data") ?: break
            data.forEach { element ->
                val obj = element.asObjectOrNull() ?: return@forEach
                val id = obj.stringOrNull("id") ?: return@forEach
                val name = obj.stringOrNull("title") ?: ""
                val count = obj.intOrNull("nb_tracks") ?: 0
                result += ConnectorPlaylistRef(id, name, count)
            }
            pages++
            url = json.stringOrNull("next")
        }
        return result
    }

    override fun existingItems(accessToken: String, playlistId: String): List<RemotePlaylistItem> {
        val url = "$API_BASE/playlist/${encodeQuery(playlistId)}/tracks" +
            "?limit=1000&access_token=${encodeQuery(accessToken)}"
        val json = checked(http.request("GET", url, serviceName = SERVICE))
        val data = json.array("data") ?: return emptyList()
        return data.mapNotNull { element ->
            val obj = element.asObjectOrNull() ?: return@mapNotNull null
            val id = obj.stringOrNull("id") ?: return@mapNotNull null
            RemotePlaylistItem(
                itemId = id,
                trackId = id,
                title = obj.stringOrNull("title").orEmpty(),
                artist = obj.obj("artist")?.stringOrNull("name").orEmpty()
            )
        }
    }

    override fun createPlaylist(
        accessToken: String,
        name: String,
        description: String,
        public: Boolean
    ): ConnectorPlaylistRef {
        // La API de Deezer crea playlists privadas por defecto; no hay parámetro de visibilidad
        // en la creación, así que respetamos el comportamiento oficial.
        val url = "$API_BASE/user/me/playlists?title=${encodeQuery(name)}" +
            "&access_token=${encodeQuery(accessToken)}"
        val json = checked(http.request("POST", url, serviceName = SERVICE))
        val id = json.stringOrNull("id")
            ?: throw TransferApiException(0, "Deezer no devolvió el id de la playlist creada")
        return ConnectorPlaylistRef(id = id, name = name)
    }

    override fun addTracks(accessToken: String, playlistId: String, trackIds: List<String>): Int {
        var added = 0
        for (chunk in PlaylistTransferProtocol.chunk(trackIds.distinct(), PlaylistTransferProtocol.DEEZER_CHUNK)) {
            val url = "$API_BASE/playlist/${encodeQuery(playlistId)}/tracks" +
                "?songs=${encodeQuery(chunk.joinToString(","))}" +
                "&access_token=${encodeQuery(accessToken)}"
            checked(http.request("POST", url, serviceName = SERVICE))
            added += chunk.size
        }
        return added
    }

    override fun removeItems(
        accessToken: String,
        playlistId: String,
        items: List<RemotePlaylistItem>
    ): Int {
        var removed = 0
        val ids = items.map { it.itemId }.filter { it.isNotBlank() }.distinct()
        for (chunk in PlaylistTransferProtocol.chunk(ids, PlaylistTransferProtocol.DEEZER_CHUNK)) {
            val url = "$API_BASE/playlist/${encodeQuery(playlistId)}/tracks" +
                "?songs=${encodeQuery(chunk.joinToString(","))}" +
                "&access_token=${encodeQuery(accessToken)}"
            checked(http.request("DELETE", url, serviceName = SERVICE))
            removed += chunk.size
        }
        return removed
    }

    private fun checked(body: String): JsonObject {
        if (body.isBlank()) return JsonObject()
        val json = parseJsonObject(body)
        val error = json.obj("error")
        if (error != null) {
            val code = error.intOrNull("code") ?: 0
            val message = error.stringOrNull("message") ?: "Error de Deezer"
            if (code == 4 || code == 300 || code == 700) {
                throw TransferAuthException("Deezer rechazó la sesión: $message")
            }
            if (code == 403) throw TransferForbiddenException("Deezer rechazó la operación: $message")
            throw TransferApiException(code, "Deezer respondió: $message")
        }
        return json
    }

    private companion object {
        const val API_BASE = "https://api.deezer.com"
        const val SERVICE = "Deezer"
    }
}
