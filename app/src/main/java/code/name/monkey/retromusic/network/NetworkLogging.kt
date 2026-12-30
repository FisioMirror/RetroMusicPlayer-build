/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import android.util.Log
import code.name.monkey.retromusic.BuildConfig
import okhttp3.Interceptor
import okhttp3.Response
import java.util.concurrent.TimeUnit

/**
 * N12 — Log de red seguro.
 *
 * Nunca imprime URLs completas (las APIs de Last.fm/LRCLIB llevan claves o tokens en query),
 * headers (`Authorization`, `xi-api-key`, cookies), ni cuerpos de request/response. Solo deja
 * método, host, código HTTP y duración, y únicamente en builds debug.
 */
fun safeNetworkLogger(enabled: Boolean = BuildConfig.DEBUG): Interceptor = Interceptor { chain ->
    if (!enabled) return@Interceptor chain.proceed(chain.request())
    val request = chain.request()
    val started = System.nanoTime()
    val response: Response = chain.proceed(request)
    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started)
    Log.d(
        "RetroNetwork",
        "${request.method} ${request.url.host} -> ${response.code} (${elapsedMs}ms)"
    )
    response
}
