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

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.tagflow.ArtistMismatch
import code.name.monkey.retromusic.service.tagflow.ArtistMismatchDismissStore
import code.name.monkey.retromusic.service.tagflow.collect
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.isVaultContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A2 — Escaneo de biblioteca en busca de discrepancias de artista con el proveedor configurado.
 *
 * Nunca escribe etiquetas: solo detecta y reporta para que el usuario decida fila a fila
 * desde la UI. Regla 8: excluye archivos del baúl privado; ignora paths en blanco o
 * archivos inexistentes.
 */
class ArtistMismatchScanRepository(
    private val context: Context,
    private val identifyRepository: IdentifyRepository,
    private val dismissStore: ArtistMismatchDismissStore = ArtistMismatchDismissStore(context)
) {

    private val jobLock = Any()
    /** Job del escaneo en curso (establecido desde [scan] para cancelación cooperativa). */
    private var scanJob: Job? = null

    /** `true` mientras hay un escaneo en curso. */
    val isScanning: Boolean
        get() = synchronized(jobLock) { scanJob?.isActive == true }

    /** Cancela el escaneo en curso (cooperativo: se respeta entre canciones). No borra nada. */
    fun cancel() = synchronized(jobLock) { scanJob?.cancel() }

    /** Persiste un rechazo para que la misma canción no reaparezca en escaneos posteriores. */
    fun dismiss(songId: Long) = dismissStore.dismiss(songId)

    /** Revierte un rechazo anterior, si el usuario quiere volver a revisarla. */
    fun undismiss(songId: Long) = dismissStore.undismiss(songId)

    /** IDs descartados hasta ahora (para la vista «Descartadas» y su deshacer). */
    fun dismissedIds(): Set<Long> = dismissStore.songIds

    /**
     * Identifica [songs] una a una y devuelve las discrepancias de artista encontradas.
     *
     * @param songs catálogo a revisar (se filtra y se limita a [MAX_SCAN_SONGS]).
     * @param onProgress callback `(hechas, totales)` invocado tras procesar cada canción.
     * @return [ArtistMismatch] ordenadas (ver [collect]).
     */
    suspend fun scan(
        songs: List<Song>,
        onProgress: (done: Int, total: Int) -> Unit
    ): List<ArtistMismatch> = withContext(Dispatchers.IO) {
        // El Job se captura ANTES de la sección crítica: `synchronized` no admite suspension points.
        val job = currentCoroutineContext()[Job]
        synchronized(jobLock) { scanJob = job }
        try {
            val candidates = songs
                .filter { isScannable(it) }
                .sortedBy { it.id }
                .take(MAX_SCAN_SONGS)

            val total = candidates.size
            onProgress(0, total)

            val pairs = mutableListOf<Pair<Song, IdentifiedTrack>>()
            var done = 0
            for (song in candidates) {
                currentCoroutineContext().ensureActive()
                val result = try {
                    identifyRepository.identify(File(song.data))
                } catch (e: Exception) {
                    null // fallo por canción: se cuenta y se sigue con la siguiente
                }
                done++
                onProgress(done, total)
                if (result?.ok == true) {
                    val track = result.track
                    if (track != null) {
                        pairs += song to track
                    }
                }
            }

            collect(pairs).filterNot { dismissStore.isDismissed(it.songId) }
        } finally {
            val job = currentCoroutineContext()[Job]
            synchronized(jobLock) {
                if (scanJob == job) {
                    scanJob = null
                }
            }
        }
    }

    private fun isScannable(song: Song): Boolean {
        if (song.isVaultContent()) return false
        val path = song.data
        if (path.isBlank()) return false
        val file = File(path)
        if (!file.exists()) return false
        return !VaultCryptoStore.isVaultPath(context, path)
    }

    private companion object {
        /** Máximo de canciones a identificar por escaneo para limitar requests remotos. */
        const val MAX_SCAN_SONGS = 500
    }
}
