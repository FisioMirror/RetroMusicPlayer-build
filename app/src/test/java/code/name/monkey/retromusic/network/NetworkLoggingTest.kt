/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import android.app.Application
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NetworkLoggingTest {

    private class FakeChain(
        private val request: Request,
        private val response: Response
    ) : Interceptor.Chain {
        var proceedCount = 0
        override fun request(): Request = request
        override fun proceed(request: Request): Response {
            proceedCount++
            return response
        }
        override fun connection(): Connection? = null
        override fun call(): Call = throw UnsupportedOperationException()
        override fun connectTimeoutMillis(): Int = 0
        override fun withConnectTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun readTimeoutMillis(): Int = 0
        override fun withReadTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
        override fun writeTimeoutMillis(): Int = 0
        override fun withWriteTimeout(timeout: Int, unit: TimeUnit): Interceptor.Chain = this
    }

    private fun requestWithSecrets() = Request.Builder()
        .url("https://api.example.com/v1/track?api_key=SECRET_KEY&token=XYZ")
        .header("Authorization", "Bearer TOKEN_SECRETO")
        .header("xi-api-key", "ELEVEN_SECRET")
        .build()

    private fun responseFor(request: Request) = Response.Builder()
        .request(request)
        .protocol(Protocol.HTTP_1_1)
        .code(200)
        .message("OK")
        .body("""{"secret":"NO_LOGUEAR"}""".toResponseBody())
        .build()

    @Test
    fun deshabilitadoNoRegistraNadaYDejaPasarLaRespuesta() {
        ShadowLog.clear()
        val request = requestWithSecrets()
        val response = responseFor(request)
        val chain = FakeChain(request, response)

        val result = safeNetworkLogger(enabled = false).intercept(chain)

        assertSame(response, result)
        assertEquals(1, chain.proceedCount)
        assertTrue(ShadowLog.getLogsForTag("RetroNetwork").isEmpty())
    }

    @Test
    fun habilitadoLogueaMetodoHostYEstadoSinTokensNiQuery() {
        ShadowLog.clear()
        val request = requestWithSecrets()
        val response = responseFor(request)
        val chain = FakeChain(request, response)

        val result = safeNetworkLogger(enabled = true).intercept(chain)

        assertSame(response, result)
        val logs = ShadowLog.getLogsForTag("RetroNetwork")
        assertEquals(1, logs.size)
        val message = logs.single().msg
        assertTrue(message, message.startsWith("GET api.example.com -> 200 ("))
        assertTrue(message.endsWith("ms)"))
        assertFalse(message, message.contains("SECRET"))
        assertFalse(message, message.contains("XYZ"))
        assertFalse(message, message.contains("api_key"))
        assertFalse(message, message.contains("Authorization"))
        assertFalse(message, message.contains("Bearer"))
        assertFalse(message, message.contains("NO_LOGUEAR"))
        assertFalse(message, message.contains("/v1/track"))
    }
}
