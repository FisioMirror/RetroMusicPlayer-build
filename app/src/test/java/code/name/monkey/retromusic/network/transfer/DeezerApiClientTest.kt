/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DeezerApiClientTest {

    private data class Call(val method: String, val url: String, val body: String?)

    private class FakeTransport : TransferHttpTransport {
        val calls = mutableListOf<Call>()
        var handler: (Call) -> TransferHttpResponse = { TransferHttpResponse(200, "{}") }

        override fun execute(
            method: String,
            url: String,
            headers: Map<String, String>,
            body: String?
        ): TransferHttpResponse {
            val call = Call(method, url, body)
            calls += call
            return handler(call)
        }
    }

    private fun client(transport: FakeTransport) = DeezerApiClient(
        TransferHttpClient(transport = transport, sleeper = {}, maxAttempts = 1)
    )

    @Test
    fun searchTracksParseaDataYArtistaAlbum() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    200,
                    """
                    {"data":[
                      {"id":123,"title":"Café","artist":{"name":"A"},"album":{"title":"Álbum"}},
                      {"id":"sin titulo","artist":{"name":"B"}}
                    ]}
                    """.trimIndent()
                )
            }
        }

        val tracks = client(transport).searchTracks("tok", "café sol")

        val track = tracks.single()
        assertEquals("123", track.id)
        assertEquals("Café", track.title)
        assertEquals("A", track.artist)
        assertEquals("Álbum", track.album)
        val call = transport.calls.single()
        assertEquals("GET", call.method)
        assertTrue(call.url.contains("/search/track?q=caf%C3%A9%20sol"))
        assertTrue(call.url.contains("limit=5"))
    }

    @Test
    fun errorDeNegocioConHttp200SeConvierteEnExcepcion() {
        val invalidToken = FakeTransport().apply {
            handler = {
                TransferHttpResponse(200, """{"error":{"type":"OAuthException","message":"Invalid OAuth access token.","code":300}}""")
            }
        }
        try {
            client(invalidToken).searchTracks("tok", "x")
            fail("Debió lanzar TransferAuthException")
        } catch (e: TransferAuthException) {
            assertTrue(e.message!!.contains("Invalid OAuth access token"))
        }

        val forbidden = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"error":{"code":403,"message":"No permitido"}}""") }
        }
        try {
            client(forbidden).myPlaylists("tok")
            fail("Debió lanzar TransferForbiddenException")
        } catch (expected: TransferForbiddenException) {
            // ok
        }

        val generic = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"error":{"code":800,"message":"No encontrado"}}""") }
        }
        try {
            client(generic).existingItems("tok", "pl1")
            fail("Debió lanzar TransferApiException")
        } catch (e: TransferApiException) {
            assertEquals(800, e.code)
            assertTrue(e.message!!.contains("No encontrado"))
        }
    }

    @Test
    fun myPlaylistsPaginaConNext() {
        val transport = FakeTransport()
        transport.handler = { call ->
            if (!call.url.contains("index=25")) {
                TransferHttpResponse(
                    200,
                    """{"data":[{"id":1,"title":"Lista 1","nb_tracks":5}],"next":"https://api.deezer.com/user/me/playlists?limit=100&index=25"}"""
                )
            } else {
                TransferHttpResponse(200, """{"data":[{"id":2,"title":"Lista 2"}],"next":null}""")
            }
        }

        val playlists = client(transport).myPlaylists("tok")

        assertEquals(listOf("1", "2"), playlists.map { it.id })
        assertEquals(5, playlists[0].trackCount)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun createPlaylistUsaTituloYDevuelveId() {
        val transport = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"id":99,"title":"Mi Lista"}""") }
        }

        val ref = client(transport).createPlaylist("tok", "Mi Lista", "Desc", public = false)

        assertEquals("99", ref.id)
        assertEquals("Mi Lista", ref.name)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertTrue(call.url.contains("/user/me/playlists?title=Mi%20Lista"))
        assertTrue(call.url.contains("access_token=tok"))
    }

    @Test
    fun addTracksDivideEnLotesDe50() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, """{"snapshot_id":"s"}""") } }
        val ids = (1..120).map { it.toString() }

        val added = client(transport).addTracks("tok", "pl1", ids)

        assertEquals(120, added)
        assertEquals(3, transport.calls.size)
        transport.calls.forEach { call ->
            assertEquals("POST", call.method)
            assertTrue(call.url.contains("/playlist/pl1/tracks?songs="))
        }
        val songsParam = java.net.URLDecoder.decode(
            transport.calls[0].url.substringAfter("songs=").substringBefore("&"),
            "UTF-8"
        )
        assertEquals(50, songsParam.split(",").size)
    }

    @Test
    fun removeItemsDivideEnLotesYDeduplica() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(200, "{}") } }
        val items = (1..60).map { RemotePlaylistItem(it.toString(), it.toString()) } +
            RemotePlaylistItem("1", "1") + RemotePlaylistItem("", "x")

        val removed = client(transport).removeItems("tok", "pl1", items)

        assertEquals(60, removed)
        assertEquals(2, transport.calls.size)
        transport.calls.forEach { assertEquals("DELETE", it.method) }
    }
}
