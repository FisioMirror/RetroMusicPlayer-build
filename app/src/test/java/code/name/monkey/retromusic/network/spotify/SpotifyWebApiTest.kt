/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

import com.google.gson.JsonParser
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SpotifyWebApiTest {

    private data class Call(
        val method: String,
        val url: String,
        val token: String,
        val body: String?
    )

    private class FakeTransport : SpotifyHttpTransport {
        val calls = mutableListOf<Call>()
        var handler: (Call) -> SpotifyHttpResponse = { SpotifyHttpResponse(200, "{}") }

        override fun execute(
            method: String,
            url: String,
            accessToken: String,
            body: String?
        ): SpotifyHttpResponse {
            val call = Call(method, url, accessToken, body)
            calls += call
            return handler(call)
        }
    }

    private fun client(
        transport: FakeTransport,
        sleeper: (Long) -> Unit = {},
        maxAttempts: Int = 3,
        shouldCancel: () -> Boolean = { false }
    ) = SpotifyApiClient(
        transport = transport,
        sleeper = sleeper,
        maxAttempts = maxAttempts,
        baseBackoffMs = 500L,
        shouldCancel = shouldCancel
    )

    @Test
    fun currentUserLeePerfilYUsaElToken() {
        val transport = FakeTransport().apply {
            handler = { SpotifyHttpResponse(200, """{"id":"me1","display_name":"Yo"}""") }
        }

        val account = client(transport).currentUser("tok")

        assertEquals("me1", account.id)
        assertEquals("Yo", account.displayName)
        assertEquals("GET", transport.calls.single().method)
        assertEquals("tok", transport.calls.single().token)
        assertTrue(transport.calls.single().url.endsWith("/v1/me"))
    }

    @Test
    fun searchTracksCodificaLaConsultaYParseaArtistasYAlbum() {
        val transport = FakeTransport().apply {
            handler = {
                SpotifyHttpResponse(
                    200,
                    """
                    {"tracks":{"items":[{
                      "id":"t1","uri":"spotify:track:t1","name":"Café",
                      "artists":[{"name":"A"},{"name":"B"}],
                      "album":{"name":"Álbum"}
                    }]}}
                    """.trimIndent()
                )
            }
        }

        val tracks = client(transport).searchTracks("tok", "café & sol")

        val track = tracks.single()
        assertEquals("t1", track.id)
        assertEquals("spotify:track:t1", track.uri)
        assertEquals("Café", track.title)
        assertEquals("A, B", track.artist)
        assertEquals("Álbum", track.album)
        val url = transport.calls.single().url
        assertTrue(url.contains("/v1/search?"))
        assertTrue(url.contains("q=caf%C3%A9%20%26%20sol"))
        assertTrue(url.contains("type=track"))
    }

    @Test
    fun searchTracksConConsultaVaciaNoLlamaALaRed() {
        val transport = FakeTransport()

        assertTrue(client(transport).searchTracks("tok", "   ").isEmpty())
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun currentUserPlaylistsLeeItemsTotalYToleraTracks() {
        val transport = FakeTransport().apply {
            handler = {
                SpotifyHttpResponse(
                    200,
                    """
                    {"items":[
                      {"id":"p1","name":"Lista 1","owner":{"id":"me1"},"items":{"total":7}},
                      {"id":"p2","name":"Lista 2","owner":{"id":"me1"},"tracks":{"total":3}},
                      {"id":"p3","name":"Lista 3"}
                    ],"next":null}
                    """.trimIndent()
                )
            }
        }

        val playlists = client(transport).currentUserPlaylists("tok")

        assertEquals(listOf("p1", "p2", "p3"), playlists.map { it.id })
        assertEquals(7, playlists[0].trackCount)
        assertEquals(3, playlists[1].trackCount)
        assertEquals(0, playlists[2].trackCount)
        assertEquals("me1", playlists[0].ownerId)
    }

    @Test
    fun playlistTrackUrisLeeItemsYTrackIgnoraLocalesYNoTracks() {
        val transport = FakeTransport().apply {
            handler = {
                SpotifyHttpResponse(
                    200,
                    """
                    {"items":[
                      {"item":{"uri":"spotify:track:1"}},
                      {"track":{"uri":"spotify:track:2"}},
                      {"is_local":true,"item":{"uri":"spotify:local:x"}},
                      {"item":{"uri":"spotify:episode:3"}},
                      {"item":{"uri":"spotify:track:4"}}
                    ],"next":null}
                    """.trimIndent()
                )
            }
        }

        val uris = client(transport).playlistTrackUris("tok", "p1")

        assertEquals(listOf("spotify:track:1", "spotify:track:2", "spotify:track:4"), uris)
        assertTrue(transport.calls.single().url.contains("/v1/playlists/p1/items"))
        assertTrue(transport.calls.single().url.contains("limit=100"))
    }

    @Test
    fun createPlaylistUsaMePlaylistsYEnviaElJsonCorrecto() {
        val transport = FakeTransport().apply {
            handler = {
                SpotifyHttpResponse(201, """{"id":"nueva","name":"Mi Lista","owner":{"id":"me1"}}""")
            }
        }

        val ref = client(transport).createPlaylist(
            accessToken = "tok",
            userId = "me1",
            name = "Mi Lista",
            description = "Desc",
            public = true
        )

        assertEquals("nueva", ref.id)
        assertEquals("Mi Lista", ref.name)
        assertEquals("me1", ref.ownerId)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertTrue(call.url.endsWith("/v1/me/playlists"))
        val body = JsonParser.parseString(call.body!!).asJsonObject
        assertEquals("Mi Lista", body.get("name").asString)
        assertEquals("Desc", body.get("description").asString)
        assertTrue(body.get("public").asBoolean)
    }

    @Test
    fun addPlaylistItemsDivideEnLotesDe100() {
        val transport = FakeTransport().apply {
            handler = { SpotifyHttpResponse(201, "{}") }
        }
        val uris = (1..250).map { "spotify:track:$it" }

        val added = client(transport).addPlaylistItems("tok", "pl1", uris)

        assertEquals(250, added)
        assertEquals(listOf(100, 100, 50), transport.calls.map { call ->
            JsonParser.parseString(call.body!!).asJsonObject.getAsJsonArray("uris").size()
        })
        transport.calls.forEach { call ->
            assertEquals("POST", call.method)
            assertTrue(call.url.endsWith("/v1/playlists/pl1/items"))
        }
    }

    @Test
    fun setPlaylistItemsReemplazaConPutYPaginaConPost() {
        val transport = FakeTransport().apply {
            handler = { SpotifyHttpResponse(200, "{}") }
        }
        val uris = (1..250).map { "spotify:track:$it" }

        val written = client(transport).setPlaylistItems("tok", "pl1", uris)

        assertEquals(250, written)
        assertEquals(listOf("PUT", "POST", "POST"), transport.calls.map { it.method })
        assertEquals(listOf(100, 100, 50), transport.calls.map { call ->
            JsonParser.parseString(call.body!!).asJsonObject.getAsJsonArray("uris").size()
        })
        transport.calls.forEach { assertTrue(it.url.endsWith("/v1/playlists/pl1/items")) }
    }

    @Test
    fun setPlaylistItemsVacioMandaPutConListaVacia() {
        val transport = FakeTransport().apply {
            handler = { SpotifyHttpResponse(200, "{}") }
        }

        val written = client(transport).setPlaylistItems("tok", "pl1", emptyList())

        assertEquals(0, written)
        val call = transport.calls.single()
        assertEquals("PUT", call.method)
        assertEquals(0, JsonParser.parseString(call.body!!).asJsonObject.getAsJsonArray("uris").size())
    }

    @Test
    fun reintenta500ConBackoffYDevuelveLaRespuestaExitosa() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            if (calls == 1) SpotifyHttpResponse(500, "{}")
            else SpotifyHttpResponse(200, """{"id":"me1"}""")
        }
        val sleeps = mutableListOf<Long>()

        val account = client(transport, sleeper = { sleeps += it }).currentUser("tok")

        assertEquals("me1", account.id)
        assertEquals(2, transport.calls.size)
        assertEquals(listOf(500L), sleeps)
    }

    @Test
    fun respetaRetryAfterEn429() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            if (calls == 1) SpotifyHttpResponse(429, "{}", retryAfterSeconds = 2)
            else SpotifyHttpResponse(200, """{"id":"me1"}""")
        }
        val sleeps = mutableListOf<Long>()

        client(transport, sleeper = { sleeps += it }).currentUser("tok")

        assertEquals(listOf(2_000L), sleeps)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun agotaReintentosEn429YNoSigueIntentando() {
        val transport = FakeTransport().apply { handler = { SpotifyHttpResponse(429, "{}") } }
        val sleeps = mutableListOf<Long>()

        try {
            client(transport, sleeper = { sleeps += it }).currentUser("tok")
            fail("Debió lanzar SpotifyApiException")
        } catch (e: SpotifyApiException) {
            assertEquals(429, e.code)
        }
        assertEquals(3, transport.calls.size)
        assertEquals(listOf(500L, 1_000L), sleeps)
    }

    @Test
    fun errores4xxDeNegocioNoSeReintentan() {
        val unauthorized = FakeTransport().apply { handler = { SpotifyHttpResponse(401, "{}") } }
        try {
            client(unauthorized).currentUser("tok")
            fail("401 debió lanzar SpotifyAuthException")
        } catch (expected: SpotifyAuthException) {
            // ok
        }
        assertEquals(1, unauthorized.calls.size)

        val forbidden = FakeTransport().apply { handler = { SpotifyHttpResponse(403, "{}") } }
        try {
            client(forbidden).currentUser("tok")
            fail("403 debió lanzar SpotifyForbiddenException")
        } catch (expected: SpotifyForbiddenException) {
            // ok
        }
        assertEquals(1, forbidden.calls.size)

        val badRequest = FakeTransport().apply { handler = { SpotifyHttpResponse(400, "{}") } }
        try {
            client(badRequest).currentUser("tok")
            fail("400 debió lanzar SpotifyApiException")
        } catch (e: SpotifyApiException) {
            assertEquals(400, e.code)
        }
        assertEquals(1, badRequest.calls.size)
    }

    @Test
    fun reintentaErroresDeRedYAlAgotarseLanzaApiException() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            if (calls == 1) throw IOException("sin red")
            SpotifyHttpResponse(200, """{"id":"me1"}""")
        }
        val sleeps = mutableListOf<Long>()

        val account = client(transport, sleeper = { sleeps += it }).currentUser("tok")

        assertEquals("me1", account.id)
        assertEquals(listOf(500L), sleeps)

        val alwaysFailing = FakeTransport().apply { handler = { throw IOException("sin red") } }
        try {
            client(alwaysFailing, sleeper = {}).currentUser("tok")
            fail("Debió lanzar SpotifyApiException")
        } catch (e: SpotifyApiException) {
            assertEquals(-1, e.code)
        }
        assertEquals(3, alwaysFailing.calls.size)
    }

    @Test
    fun cancelarAntesDePedirNoTocaLaRed() {
        val transport = FakeTransport()

        try {
            client(transport, shouldCancel = { true }).currentUser("tok")
            fail("Debió lanzar SpotifyCancelledException")
        } catch (expected: SpotifyCancelledException) {
            // ok
        }
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun cancelarDuranteLaEsperaCortaLosReintentos() {
        val transport = FakeTransport().apply { handler = { SpotifyHttpResponse(500, "{}") } }
        var cancelled = false

        try {
            client(
                transport,
                sleeper = { cancelled = true },
                shouldCancel = { cancelled }
            ).currentUser("tok")
            fail("Debió lanzar SpotifyCancelledException")
        } catch (expected: SpotifyCancelledException) {
            // ok
        }
        assertEquals(1, transport.calls.size)
    }

    @Test
    fun invalidJsonSeReportaComoSinId() {
        val transport = FakeTransport().apply { handler = { SpotifyHttpResponse(200, "no-json") } }

        try {
            client(transport).currentUser("tok")
            fail("Debió lanzar SpotifyApiException")
        } catch (e: SpotifyApiException) {
            assertEquals(0, e.code)
        }
    }

    @Test
    fun syncDryRunNoEscribeYDevuelveElPlan() {
        val transport = FakeTransport()
        transport.handler = { call ->
            when {
                call.url.endsWith("/v1/me") -> SpotifyHttpResponse(200, """{"id":"me1"}""")
                call.url.contains("/v1/search") && call.url.contains("Uno") ->
                    SpotifyHttpResponse(
                        200,
                        """{"tracks":{"items":[{"id":"t1","uri":"spotify:track:t1","name":"Uno","artists":[{"name":"Artista"}]}]}}"""
                    )
                call.url.contains("/v1/search") -> SpotifyHttpResponse(200, """{"tracks":{"items":[]}}""")
                else -> SpotifyHttpResponse(404, "{}")
            }
        }
        val service = SpotifyPlaylistSyncService(client(transport), { "tok" })
        val locals = listOf(
            SpotifyLocalTrack("Uno", "Artista"),
            SpotifyLocalTrack("Sin Match", "Nadie")
        )

        val plan = service.buildPlan(locals, "Nueva", SpotifySyncMode.CREATE_NEW)
        val callsAfterPlan = transport.calls.size
        val outcome = service.execute(plan, dryRun = true)

        assertEquals(1, plan.operations.size)
        assertEquals(listOf("spotify:track:t1"), plan.mapping.matchedUris)
        assertEquals(1, plan.mapping.unmatched.size)
        assertTrue(outcome.dryRun)
        assertNull(outcome.createdPlaylist)
        assertEquals(0, outcome.tracksWritten)
        assertEquals("dry-run no debe escribir", callsAfterPlan, transport.calls.size)
    }

    @Test
    fun syncCreaPlaylistYAgregaPistas() {
        val transport = FakeTransport()
        transport.handler = { call ->
            when {
                call.url.endsWith("/v1/me") -> SpotifyHttpResponse(200, """{"id":"me1"}""")
                call.url.contains("/v1/search") ->
                    SpotifyHttpResponse(
                        200,
                        """{"tracks":{"items":[{"id":"t1","uri":"spotify:track:t1","name":"Uno","artists":[{"name":"Artista"}]}]}}"""
                    )
                call.method == "POST" && call.url.endsWith("/v1/me/playlists") ->
                    SpotifyHttpResponse(201, """{"id":"new1","name":"Nueva"}""")
                call.method == "POST" && call.url.contains("/v1/playlists/new1/items") ->
                    SpotifyHttpResponse(201, "{}")
                else -> SpotifyHttpResponse(404, "{}")
            }
        }
        val service = SpotifyPlaylistSyncService(client(transport), { "tok" })
        val plan = service.buildPlan(
            listOf(SpotifyLocalTrack("Uno", "Artista")),
            "Nueva",
            SpotifySyncMode.CREATE_NEW
        )

        val outcome = service.execute(plan, dryRun = false)

        assertFalse(outcome.dryRun)
        assertNotNull(outcome.createdPlaylist)
        assertEquals("new1", outcome.createdPlaylist?.id)
        assertEquals(1, outcome.tracksWritten)
        assertNull(outcome.updatedPlaylistId)
        val writeCalls = transport.calls.filter { it.method == "POST" }
        assertEquals(2, writeCalls.size)
        assertEquals("/v1/me/playlists", writeCalls[0].url.substringAfter("api.spotify.com"))
        assertTrue(writeCalls[1].url.endsWith("/v1/playlists/new1/items"))
    }

    @Test
    fun syncActualizaPlaylistExistenteSinCambiosComoNoOp() {
        val transport = FakeTransport()
        transport.handler = { call ->
            when {
                call.url.endsWith("/v1/me") -> SpotifyHttpResponse(200, """{"id":"me1"}""")
                call.url.contains("/v1/search") ->
                    SpotifyHttpResponse(
                        200,
                        """{"tracks":{"items":[{"id":"t1","uri":"spotify:track:t1","name":"Uno","artists":[{"name":"Artista"}]}]}}"""
                    )
                call.method == "GET" && call.url.contains("/v1/me/playlists") ->
                    SpotifyHttpResponse(
                        200,
                        """{"items":[{"id":"p1","name":"Mi Lista","owner":{"id":"me1"}}],"next":null}"""
                    )
                call.method == "GET" && call.url.contains("/v1/playlists/p1/items") ->
                    SpotifyHttpResponse(
                        200,
                        """{"items":[{"item":{"uri":"spotify:track:t1"}}],"next":null}"""
                    )
                else -> SpotifyHttpResponse(404, "{}")
            }
        }
        val service = SpotifyPlaylistSyncService(client(transport), { "tok" })
        val plan = service.buildPlan(
            listOf(SpotifyLocalTrack("Uno", "Artista")),
            "Mi Lista",
            SpotifySyncMode.UPDATE_EXISTING
        )

        assertTrue(plan.isNoOp)
        assertEquals("p1", plan.existingPlaylistId)
        val writesBefore = transport.calls.count { it.method != "GET" }
        val outcome = service.execute(plan, dryRun = false)
        assertEquals(0, outcome.tracksWritten)
        assertNull(outcome.updatedPlaylistId)
        assertEquals(writesBefore, transport.calls.count { it.method != "GET" })
    }

    @Test
    fun syncActualizaPlaylistExistenteConPutCuandoCambia() {
        val transport = FakeTransport()
        transport.handler = { call ->
            when {
                call.url.endsWith("/v1/me") -> SpotifyHttpResponse(200, """{"id":"me1"}""")
                call.url.contains("/v1/search") ->
                    SpotifyHttpResponse(
                        200,
                        """{"tracks":{"items":[{"id":"t1","uri":"spotify:track:t1","name":"Uno","artists":[{"name":"Artista"}]}]}}"""
                    )
                call.method == "GET" && call.url.contains("/v1/me/playlists") ->
                    SpotifyHttpResponse(
                        200,
                        """{"items":[{"id":"p1","name":"Mi Lista","owner":{"id":"me1"}}],"next":null}"""
                    )
                call.method == "GET" && call.url.contains("/v1/playlists/p1/items") ->
                    SpotifyHttpResponse(200, """{"items":[],"next":null}""")
                call.method == "PUT" && call.url.contains("/v1/playlists/p1/items") ->
                    SpotifyHttpResponse(200, "{}")
                else -> SpotifyHttpResponse(404, "{}")
            }
        }
        val service = SpotifyPlaylistSyncService(client(transport), { "tok" })
        val plan = service.buildPlan(
            listOf(SpotifyLocalTrack("Uno", "Artista")),
            "Mi Lista",
            SpotifySyncMode.UPDATE_EXISTING
        )

        val outcome = service.execute(plan, dryRun = false)

        assertEquals("p1", outcome.updatedPlaylistId)
        assertEquals(1, outcome.tracksWritten)
        val put = transport.calls.single { it.method == "PUT" }
        assertTrue(put.body!!.contains("spotify:track:t1"))
    }

    @Test
    fun syncSinTokenFallaAntesDeTocarLaRed() {
        val transport = FakeTransport()
        val service = SpotifyPlaylistSyncService(client(transport), { null })

        try {
            service.buildPlan(listOf(SpotifyLocalTrack("A", "B")), "Lista", SpotifySyncMode.CREATE_NEW)
            fail("Debió lanzar SpotifyAuthException")
        } catch (expected: SpotifyAuthException) {
            // ok
        }
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun syncCanceladoCortaAntesDeBuscar() {
        val transport = FakeTransport()
        val service = SpotifyPlaylistSyncService(client(transport), { "tok" }, shouldCancel = { true })

        try {
            service.buildPlan(listOf(SpotifyLocalTrack("A", "B")), "Lista", SpotifySyncMode.CREATE_NEW)
            fail("Debió lanzar SpotifyCancelledException")
        } catch (expected: SpotifyCancelledException) {
            // ok
        }
        assertTrue(transport.calls.isEmpty())
    }
}
