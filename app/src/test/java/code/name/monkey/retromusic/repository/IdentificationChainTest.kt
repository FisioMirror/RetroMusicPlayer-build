package code.name.monkey.retromusic.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class IdentificationChainTest {

    @Test
    fun `el fallback no se ejecuta si el proveedor principal tiene éxito`() = runBlocking {
        var fallbackCalls = 0

        val result = withIdentificationFallback(
            primary = { "primary-ok" },
            fallback = {
                fallbackCalls++
                "fallback-ok"
            },
            isSuccess = { it == "primary-ok" || it == "fallback-ok" },
            onBothFailed = { primary, fallback -> "$primary | $fallback" }
        )

        assertEquals("primary-ok", result)
        assertEquals(0, fallbackCalls)
    }

    @Test
    fun `el fallback recupera un fallo del proveedor principal`() = runBlocking {
        var fallbackCalls = 0

        val result = withIdentificationFallback(
            primary = { "primary-error" },
            fallback = {
                fallbackCalls++
                "fallback-ok"
            },
            isSuccess = { it == "fallback-ok" },
            onBothFailed = { primary, fallback -> "$primary | $fallback" }
        )

        assertEquals("fallback-ok", result)
        assertEquals(1, fallbackCalls)
    }

    @Test
    fun `si ambos fallan se conservan los errores sin duplicados`() = runBlocking {
        val result = withIdentificationFallback(
            primary = { "primary-error" },
            fallback = { "fallback-error" },
            isSuccess = { false },
            onBothFailed = { primary, fallback ->
                listOf(primary, fallback).distinct().joinToString(" | ")
            }
        )

        assertEquals("primary-error | fallback-error", result)
    }

    @Test
    fun `sin fallback autorizado se devuelve el error original`() = runBlocking {
        val result = withIdentificationFallback(
            primary = { "primary-error" },
            fallback = null,
            isSuccess = { false },
            onBothFailed = { primary, fallback -> "$primary | $fallback" }
        )

        assertEquals("primary-error", result)
    }
}
