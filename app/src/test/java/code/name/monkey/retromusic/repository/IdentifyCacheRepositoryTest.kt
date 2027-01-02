/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.db.IdentifyCacheDao
import code.name.monkey.retromusic.db.IdentifyCacheEntity
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdentifyCacheRepositoryTest {

    @Test
    fun guardaHuellaResultadoYRecuperaPorArchivoHuellaYMBID() = runBlocking {
        val dao = FakeIdentifyCacheDao()
        val repository = IdentifyCacheRepository(dao)
        val file = File.createTempFile("identify-cache", ".mp3").apply {
            setLastModified(1_000L)
            deleteOnExit()
        }
        val fingerprint = 120 to "fingerprint-1"
        val track = track(mbid = "mbid-1")

        repository.saveFingerprint(file, fingerprint)
        repository.saveResult(file, fingerprint, IdentifyResult(ok = true, track = track))

        assertEquals(fingerprint, repository.fingerprintFor(file))
        val cached = repository.resultFor(file)
        assertTrue(cached?.fromCache == true)
        assertEquals(track, cached?.track)
        assertEquals(track, repository.resultForFingerprint(fingerprint.second)?.track)
        assertEquals(track, repository.trackForMbid("mbid-1"))
    }

    @Test
    fun conservaCandidatosYEliminaLaCache() = runBlocking {
        val repository = IdentifyCacheRepository(FakeIdentifyCacheDao())
        val file = File.createTempFile("identify-candidates", ".mp3").apply {
            setLastModified(2_000L)
            deleteOnExit()
        }
        val candidate = track(mbid = "mbid-2").copy(title = "Candidato")

        repository.saveCandidates(
            file,
            100 to "fingerprint-2",
            IdentifyCandidatesResult(candidates = listOf(candidate))
        )

        assertEquals(listOf(candidate), repository.candidatesFor(file)?.candidates)
        assertEquals(candidate, repository.trackForMbid("mbid-2"))
        repository.clear()
        assertNull(repository.candidatesFor(file))
        assertNull(repository.fingerprintFor(file))
    }

    private fun track(mbid: String) = IdentifiedTrack(
        acoustId = "acoustid-1",
        mbid = mbid,
        title = "Título",
        artist = "Artista",
        album = "Álbum",
        genre = "Rock",
        year = 2026,
        score = 95f,
        durationSeconds = 120
    )

    private class FakeIdentifyCacheDao : IdentifyCacheDao {
        private val rows = mutableMapOf<String, IdentifyCacheEntity>()

        override suspend fun upsert(entity: IdentifyCacheEntity) {
            rows[entity.cacheKey] = entity
        }

        override suspend fun get(cacheKey: String): IdentifyCacheEntity? = rows[cacheKey]

        override suspend fun getByFingerprint(fingerprint: String): IdentifyCacheEntity? =
            rows.values.filter { it.fingerprint == fingerprint && fingerprint.isNotEmpty() }
                .maxByOrNull { it.updatedAt }

        override suspend fun getByMbid(mbid: String): IdentifyCacheEntity? =
            rows.values.filter { it.mbid == mbid && mbid.isNotEmpty() }
                .maxByOrNull { it.updatedAt }

        override suspend fun clear() {
            rows.clear()
        }

        override suspend fun deleteOlderThan(cutoff: Long) {
            rows.values.removeAll { it.updatedAt < cutoff }
        }
    }
}
