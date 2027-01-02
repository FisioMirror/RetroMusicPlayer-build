/*
 * Copyright (c) 2020 Hemanth Savarla.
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
 *
 */
package code.name.monkey.retromusic.service

import code.name.monkey.retromusic.db.PlayEventEntity

/**
 * D1/J2 — origen explícito de la cola que está sonando.
 *
 * Quien arma una cola con intención propia (detalle de playlist, sesión DJ…) llama a [mark]
 * justo antes de `MusicPlayerRemote.openQueue`. `MusicService.openQueue` llama a
 * [onQueueOpened], que consume la marca si es reciente; cualquier otra cola queda como
 * [PlayEventEntity.ORIGIN_MANUAL]. Así una marca vieja nunca contamina una cola manual.
 */
object PlaybackOriginTag {

    @Volatile
    private var pending: String? = null

    @Volatile
    private var pendingAt: Long = 0L

    /** Origen de la cola abierta más recientemente. */
    @Volatile
    var queueOrigin: String = PlayEventEntity.ORIGIN_MANUAL
        private set

    @JvmStatic
    fun mark(origin: String, now: Long = System.currentTimeMillis()) {
        pending = origin
        pendingAt = now
    }

    @JvmStatic
    fun onQueueOpened(now: Long = System.currentTimeMillis()) {
        queueOrigin = PlayOriginResolver.consume(pending, pendingAt, now)
        pending = null
        pendingAt = 0L
    }

    /** Solo para tests. */
    internal fun reset() {
        pending = null
        pendingAt = 0L
        queueOrigin = PlayEventEntity.ORIGIN_MANUAL
    }
}

/** Lógica pura del origen (testeable sin Android). */
object PlayOriginResolver {

    /** Ventana en la que una marca se considera hecha para la cola que se está abriendo. */
    const val FRESH_MS = 10_000L

    private const val POC_DIR = "/youtube_downloads/"

    fun consume(pending: String?, pendingAt: Long, now: Long): String {
        if (pending.isNullOrBlank()) return PlayEventEntity.ORIGIN_MANUAL
        val age = now - pendingAt
        if (age < 0 || age > FRESH_MS) return PlayEventEntity.ORIGIN_MANUAL
        return if (pending in PlayEventEntity.ALL_ORIGINS) pending else PlayEventEntity.ORIGIN_MANUAL
    }

    /** El archivo descargado por el PoC de YouTube manda sobre el origen de la cola. */
    fun resolve(queueOrigin: String, path: String?): String =
        if (isPocPath(path)) PlayEventEntity.ORIGIN_POC else queueOrigin

    fun isPocPath(path: String?): Boolean {
        if (path.isNullOrBlank()) return false
        return path.replace('\\', '/').contains(POC_DIR, ignoreCase = true)
    }
}

/**
 * D1/J2 — reloj de escucha real: suma solo el tiempo en reproducción, de modo que las
 * pausas no inflan `ms_played` y un salto registra lo que de verdad se escuchó.
 */
class PlayClock {
    private var accumulated = 0L
    private var runningSince = -1L

    val isRunning: Boolean get() = runningSince >= 0

    fun start(now: Long, running: Boolean) {
        accumulated = 0L
        runningSince = if (running) now else -1L
    }

    /** @return true si estaba pausado y arrancó. */
    fun resume(now: Long): Boolean {
        if (runningSince >= 0) return false
        runningSince = now
        return true
    }

    /** @return true si estaba corriendo y se pausó. */
    fun pause(now: Long): Boolean {
        if (runningSince < 0) return false
        accumulated += (now - runningSince).coerceAtLeast(0L)
        runningSince = -1L
        return true
    }

    fun elapsed(now: Long): Long =
        accumulated + if (runningSince >= 0) (now - runningSince).coerceAtLeast(0L) else 0L
}
