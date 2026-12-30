/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class YouTubeDataClientTest {

    private data class Call(
        val method: String,
        val url: String,
        val headers: Map<String, String>,
        val body: String?
    )

    private class FakeTransport : TransferHttpTransport {
        val calls = mutableListOf<Call>()
        var handler: (Call) -> TransferHttpResponse = { TransferHttpResponse(200, "{}") }

        override fun execute(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?
        ): TransferHttpResponse {
            val call = Call(method, url, headers, body)
            calls += call
            return handler(call)
        }
    }

    private fun client(transport: FakeTransport) = YouTubeDataClient(
        TransferHttpClient(transport = transport, sleeper = {}, maxAttempts = 1)
    )

    @Test
    fun searchTracksFiltraCategoriaMusicaYParseaVideoId() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """
                    {"items":[
                      {"id":{"videoId":"v1"},"snippet":{"title":"Café","videoOwnerChannelTitle":"Artista - Topic"}},
                      {"id":{"videoId":"v2"},"snippet":{"title":"Otra","channelTitle":"Canal"}},
                      {"snippet":{"title":"Sin id"}}
                    ]}
                    """.trimIndent()
                )
            }
        }

        val tracks = client(transport).searchTracks("tok", "Café & Sol")

        assertEquals(listOf("v1", "v2"), tracks.map { it.id })
        assertEquals("Artista - Topic", tracks[0].artist)
        assertEquals("Canal", tracks[1].artist)
        assertEquals("https://www.youtube.com/watch?v=v1", tracks[0].uri)
        val call = transport.calls.single()
        assertEquals("GET", call.method)
        assertEquals("Bearer tok", call.headers["Authorization"])
        assertTrue(call.url.contains("videoCategoryId=10"))
        assertTrue(call.url.contains("type=video"))
        assertTrue(call.url.contains("q=Caf%C3%A9%20%26%20Sol"))
    }

    @Test
    fun searchTracksConConsultaVaciaNoLlamaALaRed() {
        val transport = FakeTransport()

        assertTrue(client(transport).searchTracks("tok", "   ").isEmpty())
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun myPlaylistsPaginaConNextPageToken() {
        val transport = FakeTransport()
        transport.handler = { call ->
            if (!call.url.contains("pageToken=")) {
                TransferHttpResponse(
                    200,
                    """{"items":[{"id":"p1","snippet":{"title":"Lista 1"},"contentDetails":{"itemCount":4}}],"nextPageToken":"NEXT"}"""
                )
            } else {
                TransferHttpResponse(
                    200,
                    """{"items":[{"id":"p2","snippet":{"title":"Lista 2"}}]}"""
                )
            }
        }

        val playlists = client(transport).myPlaylists("tok")

        assertEquals(listOf("p1", "p2"), playlists.map { it.id })
        assertEquals(4, playlists[0].trackCount)
        assertEquals(0, playlists[1].trackCount)
        assertTrue(transport.calls[0].url.contains("mine=true"))
        assertTrue(transport.calls[1].url.contains("pageToken=NEXT"))
    }

    @Test
    fun existingItemsLeeResourceIdYPagina() {
        val transport = FakeTransport()
        transport.handler = { call ->
            if (!call.url.contains("pageToken=")) {
                TransferHttpResponse(
                    200,
                    """{"items":[{"id":"i1","snippet":{"title":"Uno","resourceId":{"videoId":"v1"},"videoOwnerChannelTitle":"A"}}],"nextPageToken":"P2"}"""
                )
            } else {
                TransferHttpResponse(
                    200,
                    """{"items":[{"id":"i2","contentDetails":{"videoId":"v2"}}]}"""
                )
            }
        }

        val items = client(transport).existingItems("tok", "pl 1")

        assertEquals(listOf("i1", "i2"), items.map { it.itemId })
        assertEquals(listOf("v1", "v2"), items.map { it.trackId })
        assertEquals("Uno", items[0].title)
        assertEquals("A", items[0].artist)
        assertTrue(transport.calls[0].url.contains("playlistId=pl%201"))
    }

    @Test
    fun createPlaylistEnviaPrivacidadYDescripcion() {
        val transport = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"id":"nueva"}""") }
        }

        val ref = client(transport).createPlaylist("tok", "Mi Lista", "Desc", public = false)

        assertEquals("nueva", ref.id)
        assertEquals("Mi Lista", ref.name)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertTrue(call.url.contains("/playlists?part=snippet,status"))
        val body = JsonParser.parseString(call.body!!).asJsonObject
        assertEquals("Mi Lista", body.getAsJsonObject("snippet").get("title").asString)
        assertEquals("Desc", body.getAsJsonObject("snippet").get("description").asString)
        assertEquals("private", body.getAsJsonObject("status").get("privacyStatus").asString)

        val publicTransport = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"id":"pub"}""") }
        }
        client(publicTransport).createPlaylist("tok", "Pública", "", public = true)
        val publicBody = JsonParser.parseString(publicTransport.calls.single().body!!).asJsonObject
        assertEquals("public", publicBody.getAsJsonObject("status").get("privacyStatus").asString)
    }

    @Test
    fun createPlaylistSinIdFalla() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, "{}") } }

        try {
            client(transport).createPlaylist("tok", "X", "", false)
            fail("Debió lanzar TransferApiException")
        } catch (expected: TransferApiException) {
            assertTrue(expected.message!!.contains("id"))
        }
    }

    @Test
    fun addTracksDeduplicaYEnviaUnInsertPorVideo() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, "{}") } }

        val added = client(transport).addTracks("tok", "pl1", listOf("v1", "v2", "v1"))

        assertEquals(2, added)
        assertEquals(2, transport.calls.size)
        transport.calls.forEach { call ->
            assertEquals("POST", call.method)
            assertTrue(call.url.contains("/playlistItems?part=snippet"))
            val snippet = JsonParser.parseString(call.body!!).asJsonObject.getAsJsonObject("snippet")
            assertEquals("pl1", snippet.get("playlistId").asString)
            assertEquals("youtube#video", snippet.getAsJsonObject("resourceId").get("kind").asString)
        }
        assertEquals(
            "v1",
            JsonParser.parseString(transport.calls[0].body!!).asJsonObject
                .getAsJsonObject("snippet").getAsJsonObject("resourceId").get("videoId").asString
        )
    }

    @Test
    fun removeItemsIgnoraItemsSinIdYEliminaPorId() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(204, "") } }

        val removed = client(transport).removeItems(
            "tok",
            "pl1",
            listOf(RemotePlaylistItem("i1", "v1"), RemotePlaylistItem("", "v2"))
        )

        assertEquals(1, removed)
        val call = transport.calls.single()
        assertEquals("DELETE", call.method)
        assertTrue(call.url.contains("/playlistItems?id=i1"))
    }

    @Test
    fun error403DeCuotaSePropagaComoForbidden() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(403, """{"error":{"message":"quotaExceeded"}}""")
            }
        }

        try {
            client(transport).myPlaylists("tok")
            fail("Debió lanzar TransferForbiddenException")
        } catch (e: TransferForbiddenException) {
            assertTrue(e.message!!.contains("cuota"))
        }
    }
}
