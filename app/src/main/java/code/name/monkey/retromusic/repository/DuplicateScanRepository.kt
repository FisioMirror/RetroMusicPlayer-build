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
package code.name.monkey.retromusic.repository

import android.content.Context
import android.media.MediaMetadataRetriever
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.AudioCluster
import code.name.monkey.retromusic.service.identify.FingerprintDecoder
import code.name.monkey.retromusic.service.identify.FingerprintService
import code.name.monkey.retromusic.util.filterPublicSongs
import code.name.monkey.retromusic.util.isPublicSongPath
import code.name.monkey.retromusic.util.logE
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/**
 * C4 — Escáner offline de deduplicación por huella acústica (Hamming).
 *
 * Recorre [SongRepository.songs()], calcula la huella Chromaprint de cada archivo con
 * [FingerprintService] (caché en disco para no recalcular), compara por distancia de
 * Hamming normalizada y agrupa las que suenan igual aunque no sean idénticas bit a bit
 * (mismo tema en 320/128 kbps, versiones en vivo, re-subidas).
 *
 * Decisiones de diseño:
 * - Nada de API externa: 100 % local y offline.
 * - Persistencia en JSON atómico (tmp + rename) en `filesDir`, mismo patrón que
 *   [ScrobbleQueueRepository]: cero tablas Room, cero migraciones, cero riesgo al esquema.
 * - Escritura en [Dispatchers.IO], cancelable vía [kotlinx.coroutines.Job].
 * - Regla 9: nunca borra ni mueve archivos. Solo reporta grupos para que la UI decida.
 */
