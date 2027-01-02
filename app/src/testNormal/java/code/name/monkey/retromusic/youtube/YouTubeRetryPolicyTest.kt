/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class YouTubeRetryPolicyTest {

    private fun fallo(kind: YouTubeFailureKind, detalle: String? = null): YouTubeFailure =
        YouTubeFailure(kind, detalle)

    // --- classifyHttp ---

    @Test
    fun classifyHttp403EsForbidden() {
        assertEquals(YouTubeFailureKind.FORBIDDEN, YouTubeRetryPolicy.classifyHttp(403))
    }

    @Test
    fun classifyHttp429EsRateLimited() {
        assertEquals(YouTubeFailureKind.RATE_LIMITED, YouTubeRetryPolicy.classifyHttp(429))
    }

    @Test
    fun classifyHttp408EsNetwork() {
        assertEquals(YouTubeFailureKind.NETWORK, YouTubeRetryPolicy.classifyHttp(408))
    }

    @Test
    fun classifyHttp500Y503SonServerError() {
        assertEquals(YouTubeFailureKind.SERVER_ERROR, YouTubeRetryPolicy.classifyHttp(500))
        assertEquals(YouTubeFailureKind.SERVER_ERROR, YouTubeRetryPolicy.classifyHttp(503))
    }

    @Test
    fun classifyHttp404YOtrosSonUnknown() {
        assertEquals(YouTubeFailureKind.UNKNOWN, YouTubeRetryPolicy.classifyHttp(404))
        assertEquals(YouTubeFailureKind.UNKNOWN, YouTubeRetryPolicy.classifyHttp(200))
    }

    // --- shouldRetry ---

    @Test
    fun shouldRetryReintentosTransitoriosConIntentoMenorATres() {
        assertTrue(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.NETWORK), 1))
        assertTrue(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.NETWORK), 2))
        assertTrue(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.RATE_LIMITED), 1))
        assertTrue(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.SERVER_ERROR), 2))
    }

    @Test
    fun shouldRetryEsFalseAlcanzadoMaxAttempts() {
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.NETWORK), 3))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.RATE_LIMITED), 3))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.SERVER_ERROR), 3))
    }

    @Test
    fun shouldRetryEsFalseParaNoTransitorios() {
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.FORBIDDEN), 1))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.EXTRACTION), 1))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.NO_STREAM), 1))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.INVALID_URL), 1))
        assertFalse(YouTubeRetryPolicy.shouldRetry(fallo(YouTubeFailureKind.DISABLED), 1))
    }

    // --- delayMillisForAttempt ---

    @Test
    fun delayMillisForAttemptEs100020004000() {
        assertEquals(1000L, YouTubeRetryPolicy.delayMillisForAttempt(1))
        assertEquals(2000L, YouTubeRetryPolicy.delayMillisForAttempt(2))
        assertEquals(4000L, YouTubeRetryPolicy.delayMillisForAttempt(3))
    }

    @Test
    fun delayMillisForAttemptEstaLimitadoEn8000() {
        assertEquals(8000L, YouTubeRetryPolicy.delayMillisForAttempt(4))
        assertEquals(8000L, YouTubeRetryPolicy.delayMillisForAttempt(10))
    }

    // --- classifyThrowable ---

    @Test
    fun classifyThrowableIOExceptionEsNetwork() {
        val resultado = YouTubeRetryPolicy.classifyThrowable(IOException("fallo de red"))
        assertEquals(YouTubeFailureKind.NETWORK, resultado.kind)
        assertEquals("fallo de red", resultado.detail)
    }

    @Test
    fun classifyThrowable403ForbiddenEsForbidden() {
        assertEquals(YouTubeFailureKind.FORBIDDEN,
            YouTubeRetryPolicy.classifyThrowable(Exception("403 Forbidden")).kind)
    }

    @Test
    fun classifyThrowablePoTokenYSignInSonForbidden() {
        assertEquals(YouTubeFailureKind.FORBIDDEN,
            YouTubeRetryPolicy.classifyThrowable(Exception("PoToken invalido")).kind)
        assertEquals(YouTubeFailureKind.FORBIDDEN,
            YouTubeRetryPolicy.classifyThrowable(Exception("Sign in to confirm")).kind)
    }

    @Test
    fun classifyThrowable429YTooManyRequestsSonRateLimited() {
        assertEquals(YouTubeFailureKind.RATE_LIMITED,
            YouTubeRetryPolicy.classifyThrowable(Exception("429")).kind)
        assertEquals(YouTubeFailureKind.RATE_LIMITED,
            YouTubeRetryPolicy.classifyThrowable(Exception("Too Many Requests")).kind)
    }

    @Test
    fun classifyThrowableNoAudioStreamEsNoStream() {
        assertEquals(YouTubeFailureKind.NO_STREAM,
            YouTubeRetryPolicy.classifyThrowable(Exception("no audio stream found")).kind)
    }

    @Test
    fun classifyThrowableNombreConExtractionEsExtraccion() {
        class ExtractionException(msg: String) : Exception(msg)
        assertEquals(YouTubeFailureKind.EXTRACTION,
            YouTubeRetryPolicy.classifyThrowable(ExtractionException("falló el parseo")).kind)
    }

    @Test
    fun classifyThrowableIOExceptionConMensaje403EsNetwork() {
        assertEquals(YouTubeFailureKind.NETWORK,
            YouTubeRetryPolicy.classifyThrowable(IOException("403 Forbidden")).kind)
    }

    // --- isRetryable ---

    @Test
    fun isRetryableSoloParaTiposTransitorios() {
        assertTrue(YouTubeFailureKind.NETWORK.isRetryable)
        assertTrue(YouTubeFailureKind.RATE_LIMITED.isRetryable)
        assertTrue(YouTubeFailureKind.SERVER_ERROR.isRetryable)
        assertFalse(YouTubeFailureKind.FORBIDDEN.isRetryable)
        assertFalse(YouTubeFailureKind.EXTRACTION.isRetryable)
        assertFalse(YouTubeFailureKind.NO_STREAM.isRetryable)
        assertFalse(YouTubeFailureKind.INVALID_URL.isRetryable)
        assertFalse(YouTubeFailureKind.DISABLED.isRetryable)
        assertFalse(YouTubeFailureKind.STORAGE.isRetryable)
        assertFalse(YouTubeFailureKind.UNKNOWN.isRetryable)
    }
}
