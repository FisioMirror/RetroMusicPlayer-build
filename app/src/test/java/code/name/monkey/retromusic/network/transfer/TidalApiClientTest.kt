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

class TidalApiClientTest {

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

    private fun client(transport: FakeTransport, country: String = "AR") = TidalApiClient(
        http = TransferHttpClient(transport = transport, sleeper = {}, maxAttempts = 1),
        countryCode = country
    )

    @Test
    fun searchTracksOrdenaPorRelacionYResuelveArtistasIncluidos() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """
                    {
                      "data":[{"type":"searchResults","relationships":{"tracks":{"data":[
                        {"type":"tracks","id":"t2"},{"type":"tracks","id":"t1"}
                      ]}}}],
                      "included":[
                        {"type":"tracks","id":"t1","attributes":{"title":"Uno"},"relationships":{"artists":{"data":[{"type":"artists","id":"a1"}]}}},
                        {"type":"tracks","id":"t2","attributes":{"title":"Dos"},"relationships":{"artists":{"data":[{"type":"artists","id":"a1"},{"type":"artists","id":"a2"}]}}},
                        {"type":"artists","id":"a1","attributes":{"name":"Artista A"}},
                        {"type":"artists","id":"a2","attributes":{"name":"Artista B"}}
                      ]
                    }
                    """.trimIndent()
                )
            }
        }

        val tracks = client(transport).searchTracks("tok", "café sol")

        assertEquals(listOf("t2", "t1"), tracks.map { it.id })
        assertEquals("Dos", tracks[0].title)
        assertEquals("Artista A, Artista B", tracks[0].artist)
        assertEquals("Artista A", tracks[1].artist)
        val call = transport.calls.single()
        assertEquals("Bearer tok", call.headers["Authorization"])
        assertEquals("application/vnd.api+json", call.headers["Accept"])
        assertTrue(call.url.contains("/searchResults?filter[query]=caf%C3%A9%20sol"))
        assertTrue(call.url.contains("include=tracks,tracks.artists"))
        assertTrue(call.url.contains("countryCode=AR"))
    }

    @Test
    fun searchTracksSinRelacionUsaElOrdenDeIncluded() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """
                    {"included":[
                      {"type":"tracks","id":"t1","attributes":{"title":"Uno"}},
                      {"type":"tracks","id":"t2","attributes":{"title":"Dos"}}
                    ]}
                    """.trimIndent()
                )
            }
        }

        val tracks = client(transport).searchTracks("tok", "x")

        assertEquals(listOf("t1", "t2"), tracks.map { it.id })
        assertEquals("", tracks[0].artist)
    }

    @Test
    fun myPlaylistsPaginaConLinksNext() {
        val transport = FakeTransport()
        transport.handler = { call ->
            if (!call.url.contains("page[cursor]=")) {
                TransferHttpResponse(
                    200,
                    """{"data":[{"type":"playlists","id":"p1","attributes":{"name":"Lista 1"}}],"links":{"next":"https://openapi.tidal.com/v2/playlists?page[cursor]=abc"}}"""
                )
            } else {
                TransferHttpResponse(
                    200,
                    """{"data":[{"type":"playlists","id":"p2","attributes":{"name":"Lista 2"}}]}"""
                )
            }
        }

        val playlists = client(transport).myPlaylists("tok")

        assertEquals(listOf("p1", "p2"), playlists.map { it.id })
        assertEquals("Lista 1", playlists[0].name)
        assertTrue(transport.calls[0].url.contains("filter[owners.id]=me"))
        assertTrue(transport.calls[0].url.contains("countryCode=AR"))
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun existingItemsSoloTomaTracksYVideos() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """{"data":[{"type":"tracks","id":"t1"},{"type":"videos","id":"v1"},{"type":"playlists","id":"x"}]}"""
                )
            }
        }

        val items = client(transport).existingItems("tok", "pl1")

        assertEquals(listOf("t1", "v1"), items.map { it.itemId })
        assertEquals(items.map { it.trackId }, items.map { it.itemId })
        assertTrue(transport.calls.single().url.contains("/playlists/pl1/relationships/items?countryCode=AR"))
    }

    @Test
    fun createPlaylistEnviaJsonApiConAccessType() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """{"data":{"type":"playlists","id":"nueva","attributes":{"name":"Mi Lista"}}}"""
                )
            }
        }

        val ref = client(transport).createPlaylist("tok", "Mi Lista", "Desc", public = false)

        assertEquals("nueva", ref.id)
        assertEquals("Mi Lista", ref.name)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertTrue(call.url.endsWith("/v2/playlists"))
        assertEquals("application/vnd.api+json", call.headers["Content-Type"])
        val data = JsonParser.parseString(call.body!!).asJsonObject.getAsJsonObject("data")
        assertEquals("playlists", data.get("type").asString)
        val attrs = data.getAsJsonObject("attributes")
        assertEquals("Mi Lista", attrs.get("name").asString)
        assertEquals("Desc", attrs.get("description").asString)
        assertEquals("UNLISTED", attrs.get("accessType").asString)

        val publicTransport = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"data":{"type":"playlists","id":"p","attributes":{"name":"P"}}}""") }
        }
        client(publicTransport).createPlaylist("tok", "P", "", public = true)
        val publicAttrs = JsonParser.parseString(publicTransport.calls.single().body!!)
            .asJsonObject.getAsJsonObject("data").getAsJsonObject("attributes")
        assertEquals("PUBLIC", publicAttrs.get("accessType").asString)
    }

    @Test
    fun createPlaylistSinIdFalla() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, """{"data":{"type":"playlists"}}""") } }

        try {
            client(transport).createPlaylist("tok", "X", "", false)
            fail("Debió lanzar TransferApiException")
        } catch (expected: TransferApiException) {
            assertTrue(expected.message!!.contains("id"))
        }
    }

    @Test
    fun addTracksDivideEnLotesDe50ConFormatoJsonApi() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, "") } }
        val ids = (1..120).map { "t$it" }

        val added = client(transport).addTracks("tok", "pl1", ids)

        assertEquals(120, added)
        assertEquals(3, transport.calls.size)
        assertEquals(listOf(50, 50, 20), transport.calls.map { call ->
            JsonParser.parseString(call.body!!).asJsonObject.getAsJsonArray("data").size()
        })
        transport.calls.forEach { call ->
            assertEquals("POST", call.method)
            assertTrue(call.url.endsWith("/playlists/pl1/relationships/items"))
        }
        val first = JsonParser.parseString(transport.calls[0].body!!).asJsonObject.getAsJsonArray("data")[0].asJsonObject
        assertEquals("tracks", first.get("type").asString)
        assertEquals("t1", first.get("id").asString)
    }

    @Test
    fun removeItemsDivideEnLotesYUsaDelete() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(204, "") } }
        val items = (1..55).map { RemotePlaylistItem("t$it", "t$it") }

        val removed = client(transport).removeItems("tok", "pl1", items)

        assertEquals(55, removed)
        assertEquals(2, transport.calls.size)
        transport.calls.forEach { call ->
            assertEquals("DELETE", call.method)
            assertTrue(call.url.endsWith("/playlists/pl1/relationships/items"))
        }
    }

    @Test
    fun paisInvalidoCaeEnUs() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, """{"data":[]}""") } }

        client(transport, country = "argentina").myPlaylists("tok")

        assertTrue(transport.calls.single().url.contains("countryCode=US"))
    }
}