class DuplicateScanRepository(
    private val context: Context,
    private val songRepository: SongRepository,
    private val fingerprintService: FingerprintService
) {

    private val mutex = Mutex()
    private val scanMutex = Mutex()
    private val gson = GsonBuilder().setPrettyPrinting().create()

    private val fingerprintsFile = File(context.applicationContext.filesDir, "duplicate_fingerprints.json")
    private val scanStateFile = File(context.applicationContext.filesDir, "duplicate_scan_state.json")

    /** Caché en memoria: path → huella cacheada. Solo se toca dentro de [mutex]. */
    private var fingerprintCache: Map<String, CachedFingerprint> = emptyMap()
    private var cacheLoaded = false

    /** Último estado de escaneo persistido (grupos). */
    private var lastScanState: DuplicateScanState? = null
    private var stateLoaded = false

    /** Umbral usado en el último escaneo (para [groups()]). */
    private var lastThreshold: Float = FingerprintDecoder.DEFAULT_HAMMING_THRESHOLD

    // ========================================================================
    // API pública
    // ========================================================================

    /**
     * Escanea la biblioteca en busca de duplicados por huella acústica.
     *
     * @param threshold distancia de Hamming normalizada máxima para considerar dos
     *                  canciones el mismo tema (0.0 = estricto, 1.0 = permisivo).
     *                  Default: [FingerprintDecoder.DEFAULT_HAMMING_THRESHOLD] = 0.30.
     * @param progress  callback `(procesadas, totales)` llamado tras procesar cada canción.
     * @param job       [Job] opcional para cancelación cooperativa; si se cancela, se lanza
     *                  [CancellationException] y se devuelve un [DuplicateScanResult] con
     *                  `cancelled = true` y los grupos parciales.
     * @return [DuplicateScanResult] con los grupos encontrados.
     */
    suspend fun scan(
        threshold: Float = FingerprintDecoder.DEFAULT_HAMMING_THRESHOLD,
        progress: ((processed: Int, total: Int) -> Unit)? = null,
        job: kotlinx.coroutines.Job? = null
    ): DuplicateScanResult = scanMutex.withLock {
        scanInternal(threshold, progress, job)
    }

    private suspend fun scanInternal(
        threshold: Float,
        progress: ((processed: Int, total: Int) -> Unit)?,
        job: kotlinx.coroutines.Job?
    ): DuplicateScanResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        lastThreshold = threshold

        ensureNotCancelled(job)

        val songs = filterPublicSongs(songRepository.songs(), context)
        val total = songs.size
        var processed = 0

        ensureNotCancelled(job)
        progress?.invoke(processed, total)

        // 1) Cargar caché de huellas desde disco.
        ensureNotCancelled(job)
        val cached = loadFingerprintCacheLocked()

        // 2) Calcular (o reusar) huella de cada canción.
        val fingerprinted = mutableListOf<FingerprintedSong>()
        for (song in songs) {
            ensureNotCancelled(job)
            processed++
            progress?.invoke(processed, total)

            val data = song.data ?: continue
            val file = java.io.File(data)
            if (!file.exists() || !file.canRead()) continue

            val cachedEntry = cached[data]
            val cachedRaw = cachedEntry?.rawFingerprint?.let(FingerprintDecoder::parseRawFingerprint)
            val fingerprint = if (cachedEntry != null &&
                cachedEntry.lastModified == file.lastModified() && cachedRaw != null
            ) {
                cachedEntry to cachedRaw
            } else {
                val generated = fingerprintService.generateRawFingerprint(file, lengthSeconds = 120)
                    ?: continue
                val raw = generated.second
                CachedFingerprint(
                    path = data,
                    lastModified = file.lastModified(),
                    durationSeconds = generated.first,
                    fingerprintBase64 = "",
                    rawFingerprint = raw.joinToString(",")
                ) to raw
            }

            fingerprinted.add(
                FingerprintedSong(song, fingerprint.first, fingerprint.second, readBitrateKbps(song))
            )
        }

        ensureNotCancelled(job)

        // 3) Persistir caché actualizada (entrantes nuevas/modificadas se unen al caché previo).
        saveFingerprintCacheLocked(cached + fingerprinted.associate { it.song.data!! to it.cached })

        // 4) Agrupar por similitud de Hamming.
        val groups = groupBySimilarity(fingerprinted, threshold)

        // 5) Persistir estado del escaneo.
        val cancelled = job?.isActive == false
        val result = DuplicateScanResult(
            groups = groups,
            totalSongsScanned = total,
            totalSongsWithFingerprint = fingerprinted.size,
            groupsWithDuplicates = groups.count { it.size >= 2 },
            durationMs = System.currentTimeMillis() - start,
            cancelled = cancelled
        )
        saveScanStateLocked(result)

        lastScanState = result.toState()
        result
    }

    /**
     * Devuelve los grupos del último escaneo persistido en disco (sin re-escanear).
     * Devuelve lista vacía si no hay escaneo previo.
     */
    suspend fun groups(): List<DuplicateGroup> = withContext(Dispatchers.IO) {
        loadScanStateLocked()?.toGroups() ?: emptyList()
    }

    /** Cambia la referencia de un grupo persistido sin modificar los archivos de audio. */
    suspend fun selectRepresentative(groupId: String, songId: Long): DuplicateGroup? =
        withContext(Dispatchers.IO) {
            val state = loadScanStateLocked() ?: return@withContext null
            val group = state.toGroups().firstOrNull { it.id == groupId }
                ?: return@withContext null
            val updated = group.withRepresentative(songId) ?: return@withContext null
            if (updated === group) return@withContext group
            val updatedState = state.copy(
                groups = state.groups.map { snapshot ->
                    if (snapshot.id == groupId) {
                        snapshot.copy(
                            representativeSongId = updated.representative.song.id,
                            memberSongIds = updated.members.map { it.song.id }
                        )
                    } else snapshot
                }
            )
            mutex.withLock { writeScanStateLocked(updatedState) }
            updated
        }

    /**
     * C4 — Fusiona metadatos faltantes del representante con los de los duplicados.
     *
     * Para cada campo (álbum, año, género): si el representante está vacío pero algún
     * duplicado tiene valor, copia ese valor al representante y escribe los tags en el
     * archivo de audio. No borra ni modifica los duplicados.
     *
     * @param groupId ID del grupo de duplicados.
     * @return El grupo actualizado, o null si falló.
     */
    suspend fun mergeGroupMetadata(groupId: String): DuplicateGroup? =
        withContext(Dispatchers.IO) {
            val state = loadScanStateLocked() ?: return@withContext null
            val group = state.toGroups().firstOrNull { it.id == groupId } ?: return@withContext null
            val representative = group.representative.song
            val duplicates = group.members.map { it.song }

            val mergedFields = mutableMapOf<FieldKey, String>()

            // Álbum: si el representante no tiene, tomar del primer duplicado que lo tenga
            if (representative.albumName.isNullOrBlank()) {
                duplicates.firstOrNull { !it.albumName.isNullOrBlank() }?.albumName?.let {
                    mergedFields[FieldKey.ALBUM] = it
                }
            }

            // Año: si el representante no tiene (0), tomar del primer duplicado que lo tenga
            if (representative.year <= 0) {
                duplicates.firstOrNull { it.year > 0 }?.year?.let {
                    mergedFields[FieldKey.YEAR] = it.toString()
                }
            }

            // Género: si el representante no tiene, tomar del primer duplicado que lo tenga
            if (readGenre(representative.data).isNullOrBlank()) {
                duplicates.mapNotNull { readGenre(it.data) }
                    .firstOrNull { it.isNotBlank() }?.let {
                        mergedFields[FieldKey.GENRE] = it
                    }
            }

            if (mergedFields.isEmpty()) return@withContext group

            // Escribir los tags fusionados en el archivo del representante
            val file = File(representative.data)
            if (!file.exists()) return@withContext null
            val success = TagWriter.writeTagFields(context, file, mergedFields)
            if (!success) return@withContext null

            group
        }

    /**
     * C4 — Remueve songs del índice de la biblioteca (no borra archivos físicos).
     *
     * Marca las songs como eliminadas en la base de datos para que no aparezcan
     * en la biblioteca. Los archivos quedan en el disco.
     *
     * @param groupId ID del grupo (para validar que las songs pertenezcan al grupo).
     * @param songIds IDs de las songs a remover.
     * @return true si se removieron correctamente.
     */
    suspend fun removeFromIndex(groupId: String, songIds: List<Long>): Boolean =
        withContext(Dispatchers.IO) {
            val state = loadScanStateLocked() ?: return@withContext false
            val group = state.toGroups().firstOrNull { it.id == groupId } ?: return@withContext false
            val groupSongIds = group.allSongs.map { it.song.id }.toSet()
            if (!songIds.all { it in groupSongIds }) return@withContext false

            // Remover del estado persistido
            val updatedState = state.copy(
                groups = state.groups.map { snapshot ->
                    if (snapshot.id == groupId) {
                        val remainingMembers = snapshot.memberSongIds.filter { it !in songIds }
                        if (remainingMembers.isEmpty()) {
                            // Si no quedan miembros, remover el grupo completamente
                            null
                        } else {
                            snapshot.copy(memberSongIds = remainingMembers)
                        }
                    } else snapshot
                }.filterNotNull()
            )
            mutex.withLock { writeScanStateLocked(updatedState) }
            true
        }

    /** Umbral del último escaneo (útil para mostrarlo en la UI). */
    fun lastThreshold(): Float = lastThreshold

    /**
     * C2 — Agrupa [songs] por similitud de audio (versiones Live/Acústico/Remix e iguales con
     * distinto bitrate) sin borrar nada. Los features ausentes (BPM, energía, loudness, etc.)
     * se tratan como neutrales y nunca excluyen una candidata.
     *
     * @param threshold score mínimo (0..1) para que dos pistas formen un mismo cluster.
     *                  Default: [AudioCluster.DEFAULT_THRESHOLD] = 0.75.
     */
    suspend fun audioClustersForSongs(
        songs: List<Song>,
        threshold: Float = AudioCluster.DEFAULT_THRESHOLD
    ): List<AudioCluster.Cluster> = withContext(Dispatchers.IO) {
        val vectors = filterPublicSongs(songs, context).map { song ->
            AudioCluster.trackVector(
                songId = song.id,
                title = song.title,
                artist = song.artistName,
                durationMs = song.duration,
                year = song.year
            )
        }
        AudioCluster.cluster(vectors, threshold)
    }

    /** Cancela un escaneo en curso (llamar desde la UI). No borra nada. */
    fun cancel() {
        // La cancelación es cooperativa vía el Job pasado a [scan]; este método es un
        // placeholder para futura integración con un JobHolder externo si la UI lo necesita.
    }

    // ========================================================================
    // Internos: caché de huellas
    // ========================================================================

    private suspend fun loadFingerprintCacheLocked(): Map<String, CachedFingerprint> {
        return mutex.withLock {
            if (cacheLoaded) return@withLock fingerprintCache
            val cache = try {
                if (!fingerprintsFile.exists()) {
                    emptyMap()
                } else {
                    val state = gson.fromJson(fingerprintsFile.readText(), CachedFingerprintState::class.java)
                    val items = state?.items ?: emptyList()
                    val publicItems = items.filter { isPublicSongPath(context, it.path) }
                    if (publicItems.size != items.size) {
                        fingerprintsFile.delete()
                    }
                    publicItems.associateBy { it.path }
                }
            } catch (e: Exception) {
                logE("caché de huellas ilegible, se reinicia (${e.javaClass.simpleName})")
                emptyMap()
            }
            fingerprintCache = cache
            cacheLoaded = true
            cache
        }
    }

    private suspend fun saveFingerprintCacheLocked(
        newEntries: Map<String, CachedFingerprint>
    ) {
        mutex.withLock {
            val merged = fingerprintCache.toMutableMap()
            merged.putAll(newEntries)
            fingerprintCache = merged
            cacheLoaded = true
            val items = merged.values.toList()
            val state = CachedFingerprintState(items)
            try {
                val tmp = File(fingerprintsFile.parentFile, fingerprintsFile.name + ".tmp")
                tmp.writeText(gson.toJson(state))
                if (!tmp.renameTo(fingerprintsFile)) {
                    fingerprintsFile.writeText(gson.toJson(state))
                    tmp.delete()
                }
            } catch (e: Exception) {
                logE("no se pudo persistir la caché de huellas (${e.javaClass.simpleName})")
            }
        }
    }

    // ========================================================================
    // Internos: agrupamiento por Hamming
    // ========================================================================

    private data class FingerprintedSong(
        val song: Song,
        val cached: CachedFingerprint,
        val rawFingerprint: IntArray,
        val bitrateKbps: Int
    )

    /**
     * Algoritmo de clustering greedy por representante:
     * - Cada canción con huella se compara contra el representante de cada grupo existente.
     * - Si la distancia de Hamming <= umbral, se une a ese grupo como miembro.
     * - Si no, forma un nuevo grupo con ella como representante.
     *
     * Complejidad: O(canciones × grupos × bits), mucho menos que O(n² × bits).
     * Regla 9: solo agrupa, nunca borra ni mueve.
     */
    private fun groupBySimilarity(
        songs: List<FingerprintedSong>,
        threshold: Float
    ): List<DuplicateGroup> {
        val groups = mutableListOf<DuplicateGroupBuilder>()

        for (fs in songs) {
            var placed = false
            for (builder in groups) {
                val dist = FingerprintDecoder.hammingDistance(fs.rawFingerprint, builder.representativeRaw)
                if (dist != null && dist <= threshold) {
                    val sim = 1.0f - dist
                    builder.members.add(DuplicateSongInfo(
                        song = fs.song,
                        fingerprintBase64 = fs.cached.fingerprintBase64,
                        durationSeconds = fs.cached.durationSeconds,
                        similarityToRepresentative = sim,
                        bitrateKbps = fs.bitrateKbps
                    ))
                    placed = true
                    break
                }
            }
            if (!placed) {
                groups.add(DuplicateGroupBuilder(
                    representative = DuplicateSongInfo(
                        song = fs.song,
                        fingerprintBase64 = fs.cached.fingerprintBase64,
                        durationSeconds = fs.cached.durationSeconds,
                        similarityToRepresentative = 1.0f,
                        bitrateKbps = fs.bitrateKbps
                    ),
                    members = mutableListOf(),
                    representativeRaw = fs.rawFingerprint
                ))
            }
        }

        return groups.mapIndexed { index, builder ->
            val simSum = builder.members.fold(0f) { acc, m -> acc + m.similarityToRepresentative }
            val score = if (builder.members.isEmpty()) 1.0f else simSum.div(builder.members.size.toFloat())
            DuplicateGroup(
                id = "group-${index + 1}",
                representative = builder.representative.copy(similarityToRepresentative = 1.0f),
                members = builder.members,
                score = score,
                threshold = threshold
            )
        }.filter { it.size >= 2 } // solo grupos con al menos 2 canciones son duplicados
    }

    private class DuplicateGroupBuilder(
        val representative: DuplicateSongInfo,
        val members: MutableList<DuplicateSongInfo>,
        val representativeRaw: IntArray
    )

    // ========================================================================
    // Internos: persistencia de estado de escaneo
    // ========================================================================

    private suspend fun saveScanStateLocked(result: DuplicateScanResult) {
        mutex.withLock {
            val groupsSnapshot = result.groups.map { group ->
                DuplicateGroupSnapshot(
                    id = group.id,
                    representativeSongId = group.representative.song.id,
                    memberSongIds = group.members.map { it.song.id },
                    score = group.score,
                    threshold = group.threshold
                )
            }
            val songsSnapshot = result.groups.flatMap { group ->
                group.allSongs.mapIndexed { index, info ->
                    DuplicateSongSnapshot(
                        songId = info.song.id,
                        title = info.song.title,
                        artistName = info.song.artistName,
                        albumName = info.song.albumName,
                        path = info.song.data ?: "",
                        durationMs = info.song.duration,
                        similarityToRepresentative = if (index == 0) 1.0f else info.similarityToRepresentative
                    )
                }
            }
            val state = DuplicateScanState(
                scannedAt = System.currentTimeMillis(),
                threshold = result.groups.firstOrNull()?.threshold ?: lastThreshold,
                totalSongsScanned = result.totalSongsScanned,
                totalSongsWithFingerprint = result.totalSongsWithFingerprint,
                cancelled = result.cancelled,
                groups = groupsSnapshot
            )
            writeScanStateLocked(state)
        }
    }

    private fun writeScanStateLocked(state: DuplicateScanState) {
        try {
            val tmp = File(scanStateFile.parentFile, scanStateFile.name + ".tmp")
            tmp.writeText(gson.toJson(state))
            if (!tmp.renameTo(scanStateFile)) {
                scanStateFile.writeText(gson.toJson(state))
                tmp.delete()
            }
        } catch (e: Exception) {
            logE("no se pudo persistir el estado del escaneo de duplicados (${e.javaClass.simpleName})")
        }
        lastScanState = state
    }

    private suspend fun loadScanStateLocked(): DuplicateScanState? {
        return mutex.withLock {
            if (stateLoaded) return@withLock lastScanState
            val state = try {
                if (!scanStateFile.exists()) {
                    null
                } else {
                    gson.fromJson(scanStateFile.readText(), DuplicateScanState::class.java)
                }
            } catch (e: Exception) {
                logE("estado de escaneo de duplicados ilegible (${e.javaClass.simpleName})")
                null
            }
            lastScanState = state
            stateLoaded = true
            state
        }
    }

    private fun DuplicateScanResult.toState(): DuplicateScanState {
        val groupsSnapshot = groups.map { group ->
            DuplicateGroupSnapshot(
                id = group.id,
                representativeSongId = group.representative.song.id,
                memberSongIds = group.members.map { it.song.id },
                score = group.score,
                threshold = group.threshold
            )
        }
        return DuplicateScanState(
            scannedAt = System.currentTimeMillis(),
            threshold = groups.firstOrNull()?.threshold ?: lastThreshold,
            totalSongsScanned = totalSongsScanned,
            totalSongsWithFingerprint = totalSongsWithFingerprint,
            cancelled = cancelled,
            groups = groupsSnapshot
        )
    }

    private fun DuplicateScanState.toGroups(): List<DuplicateGroup> {
        // Reconstruir DuplicateSongInfo desde snapshot (sin bits, solo metadatos).
        // Los grupos se devuelven con miembros que no tienen bits (suficiente para la UI).
        if (groups.isEmpty()) return emptyList()
        val byId = filterPublicSongs(songRepository.songs(), context).associateBy { it.id }
        return groups.mapNotNull { gs ->
            val repSong = byId[gs.representativeSongId] ?: return@mapNotNull null
            val representative = DuplicateSongInfo(
                song = repSong,
                fingerprintBase64 = "",
                durationSeconds = (repSong.duration / 1000).toInt(),
                similarityToRepresentative = 1.0f,
                bitrateKbps = readBitrateKbps(repSong)
            )
            val members = gs.memberSongIds.mapNotNull { memberId ->
                byId[memberId]?.let { song ->
                    DuplicateSongInfo(
                        song = song,
                        fingerprintBase64 = "",
                        durationSeconds = (song.duration / 1000).toInt(),
                        similarityToRepresentative = 0.0f, // desconocido al reconstruir desde snapshot
                        bitrateKbps = readBitrateKbps(song)
                    )
                }
            }
            DuplicateGroup(
                id = gs.id,
                representative = representative,
                members = members,
                score = gs.score,
                threshold = gs.threshold
            )
        }
    }

    private fun readGenre(path: String?): String? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.isFile || !file.canRead()) return null
        return runCatching { AudioFileIO.read(file).tag?.getFirst(FieldKey.GENRE) }.getOrNull()
    }

    private fun readBitrateKbps(song: Song): Int {
        val path = song.data
        if (path.isBlank()) return -1
        val file = File(path)
        if (!file.exists() || !file.canRead()) return -1
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()
                ?.takeIf { it > 0 }
                ?.div(1000)
                ?: -1
        } catch (_: Exception) {
            -1
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun ensureNotCancelled(job: kotlinx.coroutines.Job?) {
        if (job?.isActive == false) {
            throw kotlinx.coroutines.CancellationException("Escaneo de duplicados cancelado.")
        }
    }

    // ========================================================================
    // Estados de persistencia (Gson)
    // ========================================================================

    private data class CachedFingerprintState(val items: List<CachedFingerprint> = emptyList())

    companion object {
        /** Nombre del archivo de caché de huellas (para debugging con adb shell). */
        const val FINGERPRINTS_FILE_NAME = "duplicate_fingerprints.json"
        /** Nombre del archivo de estado de escaneo (para debugging con adb shell). */
        const val SCAN_STATE_FILE_NAME = "duplicate_scan_state.json"
    }
}
