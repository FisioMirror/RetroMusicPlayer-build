/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonArray
import com.google.gson.JsonObject

/**
 * Conector oficial de YouTube Music mediante YouTube Data API v3 (OAuth de Google).
 *
 * YouTube Music no ofrece una API pública propia: la forma oficial de crear/gestionar
 * playlists es la YouTube Data API v3 con playlists.insert / playlistItems.insert/delete.
 * Cada escritura consume cuota de Google (el proyecto OAuth debe tener la API habilitada y
 * cuota disponible); la app no evade cuotas ni usa PoToken.
 */
class YouTubeDataClient(
    private val http: TransferHttpClient
) : RemotePlaylistConnector {
    override val kind: ConnectorKind = ConnectorKind.YOUTUBE_MUSIC

    override fun searchTracks(accessToken: String, query: String): List<ConnectorRemoteTrack> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val url = buildString {
            append("$API_BASE/search?part=snippet&type=video&videoCategoryId=10")
            append("&maxResults=${PlaylistTransferProtocol.YOUTUBE_MAX_RESULTS}")
            append("&q=").append(encodeQuery(clean))
        }
        val json = parseJsonObject(http.request("GET", url, authHeaders(accessToken), serviceName = SERVICE))
        val items = json.array("items") ?: return emptyList()
        return items.mapNotNull { element ->
            val obj = element.asObjectOrNull() ?: return@mapNotNull null
            val videoId = obj.obj("id")?.stringOrNull("videoId") ?: return@mapNotNull null
            val snippet = obj.obj("snippet") ?: return@mapNotNull null
            val title = snippet.stringOrNull("title") ?: return@mapNotNull null
            val artist = snippet.stringOrNull("videoOwnerChannelTitle")
                ?: snippet.stringOrNull("channelTitle")
                ?: ""
            ConnectorRemoteTrack(
                id = videoId,
                title = title,
                artist = artist,
                uri = "https://www.youtube.com/watch?v=$videoId"
            )
        }
    }

    override fun myPlaylists(accessToken: String): List<ConnectorPlaylistRef> {
        val result = mutableListOf<ConnectorPlaylistRef>()
        var pageToken: String? = null
        var pages = 0
        while (pages < 10) {
            val url = buildString {
                append("$API_BASE/playlists?part=snippet,contentDetails&mine=true&maxResults=50")
                if (!pageToken.isNullOrBlank()) append("&pageToken=").append(encodeQuery(pageToken))
            }
            val json = parseJsonObject(http.request("GET", url, authHeaders(accessToken), serviceName = SERVICE))
            val items = json.array("items") ?: break
            items.forEach { element ->
                val obj = element.asObjectOrNull() ?: return@forEach
                val id = obj.stringOrNull("id") ?: return@forEach
                val name = obj.obj("snippet")?.stringOrNull("title") ?: ""
                val count = obj.obj("contentDetails")?.intOrNull("itemCount") ?: 0
                result += ConnectorPlaylistRef(id, name, count)
            }
            pages++
            pageToken = json.stringOrNull("nextPageToken") ?: break
        }
        return result
    }

    override fun existingItems(accessToken: String, playlistId: String): List<RemotePlaylistItem> {
        val result = mutableListOf<RemotePlaylistItem>()
        var pageToken: String? = null
        var pages = 0
        while (pages < 20) {
            val url = buildString {
                append("$API_BASE/playlistItems?part=snippet,contentDetails&maxResults=50")
                append("&playlistId=").append(encodeQuery(playlistId))
                if (!pageToken.isNullOrBlank()) append("&pageToken=").append(encodeQuery(pageToken))
            }
            val json = parseJsonObject(http.request("GET", url, authHeaders(accessToken), serviceName = SERVICE))
            val items = json.array("items") ?: break
            items.forEach { element ->
                val obj = element.asObjectOrNull() ?: return@forEach
                val itemId = obj.stringOrNull("id") ?: return@forEach
                val snippet = obj.obj("snippet")
                val trackId = snippet?.obj("resourceId")?.stringOrNull("videoId")
                    ?: obj.obj("contentDetails")?.stringOrNull("videoId")
                    ?: return@forEach
                result += RemotePlaylistItem(
                    itemId = itemId,
                    trackId = trackId,
                    title = snippet?.stringOrNull("title").orEmpty(),
                    artist = snippet?.stringOrNull("videoOwnerChannelTitle")
                        ?: snippet?.stringOrNull("channelTitle")
                        ?: ""
                )
            }
            pages++
            pageToken = json.stringOrNull("nextPageToken") ?: break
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
            add("snippet", JsonObject().apply {
                addProperty("title", name)
                addProperty("description", description)
            })
            add("status", JsonObject().apply {
                // YouTube solo permite private/unlisted/public; nunca forzamos público sin pedirlo.
                addProperty("privacyStatus", if (public) "public" else "private")
            })
        }
        val json = parseJsonObject(
            http.request(
                "POST",
                "$API_BASE/playlists?part=snippet,status",
                authHeaders(accessToken),
                payload.toString(),
                SERVICE
            )
        )
        val id = json.stringOrNull("id")
            ?: throw TransferApiException(0, "YouTube no devolvió el id de la playlist creada")
        return ConnectorPlaylistRef(id = id, name = name)
    }

    override fun addTracks(accessToken: String, playlistId: String, trackIds: List<String>): Int {
        val unique = trackIds.distinct()
        var added = 0
        for (videoId in unique) {
            val payload = JsonObject().apply {
                add("snippet", JsonObject().apply {
                    addProperty("playlistId", playlistId)
                    add("resourceId", JsonObject().apply {
                        addProperty("kind", "youtube#video")
                        addProperty("videoId", videoId)
                    })
                })
            }
            http.request(
                "POST",
                "$API_BASE/playlistItems?part=snippet",
                authHeaders(accessToken),
                payload.toString(),
                SERVICE
            )
            added++
        }
        return added
    }

    override fun removeItems(
        accessToken: String,
        playlistId: String,
        items: List<RemotePlaylistItem>
    ): Int {
        var removed = 0
        for (item in items) {
            if (item.itemId.isBlank()) continue
            http.request(
                "DELETE",
                "$API_BASE/playlistItems?id=${encodeQuery(item.itemId)}",
                authHeaders(accessToken),
                serviceName = SERVICE
            )
            removed++
        }
        return removed
    }

    private fun authHeaders(accessToken: String): Map<String, String> = mapOf(
        "Authorization" to "Bearer $accessToken",
        "Accept" to "application/json"
    )

    private companion object {
        const val API_BASE = "https://www.googleapis.com/youtube/v3"
        const val SERVICE = "YouTube Data API"
    }
}
