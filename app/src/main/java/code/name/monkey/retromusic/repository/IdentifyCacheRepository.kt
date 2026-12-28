/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.db.IdentifyCacheDao
import code.name.monkey.retromusic.db.IdentifyCacheEntity
import com.google.gson.Gson
import java.io.File

/** Persiste resultados de identificación sin guardar huellas en logs ni credenciales. */
class IdentifyCacheRepository(private val dao: IdentifyCacheDao) {
    private val gson = Gson()

    suspend fun resultFor(file: File): IdentifyResult? =
        dao.get(cacheKey(file))?.resultJson?.let(::decodeResult)

    suspend fun candidatesFor(file: File): IdentifyCandidatesResult? =
        dao.get(cacheKey(file))?.candidatesJson?.let(::decodeCandidates)

    suspend fun fingerprintFor(file: File): Pair<Int, String>? {
        val entity = dao.get(cacheKey(file)) ?: return null
        if (entity.fingerprint.isBlank()) return null
        return entity.durationSeconds to entity.fingerprint
    }

    suspend fun resultForFingerprint(fingerprint: String): IdentifyResult? =
        dao.getByFingerprint(fingerprint)?.resultJson?.let(::decodeResult)

    suspend fun candidatesForFingerprint(fingerprint: String): IdentifyCandidatesResult? =
        dao.getByFingerprint(fingerprint)?.candidatesJson?.let(::decodeCandidates)

    suspend fun trackForMbid(mbid: String): IdentifiedTrack? {
        val entity = dao.getByMbid(mbid) ?: return null
        return decodeCandidates(entity.candidatesJson)
            ?.candidates
            ?.firstOrNull { it.mbid == mbid }
            ?: decodeResult(entity.resultJson)?.track?.takeIf { it.mbid == mbid }
    }

    suspend fun saveFingerprint(file: File, fingerprint: Pair<Int, String>) {
        val key = cacheKey(file)
        val existing = dao.get(key)
        dao.upsert(
            (existing ?: newEntity(file)).copy(
                fingerprint = fingerprint.second,
                durationSeconds = fingerprint.first,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveResult(
        file: File,
        fingerprint: Pair<Int, String>?,
        result: IdentifyResult
    ) {
        if (!result.ok) return
        val key = cacheKey(file)
        val existing = dao.get(key)
        val track = result.track
        dao.upsert(
            (existing ?: newEntity(file)).copy(
                fingerprint = fingerprint?.second ?: existing?.fingerprint.orEmpty(),
                durationSeconds = fingerprint?.first
                    ?: existing?.durationSeconds
                    ?: track?.durationSeconds
                    ?: 0,
                mbid = track?.mbid?.takeIf(String::isNotBlank) ?: existing?.mbid.orEmpty(),
                resultJson = gson.toJson(result.copy(fromCache = false)),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveCandidates(
        file: File,
        fingerprint: Pair<Int, String>?,
        result: IdentifyCandidatesResult
    ) {
        if (result.candidates.isEmpty()) return
        val key = cacheKey(file)
        val existing = dao.get(key)
        val mbid = result.candidates.firstOrNull { !it.mbid.isNullOrBlank() }?.mbid
            ?: existing?.mbid.orEmpty()
        dao.upsert(
            (existing ?: newEntity(file)).copy(
                fingerprint = fingerprint?.second ?: existing?.fingerprint.orEmpty(),
                durationSeconds = fingerprint?.first
                    ?: existing?.durationSeconds
                    ?: result.candidates.firstOrNull()?.durationSeconds
                    ?: 0,
                mbid = mbid,
                candidatesJson = gson.toJson(result),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun clear() = dao.clear()

    suspend fun deleteOlderThan(cutoff: Long) = dao.deleteOlderThan(cutoff)

    private fun newEntity(file: File) = IdentifyCacheEntity(
        cacheKey = cacheKey(file),
        filePath = file.absolutePath,
        fileModified = file.lastModified()
    )

    private fun cacheKey(file: File): String = "${file.absolutePath}:${file.lastModified()}"

    private fun decodeResult(json: String): IdentifyResult? = runCatching {
        gson.fromJson(json, IdentifyResult::class.java)?.copy(fromCache = true)
    }.getOrNull()

    private fun decodeCandidates(json: String): IdentifyCandidatesResult? = runCatching {
        gson.fromJson(json, IdentifyCandidatesResult::class.java)
    }.getOrNull()
}
