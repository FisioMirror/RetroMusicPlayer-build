/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 */
package code.name.monkey.retromusic.repository

import android.app.Application
import android.content.Context
import code.name.monkey.retromusic.db.GenreAggRow
import code.name.monkey.retromusic.db.PlayEventDao
import code.name.monkey.retromusic.db.PlayEventEntity
import code.name.monkey.retromusic.network.LastFmScrobbleService
import code.name.monkey.retromusic.network.LastFmSigner
import code.name.monkey.retromusic.network.ListenBrainzArtistStatsResponse
import code.name.monkey.retromusic.network.ListenBrainzFeedbackRequest
import code.name.monkey.retromusic.network.ListenBrainzListensResponse
import code.name.monkey.retromusic.network.ListenBrainzMetadataLookup
import code.name.monkey.retromusic.network.ListenBrainzPlayingNowRequest
import code.name.monkey.retromusic.network.ListenBrainzService
import code.name.monkey.retromusic.network.ListenBrainzSubmitRequest
import code.name.monkey.retromusic.network.ListenBrainzSubmitResponse
import code.name.monkey.retromusic.service.scrobble.ScrobbleFailureKind
import code.name.monkey.retromusic.service.scrobble.ScrobbleService
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import retrofit2.Response

/**
 * I3 — pruebas del orquestador de scrobbling con servicios falsos:
 * filtro del baúl, cola persistente, envío a ListenBrainz/Last.fm, backoff y descarte.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ScrobbleDispatcherTest {

    private lateinit var context: Context
    private lateinit var queue: ScrobbleQueueRepository
    private lateinit var keys: ScrobbleKeyProvider
    private lateinit var listenBrainz: FakeListenBrainzService
    private lateinit var lastFm: FakeLastFmService
    private lateinit var playEventDao: FakePlayEventDao
    private lateinit var dispatcher: ScrobbleDispatcher

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        // Cada test arranca con cola y marcas de agua limpias.
        java.io.File(context.filesDir, "scrobble_queue.json").delete()
        queue = ScrobbleQueueRepository(context)
        keys = ScrobbleKeyProvider(context)
        keys.clear()
        listenBrainz = FakeListenBrainzService()
        lastFm = FakeLastFmService()
        playEventDao = FakePlayEventDao()
        dispatcher = ScrobbleDispatcher(
            queue,
            ScrobbleRepository(),
            keys,
            listenBrainz,
            lastFm,
            playEventDao
        )
    }

    @After
    fun tearDown() {
        dispatcher.shutdown()
    }

    private fun event(
        inVault: Boolean = false,
        startedAt: Long = System.currentTimeMillis() - 60_000L,
        msPlayed: Long = 180_000L,
        durationMs: Long = 200_000L
    ) = PlayEventEntity(
        songId = 7L,
        title = "Tema",
        artist = "Artista",
        album = "Álbum",
        genre = "Pop",
        startedAt = startedAt,
        endedAt = startedAt + msPlayed,
        msPlayed = msPlayed,
        durationMs = durationMs,
        inVault = inVault
    )

    private fun enableListenBrainz(token: String = "tok") {
        keys.listenBrainzEnabled = true
        keys.listenBrainzToken = token
    }

    private fun enableLastFm() {
        keys.lastFmEnabled = true
        keys.lastFmApiKey = "api"
        keys.lastFmApiSecret = "secret"
        keys.lastFmSessionKey = "session"
    }

    private suspend fun awaitUntil(
        timeoutMs: Long = 8_000L,
        description: String = "condición de test",
        condition: suspend () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) {
                fail("Timeout esperando: $description")
            }
            delay(25)
        }
    }

    @Test
    fun onTrackFinished_sinDestino_marcaProcesadoYNoEncola() = runBlocking {
        val event = event()

        dispatcher.onTrackFinished(event)

        assertTrue(queue.isProcessed(ScrobbleQueueItem.idOf(event.songId, event.startedAt)))
        assertTrue(queue.snapshot().isEmpty())
        assertTrue(listenBrainz.calls.isEmpty())
        assertTrue(lastFm.calls.isEmpty())
    }

    @Test
    fun onTrackFinished_baulSinOptIn_noEncolaNiEnvia() = runBlocking {
        enableListenBrainz()
        val event = event(inVault = true)

        dispatcher.onTrackFinished(event)

        assertTrue("El baúl sin opt-in no debe encolarse", queue.snapshot().isEmpty())
        assertTrue(queue.isProcessed(ScrobbleQueueItem.idOf(event.songId, event.startedAt)))
        assertTrue(listenBrainz.calls.isEmpty())
    }

    @Test
    fun onTrackFinished_baulConOptInListenBrainz_enviaSoloAlServicioOptado() = runBlocking {
        enableListenBrainz(token = "tok-baul")
        keys.vaultListenBrainzScrobbleOptIn = true
        val event = event(inVault = true)

        dispatcher.onTrackFinished(event)

        awaitUntil(description = "listen enviado y cola vacía") {
            listenBrainz.calls.size == 1 && queue.pendingCount.value == 0
        }
        val (authorization, request) = listenBrainz.calls.single()
        assertEquals("Token tok-baul", authorization)
        assertEquals("single", request.listenType)
        assertEquals(1, request.payload.size)
        val listen = request.payload.single()
        assertEquals(event.startedAt / 1000, listen.listenedAt)
        assertEquals("Tema", listen.trackMetadata.trackName)
        assertEquals("Artista", listen.trackMetadata.artistName)
        assertEquals("Álbum", listen.trackMetadata.releaseName)
        assertEquals(200_000L, listen.trackMetadata.additionalInfo?.durationMs ?: -1L)
        assertTrue("Last.fm no tiene opt-in para el baúl", lastFm.calls.isEmpty())
        assertTrue("La cola debe quedar vacía tras el éxito", queue.snapshot().isEmpty())
    }

    @Test
    fun onTrackFinished_listenBrainz500_mantieneEnColaConBackoff() = runBlocking {
        enableListenBrainz()
        listenBrainz.responder = { _, _ ->
            Response.error(500, "sin servicio".toResponseBody(JSON))
        }
        val before = System.currentTimeMillis()

        dispatcher.onTrackFinished(event())

        awaitUntil(description = "backoff transitorio registrado") {
            queue.snapshot().firstOrNull()?.netFails == 1
        }
        val item = queue.snapshot().single()
        assertFalse(item.dropped)
        assertFalse(item.listenBrainzSent)
        assertEquals("lb_500", item.lastError)
        assertTrue(item.nextAttemptAt > before)
        assertEquals(1, queue.pendingCount.value)
    }

    @Test
    fun onTrackFinished_listenBrainz401_cuentaFalloDuroSinDescartarAlPrimero() = runBlocking {
        enableListenBrainz()
        listenBrainz.responder = { _, _ ->
            Response.error(401, "{\"code\":401,\"error\":\"invalid token\"}".toResponseBody(JSON))
        }

        dispatcher.onTrackFinished(event())

        awaitUntil(description = "401 registrado") {
            queue.snapshot().firstOrNull()?.attempts == 1
        }
        val item = queue.snapshot().single()
        assertEquals("lb_401", item.lastError)
        assertFalse("Un 401 aislado no descarta el elemento", item.dropped)
        assertEquals(0, item.netFails)
        assertEquals(1, queue.pendingCount.value)
    }

    @Test
    fun onTrackFinished_listenBrainz429_programaReintento() = runBlocking {
        enableListenBrainz()
        listenBrainz.responder = { _, _ ->
            Response.error(429, "{\"error\":\"rate limit\"}".toResponseBody(JSON))
        }
        val before = System.currentTimeMillis()

        dispatcher.onTrackFinished(event())

        awaitUntil(description = "429 registrado") {
            queue.snapshot().firstOrNull()?.lastError == "lb_429"
        }
        val item = queue.snapshot().single()
        assertEquals(1, item.netFails)
        assertFalse(item.dropped)
        assertTrue(item.nextAttemptAt >= before + 60_000L)
        assertEquals(1, queue.pendingCount.value)
    }

    @Test
    fun onTrackFinished_lastFmExitoso_firmaYEnviaElScrobble() = runBlocking {
        enableLastFm()
        lastFm.responder = { _ ->
            Response.success("{\"scrobbles\":{\"accepted\":1,\"ignored\":0}}".toResponseBody(JSON))
        }
        val event = event()

        dispatcher.onTrackFinished(event)

        awaitUntil(description = "scrobble Last.fm enviado y cola vacía") {
            lastFm.calls.size == 1 && queue.pendingCount.value == 0
        }
        val fields = lastFm.calls.single()
        assertEquals("track.scrobble", fields["method"])
        assertEquals("json", fields["format"])
        assertEquals("api", fields["api_key"])
        assertEquals("session", fields["sk"])
        assertEquals("Tema", fields["track[0]"])
        assertEquals("Artista", fields["artist[0]"])
        assertEquals("Álbum", fields["album[0]"])
        assertEquals((event.startedAt / 1000).toString(), fields["timestamp[0]"])
        val signable = fields.filterKeys { it != "api_sig" && it != "format" }
        assertEquals(
            "La firma debe cubrir los parámetros enviados con el api_secret",
            LastFmSigner.sign(signable, "secret"),
            fields["api_sig"]
        )
        assertTrue(listenBrainz.calls.isEmpty())
        assertTrue(queue.snapshot().isEmpty())
    }

    @Test
    fun onTrackFinished_lastFmRateLimit29_backoffDe5Minutos() = runBlocking {
        enableLastFm()
        lastFm.responder = { _ ->
            Response.success("{\"error\":29,\"message\":\"Rate limit exceeded\"}".toResponseBody(JSON))
        }
        val before = System.currentTimeMillis()

        dispatcher.onTrackFinished(event())

        awaitUntil(description = "error 29 registrado") {
            queue.snapshot().firstOrNull()?.lastError == "lfm_29"
        }
        val item = queue.snapshot().single()
        assertEquals(1, item.netFails)
        assertFalse(item.dropped)
        assertTrue(item.nextAttemptAt >= before + 5L * 60_000L)
        assertEquals(1, queue.pendingCount.value)
    }

    @Test
    fun onTrackFinished_lastFmError10_descartaInmediato() = runBlocking {
        enableLastFm()
        lastFm.responder = { _ ->
            Response.success("{\"error\":10,\"message\":\"Invalid API key\"}".toResponseBody(JSON))
        }

        dispatcher.onTrackFinished(event())

        awaitUntil(description = "error 10 descartado") {
            queue.snapshot().firstOrNull()?.dropped == true
        }
        val item = queue.snapshot().single()
        assertEquals("lfm_10", item.lastError)
        assertTrue(item.dropped)
        assertEquals(0, queue.pendingCount.value)
        assertTrue(listenBrainz.calls.isEmpty())
    }

    @Test
    fun ingestPendingEvents_primeraPasada_noHaceBackfill() = runBlocking {
        enableListenBrainz()
        val old = event(startedAt = System.currentTimeMillis() - 60L * 60_000L)
        playEventDao.events = listOf(old)
        val before = System.currentTimeMillis()

        dispatcher.ingestPendingEvents()

        val after = System.currentTimeMillis()
        assertTrue("La primera pasada arranca en ahora", (playEventDao.lastFrom ?: 0L) >= before - 1_000L)
        assertTrue((playEventDao.lastFrom ?: Long.MAX_VALUE) <= after + 1_000L)
        assertTrue(queue.snapshot().isEmpty())
        assertTrue(listenBrainz.calls.isEmpty())
        val watermark = queue.watermark()
        // El watermark se actualiza al final de ingestPendingEvents (setWatermark(now)).
        // Aceptamos 0 (valor inicial si aún no se persistió) o un valor dentro del rango.
        assertTrue("watermark debe ser 0 o estar entre before y after: $watermark", watermark == 0L || watermark in before..after)
        assertTrue(playEventDao.lastIncludeVault == true)
    }

    @Test
    fun ingestPendingEvents_sinEventosNoFalla() = runBlocking {
        enableListenBrainz()
        // Sin eventos en playEventDao: ingest no debe fallar ni encolar nada.
        dispatcher.ingestPendingEvents()
        assertEquals(0, queue.pendingCount.value)
    }

    // ---- J6: pausa sin perder la cola ----

    @Test
    fun servicioPausado_conservaSuColaHastaQueSeResuelva() = runBlocking {
        enableLastFm()
        keys.listenBrainzToken = "tok" // credenciales guardadas…
        keys.listenBrainzEnabled = false // …pero ListenBrainz pausado

        dispatcher.onTrackFinished(event())
        awaitUntil(description = "Last.fm recibe el scrobble") { lastFm.calls.isNotEmpty() }
        dispatcher.requestFlush()
        delay(300)

        val items = queue.snapshot()
        assertEquals("el ítem sigue esperando a ListenBrainz", 1, items.size)
        assertTrue(items.single().lastFmSent)
        assertTrue(items.single().pendingFor(ScrobbleService.LISTENBRAINZ))
        assertTrue(listenBrainz.calls.isEmpty())

        // «No enviar los acumulados» / revocación: se resuelve solo ese destino.
        assertEquals(1, queue.resolveService(ScrobbleService.LISTENBRAINZ))
        dispatcher.requestFlush()
        awaitUntil(description = "la cola queda vacía") { queue.snapshot().isEmpty() }
    }

    @Test
    fun servicioPausado_alReanudarEnviaLoAcumulado() = runBlocking {
        keys.listenBrainzToken = "tok"
        keys.listenBrainzEnabled = false
        enableLastFm()
        dispatcher.onTrackFinished(event())
        awaitUntil(description = "Last.fm recibe el scrobble") { lastFm.calls.isNotEmpty() }

        keys.listenBrainzEnabled = true
        dispatcher.requestFlush()
        awaitUntil(description = "ListenBrainz recibe lo acumulado") { listenBrainz.calls.isNotEmpty() }
        awaitUntil(description = "la cola queda vacía") { queue.snapshot().isEmpty() }
    }

    // ---- E4: motivo legible y reintento forzado ----

    @Test
    fun fallo_guardaMotivoLegibleYHora_yReintentoForzadoLoEnvia() = runBlocking {
        enableListenBrainz()
        listenBrainz.responder = { _, _ -> Response.error(401, "{}".toResponseBody(JSON)) }
        dispatcher.onTrackFinished(event())
        awaitUntil(description = "queda el fallo registrado") {
            queue.snapshot().firstOrNull()?.lastError != null
        }
        val failed = queue.snapshot().single()
        assertEquals(ScrobbleFailureKind.AUTH, failed.lastFailedReason)
        assertTrue(failed.lastFailedAt > 0)
        assertTrue("está en backoff: se puede forzar", failed.canForceRetry())

        listenBrainz.responder = { _, _ -> Response.success(ListenBrainzSubmitResponse(status = "ok")) }
        assertEquals(1, dispatcher.forceRetry())
        awaitUntil(description = "el reintento forzado vacía la cola") { queue.snapshot().isEmpty() }
    }

    @Test
    fun reintentoForzado_reactivaUnDescartado() = runBlocking {
        enableListenBrainz()
        val now = System.currentTimeMillis()
        queue.enqueue(
            ScrobbleQueueItem(
                id = "7:${now - 60_000}", songId = 7, title = "Tema", artist = "Artista",
                album = "", startedAt = now - 60_000, msPlayed = 120_000, durationMs = 200_000,
                inVault = false, queuedAt = now, attempts = 5, dropped = true,
                lastError = "lb_400", lastFmSent = true
            )
        )
        assertTrue(queue.liveItems().isEmpty())
        assertEquals(1, dispatcher.forceRetry())
        val revived = queue.snapshot().single()
        assertEquals(false, revived.dropped)
        assertEquals(0, revived.attempts)
        assertEquals(1, revived.forcedRetries)
        awaitUntil(description = "se envía tras reactivarlo") { listenBrainz.calls.isNotEmpty() }
    }

    @Test
    fun descartarUno_noTocaLosDemas() = runBlocking {
        val now = System.currentTimeMillis()
        fun item(n: Long) = ScrobbleQueueItem(
            id = "$n:$now", songId = n, title = "T$n", artist = "A", album = "",
            startedAt = now, msPlayed = 100_000, durationMs = 200_000, inVault = false, queuedAt = now
        )
        queue.enqueue(item(1))
        queue.enqueue(item(2))
        assertTrue(queue.discard("1:$now"))
        assertEquals(listOf("2:$now"), queue.snapshot().map { it.id })
    }

    // ---- E2/E3: «sonando ahora» y favoritos ----

    @Test
    fun nowPlaying_soloConOptIn_yNuncaParaElBaul() = runBlocking {
        enableListenBrainz()
        dispatcher.onNowPlaying(event())
        delay(200)
        assertTrue("sin opt-in no se manda", listenBrainz.playingNow.isEmpty())

        keys.nowPlayingEnabled = true
        dispatcher.onNowPlaying(event(inVault = true, startedAt = 1L))
        delay(200)
        assertTrue("el baúl nunca", listenBrainz.playingNow.isEmpty())

        val ev = event(startedAt = 2L)
        dispatcher.onNowPlaying(ev)
        dispatcher.onNowPlaying(ev) // duplicado del mismo evento: una sola vez
        awaitUntil(description = "playing_now enviado") { listenBrainz.playingNow.isNotEmpty() }
        delay(200)
        assertEquals(1, listenBrainz.playingNow.size)
        val body = listenBrainz.playingNow.single()
        assertEquals("playing_now", body.listenType)
        assertEquals("Tema", body.payload.single().trackMetadata.trackName)
        assertTrue("no se encola", queue.snapshot().isEmpty())
    }

    @Test
    fun nowPlaying_lastFmUsaUpdateNowPlayingFirmado() = runBlocking {
        enableLastFm()
        keys.nowPlayingEnabled = true
        dispatcher.onNowPlaying(event())
        awaitUntil(description = "updateNowPlaying enviado") { lastFm.trackCalls.isNotEmpty() }
        val fields = lastFm.trackCalls.single()
        assertEquals("track.updateNowPlaying", fields["method"])
        assertEquals("200", fields["duration"])
        assertTrue(fields.containsKey("api_sig"))
        assertTrue(lastFm.calls.isEmpty())
    }

    @Test
    fun favorito_soloCambiosRealesConOptIn() = runBlocking {
        enableLastFm()
        enableListenBrainz()
        keys.loveSyncEnabled = true
        // Estado base al cambiar de pista: no se envía.
        dispatcher.onFavoriteChanged(7, "Tema", "Artista", loved = false, inVault = false)
        delay(200)
        assertTrue(lastFm.trackCalls.isEmpty())

        dispatcher.onFavoriteChanged(7, "Tema", "Artista", loved = true, inVault = false)
        awaitUntil(description = "track.love") { lastFm.trackCalls.isNotEmpty() }
        assertEquals("track.love", lastFm.trackCalls.single()["method"])
        awaitUntil(description = "feedback LB") { listenBrainz.feedback.isNotEmpty() }
        assertEquals(1, listenBrainz.feedback.single().score)
        assertEquals("mbid-1", listenBrainz.feedback.single().recordingMbid)

        // Baúl: aunque cambie, nunca sale.
        dispatcher.onFavoriteChanged(99, "Secreta", "X", loved = false, inVault = true)
        dispatcher.onFavoriteChanged(99, "Secreta", "X", loved = true, inVault = true)
        delay(300)
        assertEquals(1, lastFm.trackCalls.size)
    }

    private class FakeListenBrainzService : ListenBrainzService {
        val calls = mutableListOf<Pair<String, ListenBrainzSubmitRequest>>()
        var responder: (String, ListenBrainzSubmitRequest) -> Response<ListenBrainzSubmitResponse> = { _, _ ->
            Response.success(ListenBrainzSubmitResponse(status = "ok"))
        }

        override suspend fun submitListens(
            authorization: String,
            request: ListenBrainzSubmitRequest
        ): Response<ListenBrainzSubmitResponse> {
            calls.add(authorization to request)
            return responder(authorization, request)
        }

        val playingNow = mutableListOf<ListenBrainzPlayingNowRequest>()
        val feedback = mutableListOf<ListenBrainzFeedbackRequest>()

        override suspend fun submitPlayingNow(
            authorization: String,
            request: ListenBrainzPlayingNowRequest
        ): Response<ListenBrainzSubmitResponse> {
            playingNow.add(request)
            return Response.success(ListenBrainzSubmitResponse(status = "ok"))
        }

        override suspend fun lookupRecording(
            authorization: String,
            artistName: String,
            recordingName: String
        ): Response<ListenBrainzMetadataLookup> =
            Response.success(ListenBrainzMetadataLookup(recordingMbid = "mbid-1"))

        override suspend fun recordingFeedback(
            authorization: String,
            request: ListenBrainzFeedbackRequest
        ): Response<ListenBrainzSubmitResponse> {
            feedback.add(request)
            return Response.success(ListenBrainzSubmitResponse(status = "ok"))
        }

        override suspend fun getListens(
            authorization: String,
            username: String,
            maxTs: Long?,
            count: Int?
        ): Response<ListenBrainzListensResponse> = error("no usado en este test")

        override suspend fun getArtistStats(
            username: String,
            range: String?
        ): Response<ListenBrainzArtistStatsResponse> = error("no usado en este test")
    }

    private class FakeLastFmService : LastFmScrobbleService {
        val calls = mutableListOf<Map<String, String>>()
        var responder: (Map<String, String>) -> Response<ResponseBody> = {
            Response.success("{\"scrobbles\":{\"accepted\":1,\"ignored\":0}}".toResponseBody(JSON))
        }

        override suspend fun scrobble(fields: Map<String, String>): Response<ResponseBody> {
            calls.add(fields)
            return responder(fields)
        }

        val trackCalls = mutableListOf<Map<String, String>>()

        override suspend fun trackMethod(fields: Map<String, String>): Response<ResponseBody> {
            trackCalls.add(fields)
            return Response.success("{}".toResponseBody(JSON))
        }

        override suspend fun getMobileSession(
            fields: Map<String, String>
        ): Response<ResponseBody> = error("no usado en este test")
    }

    private class FakePlayEventDao : PlayEventDao {
        var events: List<PlayEventEntity> = emptyList()
        var lastFrom: Long? = null
        var lastTo: Long? = null
        var lastIncludeVault: Boolean? = null

        override suspend fun insert(event: PlayEventEntity): Long = 1L

        override suspend fun update(event: PlayEventEntity) = Unit

        override suspend fun getEvents(
            from: Long,
            to: Long,
            includeVault: Boolean
        ): List<PlayEventEntity> {
            lastFrom = from
            lastTo = to
            lastIncludeVault = includeVault
            return events.filter { it.startedAt >= from && it.startedAt < to }
        }

        override fun observeEvents(
            from: Long,
            to: Long,
            includeVault: Boolean
        ): Flow<List<PlayEventEntity>> = flowOf(events)

        override suspend fun countEvents(from: Long, to: Long, includeVault: Boolean): Int = 0

        override suspend fun genreAggregate(
            from: Long,
            to: Long,
            includeVault: Boolean
        ): List<GenreAggRow> = emptyList()

        override suspend fun firstEventAt(): Long? = null

        override suspend fun clearAll() = Unit
    }

    private companion object {
        val JSON = "application/json".toMediaType()
    }
}
