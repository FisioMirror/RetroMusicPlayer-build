/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Conector oficial de TIDAL (API v2 JSON:API con OAuth Authorization Code + PKCE).
 *
 * - `GET /playlists?filter[owners.id]=me` lista las playlists del usuario autenticado.
 * - `POST /playlists` crea una playlist (PUBLIC o UNLISTED).
 * - `POST/DELETE /playlists/{id}/relationships/items` agrega o quita pistas en lotes de 50.
 * - `GET /searchResults?...&include=tracks,tracks.artists` busca pistas del catálogo.
 */
class TidalApiClient(
    private val http: TransferHttpClient,
    private val countryCode: String = "US"
) : RemotePlaylistConnector {
    override val kind: ConnectorKind = ConnectorKind.TIDAL

    private val country: String = countryCode.trim().uppercase().takeIf { it.length == 2 } ?: "US"

    override fun searchTracks(accessToken: String, query: String): List<ConnectorRemoteTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = "$API_BASE/searchResults?filter[query]=${encodeQuery(clean)}" +
            "&include=tracks,tracks.artists&countryCode=$country"
        val json = parseJsonObject(http.request("GET", url, headers(accessToken), serviceName = SERVICE))
        val included = json.array("included") ?: return emptyList()
        val trackObjects = linkedMapOf<String, JsonObject>()
        val artistNames = mutableMapOf<String, String>()
        val includedTrackOrder = mutableListOf<String>()
        included.forEach { element ->
            val obj = element.asObjectOrNull() ?: return@forEach
            val type = obj.stringOrNull("type") ?: return@forEach
            val id = obj.stringOrNull("id") ?: return@forEach
            when (type) {
                "tracks" -> {
                    trackObjects[id] = obj
                    includedTrackOrder += id
                }
                "artists" -> obj.obj("attributes")?.stringOrNull("name")?.let { artistNames[id] = it }
            }
        }
        val orderedIds = mutableListOf<String>()
        json.array("data")?.forEach { element ->
            val rel = element.asObjectOrNull()
                ?.obj("relationships")?.obj("tracks")?.array("data")
            rel?.forEach { ref ->
                val obj = ref.asObjectOrNull() ?: return@forEach
                if (obj.stringOrNull("type") == "tracks") {
                    obj.stringOrNull("id")?.let { if (it !in orderedIds) orderedIds += it }
                }
            }
        }
        if (orderedIds.isEmpty()) orderedIds += includedTrackOrder
        return orderedIds.mapNotNull { id ->
            val obj = trackObjects[id] ?: return@mapNotNull null
            val title = obj.obj("attributes")?.stringOrNull("title") ?: return@mapNotNull null
            val artistIds = obj.obj("relationships")?.obj("artists")?.array("data")
                ?.mapNotNull { ref -> ref.asObjectOrNull()?.stringOrNull("id") }
                .orEmpty()
            val artist = artistIds.mapNotNull { artistNames[it] }.distinct().joinToString(", ")
            ConnectorRemoteTrack(id = id, title = title, artist = artist)
        }.take(10)
    }

    override fun myPlaylists(accessToken: String): List<ConnectorPlaylistRef> {
        val result = mutableListOf<ConnectorPlaylistRef>()
        var url: String? = "$API_BASE/playlists?filter[owners.id]=me&countryCode=$country"
        var pages = 0
        while (!url.isNullOrBlank() && pages < 10) {
            val json = parseJsonObject(http.request("GET", url, headers(accessToken), serviceName = SERVICE))
            val data = json.array("data") ?: break
            data.forEach { element ->
                val obj = element.asObjectOrNull() ?: return@forEach
                if (obj.stringOrNull("type") != "playlists") return@forEach
                val id = obj.stringOrNull("id") ?: return@forEach
                val name = obj.obj("attributes")?.stringOrNull("name") ?: ""
                result += ConnectorPlaylistRef(id, name)
            }
            pages++
            url = json.obj("links")?.stringOrNull("next")
        }
        return result
    }

    override fun existingItems(accessToken: String, playlistId: String): List<RemotePlaylistItem> {
        val result = mutableListOf<RemotePlaylistItem>()
        var url: String? = "$API_BASE/playlists/${encodeQuery(playlistId)}/relationships/items?countryCode=$country"
        var pages = 0
        while (!url.isNullOrBlank() && pages < 20) {
            val json = parseJsonObject(http.request("GET", url, headers(accessToken), serviceName = SERVICE))
            val data = json.array("data") ?: break
            data.forEach { element ->
                val obj = element.asObjectOrNull() ?: return@forEach
                val id = obj.stringOrNull("id") ?: return@forEach
                val type = obj.stringOrNull("type").orEmpty()
                if (type == "tracks" || type == "videos") {
                    result += RemotePlaylistItem(itemId = id, trackId = id)
                }
            }
            pages++
            url = json.obj("links")?.stringOrNull("next")
        }
        return result
    }

    override fun createPlaylist(
        accessToken: String,
        name: String,
        description: String,
        public: Boolean
    ): ConnectorPlaylistRef {
        val payload = JsonObject().apply {
            add("data", JsonObject().apply {
                addProperty("type", "playlists")
                add("attributes", JsonObject().apply {
                    addProperty("name", name.take(250))
                    if (description.isNotBlank()) addProperty("description", description.take(500))
                    addProperty("accessType", if (public) "PUBLIC" else "UNLISTED")
                })
            })
        }
        val json = parseJsonObject(
            http.request("POST", "$API_BASE/playlists", headers(accessToken), payload.toString(), SERVICE)
        )
        val id = json.obj("data")?.stringOrNull("id")
            ?: throw TransferApiException(0, "TIDAL no devolvió el id de la playlist creada")
        val returnedName = json.obj("data")?.obj("attributes")?.stringOrNull("name") ?: name
        return ConnectorPlaylistRef(id = id, name = returnedName)
    }

    override fun addTracks(accessToken: String, playlistId: String, trackIds: List<String>): Int {
        var added = 0
        for (chunk in PlaylistTransferProtocol.chunk(trackIds.distinct(), PlaylistTransferProtocol.TIDAL_CHUNK)) {
            val data = JsonArray().apply {
                chunk.forEach { id ->
                    add(JsonObject().apply {
                        addProperty("id", id)
                        addProperty("type", "tracks")
                    })
                }
            }
            val payload = JsonObject().apply { add("data", data) }
            http.request(
                "POST",
                "$API_BASE/playlists/${encodeQuery(playlistId)}/relationships/items",
                headers(accessToken),
                payload.toString(),
                SERVICE
            )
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
        for (chunk in PlaylistTransferProtocol.chunk(ids, PlaylistTransferProtocol.TIDAL_CHUNK)) {
            val data = JsonArray().apply {
                chunk.forEach { id ->
                    add(JsonObject().apply {
                        addProperty("id", id)
                        addProperty("type", "tracks")
                    })
                }
            }
            val payload = JsonObject().apply { add("data", data) }
            http.request(
                "DELETE",
                "$API_BASE/playlists/${encodeQuery(playlistId)}/relationships/items",
                headers(accessToken),
                payload.toString(),
                SERVICE
            )
            removed += chunk.size
        }
        return removed
    }

    private fun headers(accessToken: String): Map<String, String> = mapOf(
        "Authorization" to "Bearer $accessToken",
        "Accept" to "application/vnd.api+json",
        "Content-Type" to "application/vnd.api+json"
    )

    private companion object {
        const val API_BASE = "https://openapi.tidal.com/v2"
        const val SERVICE = "TIDAL"
    }
}
