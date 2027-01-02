/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TransferHttpClientTest {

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

    private fun client(
        transport: FakeTransport,
        sleeper: (Long) -> Unit = {},
        maxAttempts: Int = 3,
        shouldCancel: () -> Boolean = { false }
    ) = TransferHttpClient(
        transport = transport,
        sleeper = sleeper,
        maxAttempts = maxAttempts,
        baseBackoffMs = 500L,
        shouldCancel = shouldCancel
    )

    @Test
    fun exitoDevuelveCuerpoYReenviaHeaders() {
        val transport = FakeTransport().apply {
            handler = { TransferHttpResponse(200, """{"ok":true}""") }
        }

        val body = client(transport).request(
            "POST",
            "https://api.example.com/x",
            headers = mapOf("Authorization" to "Bearer tok"),
            body = """{"a":1}""",
            serviceName = "Ejemplo"
        )

        assertEquals("""{"ok":true}""", body)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertEquals("Bearer tok", call.headers["Authorization"])
        assertEquals("""{"a":1}""", call.body)
    }

    @Test
    fun errores401Y403NoSeReintentan() {
        val unauthorized = FakeTransport().apply { handler = { TransferHttpResponse(401, "{}") } }
        try {
            client(unauthorized).request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("401 debió lanzar TransferAuthException")
        } catch (expected: TransferAuthException) {
            // ok
        }
        assertEquals(1, unauthorized.calls.size)

        val forbidden = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    403,
                    """{"error":{"message":"The request cannot be completed because you have exceeded your quota."}}"""
                )
            }
        }
        try {
            client(forbidden).request("GET", "https://api.example.com", serviceName = "YouTube Data API")
            fail("403 debió lanzar TransferForbiddenException")
        } catch (e: TransferForbiddenException) {
            assertTrue(e.message!!.contains("403"))
            assertTrue(e.message!!.contains("cuota"))
        }
        assertEquals(1, forbidden.calls.size)
    }

    @Test
    fun errores400NoSeReintentanYUsanElMensajeDelServicio() {
        val transport = FakeTransport().apply {
            handler = {
                TransferHttpResponse(
                    400,
                    """{"error":{"message":"Invalid playlist id"},"message":"Invalid playlist id"}"""
                )
            }
        }

        try {
            client(transport).request("GET", "https://api.example.com", serviceName = "Deezer")
            fail("400 debió lanzar TransferApiException")
        } catch (e: TransferApiException) {
            assertEquals(400, e.code)
            assertTrue(e.message!!.contains("Invalid playlist id"))
        }
        assertEquals(1, transport.calls.size)
    }

    @Test
    fun error429RespetaRetryAfterYReintenta() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            if (calls == 1) TransferHttpResponse(429, "{}", retryAfterSeconds = 2)
            else TransferHttpResponse(200, """{"ok":true}""")
        }
        val sleeps = mutableListOf<Long>()

        val body = client(transport, sleeper = { sleeps += it })
            .request("GET", "https://api.example.com", serviceName = "Ejemplo")

        assertEquals("""{"ok":true}""", body)
        assertEquals(listOf(2_000L), sleeps)
        assertEquals(2, transport.calls.size)
    }

    @Test
    fun error429AgotaIntentosYNoSigue() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(429, "{}") } }
        val sleeps = mutableListOf<Long>()

        try {
            client(transport, sleeper = { sleeps += it })
                .request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("Debió lanzar TransferApiException")
        } catch (e: TransferApiException) {
            assertEquals(429, e.code)
        }
        assertEquals(3, transport.calls.size)
        assertEquals(listOf(500L, 1_000L), sleeps)
    }

    @Test
    fun error5xxY408ReintentanConBackoff() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            when (calls) {
                1 -> TransferHttpResponse(500, "{}")
                2 -> TransferHttpResponse(408, "{}")
                else -> TransferHttpResponse(200, "ok")
            }
        }
        val sleeps = mutableListOf<Long>()

        val body = client(transport, sleeper = { sleeps += it })
            .request("GET", "https://api.example.com", serviceName = "Ejemplo")

        assertEquals("ok", body)
        assertEquals(listOf(500L, 1_000L), sleeps)
        assertEquals(3, transport.calls.size)

        val alwaysFailing = FakeTransport().apply { handler = { TransferHttpResponse(503, "{}") } }
        try {
            client(alwaysFailing).request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("Debió lanzar TransferApiException")
        } catch (e: TransferApiException) {
            assertEquals(503, e.code)
        }
        assertEquals(3, alwaysFailing.calls.size)
    }

    @Test
    fun erroresDeRedReintentanYAlAgotarseNoFiltranDetalles() {
        val transport = FakeTransport()
        var calls = 0
        transport.handler = {
            calls++
            if (calls == 1) throw IOException("token=SECRETO")
            TransferHttpResponse(200, "ok")
        }
        val sleeps = mutableListOf<Long>()

        val body = client(transport, sleeper = { sleeps += it })
            .request("GET", "https://api.example.com", serviceName = "Ejemplo")

        assertEquals("ok", body)
        assertEquals(listOf(500L), sleeps)

        val alwaysFailing = FakeTransport().apply { handler = { throw IOException("token=SECRETO") } }
        try {
            client(alwaysFailing).request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("Debió lanzar TransferApiException")
        } catch (e: TransferApiException) {
            assertEquals(-1, e.code)
            assertFalse(e.message!!.contains("SECRETO"))
        }
        assertEquals(3, alwaysFailing.calls.size)
    }

    @Test
    fun cancelarAntesDePedirNoTocaLaRed() {
        val transport = FakeTransport()

        try {
            client(transport, shouldCancel = { true })
                .request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("Debió lanzar TransferCancelledException")
        } catch (expected: TransferCancelledException) {
            // ok
        }
        assertTrue(transport.calls.isEmpty())
    }

    @Test
    fun cancelarDuranteLaEsperaCortaLosReintentos() {
        val transport = FakeTransport().apply { handler = { TransferHttpResponse(500, "{}") } }
        var cancelled = false

        try {
            client(
                transport,
                sleeper = { cancelled = true },
                shouldCancel = { cancelled }
            ).request("GET", "https://api.example.com", serviceName = "Ejemplo")
            fail("Debió lanzar TransferCancelledException")
        } catch (expected: TransferCancelledException) {
            // ok
        }
        assertEquals(1, transport.calls.size)
    }
}
