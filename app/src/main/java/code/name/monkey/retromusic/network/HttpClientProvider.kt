/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network

import okhttp3.ConnectionPool
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * I4 — Provider de clientes HTTP compartidos.
 *
 * Centraliza la creación de [OkHttpClient] para que todos los servicios de la app
 * compartan el mismo connection pool y dispatcher. Esto reduce el número de
 * conexiones TCP abiertas y mejora la eficiencia de red.
 *
 * Uso:
 *  - [default] — cliente compartido con timeouts estándar (10s/20s/20s)
 *  - [forTimeouts] — crea un cliente derivado del default con timeouts personalizados,
 *    compartiendo el connection pool y dispatcher
 *  - [withNetworkPolicy] — cliente con el interceptor de [NetworkPolicy] aplicado
 */
object HttpClientProvider {

    private val connectionPool = ConnectionPool(5, 5, TimeUnit.MINUTES)
    private val dispatcher = Dispatcher().apply {
        maxRequests = 64
        maxRequestsPerHost = 5
    }

    /** Cliente compartido con timeouts estándar. */
    val default: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(connectionPool)
            .dispatcher(dispatcher)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Crea un cliente derivado del default con timeouts personalizados.
     * Comparte el connection pool y dispatcher del cliente default.
     */
    fun forTimeouts(
        connectTimeoutSec: Long = 10,
        readTimeoutSec: Long = 20,
        writeTimeoutSec: Long = 20
    ): OkHttpClient = default.newBuilder()
        .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
        .build()
}
