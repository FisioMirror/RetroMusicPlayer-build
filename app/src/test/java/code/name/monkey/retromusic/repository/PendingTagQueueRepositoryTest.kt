package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.service.vault.VaultSong
import com.google.gson.Gson
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PendingTagQueueRepositoryTest {

    private lateinit var repository: PendingTagQueueRepository

    @Before
    fun setUp() {
        repository = PendingTagQueueRepository(RuntimeEnvironment.getApplication())
        runBlocking { repository.clear() }
    }

    @After
    fun tearDown() = runBlocking {
        repository.clear()
    }

    @Test
    fun enqueueDeduplicaYPersiste() = runBlocking {
        val item = item(songId = 1L)

        assertTrue(repository.enqueue(item))
        assertFalse(repository.enqueue(item.copy(lastError = "sin coincidencia")))

        assertEquals(1, repository.count())
        assertEquals(
            listOf(item.copy(lastError = "sin coincidencia")),
            repository.snapshot()
        )

        val secondInstance = PendingTagQueueRepository(RuntimeEnvironment.getApplication())
        assertEquals(1, secondInstance.count())
    }

    @Test
    fun removeEliminaSoloLaCancionIndicada() = runBlocking {
        repository.enqueue(item(songId = 1L))
        repository.enqueue(item(songId = 2L))

        assertTrue(repository.remove(1L))
        assertFalse(repository.remove(1L))

        assertEquals(1, repository.count())
        assertEquals(listOf(2L), repository.snapshot().map { it.songId })
    }

    @Test
    fun clearVacíaLaCola() = runBlocking {
        repository.enqueue(item(songId = 1L))
        repository.enqueue(item(songId = 2L))

        repository.clear()

        assertEquals(0, repository.count())
        assertTrue(repository.snapshot().isEmpty())
    }

    @Test
    fun enqueueRechazaBaulPorPathYIdSintetico() = runBlocking {
        val public = item(1L)
        val vaultByPath = item(2L).copy(
            path = File(RuntimeEnvironment.getApplication().filesDir, "vault/private.vault").absolutePath,
            title = "Privada"
        )
        val vaultById = item(VaultSong.syntheticIdFor(7)).copy(title = "También privada")

        assertTrue(repository.enqueue(public))
        assertFalse(repository.enqueue(vaultByPath))
        assertFalse(repository.enqueue(vaultById))
        assertEquals(listOf(public.songId), repository.snapshot().map { it.songId })
    }

    @Test
    fun cargaPurgaEntradasPrivadasPersistidas() = runBlocking {
        val public = item(1L)
        val vault = item(2L).copy(
            path = File(RuntimeEnvironment.getApplication().filesDir, "vault/private.vault").absolutePath,
            title = "Privada"
        )
        val queueFile = File(RuntimeEnvironment.getApplication().filesDir, "pending_tags.json")
        queueFile.writeText(Gson().toJson(listOf(public, vault)))

        val snapshot = PendingTagQueueRepository(RuntimeEnvironment.getApplication()).snapshot()

        assertEquals(listOf(public.songId), snapshot.map { it.songId })
        assertFalse(queueFile.readText().contains("Privada"))
    }

    @Test
    fun recordFailurePersisteBackoffYNoSeReiniciaAlReencolar() = runBlocking {
        val now = 1_700_000_100_000L
        repository.enqueue(item(songId = 1L))

        val failed = repository.recordFailure(1L, "sin coincidencia", now)

        assertEquals(1, failed?.attemptCount)
        assertEquals(now + 60_000L, failed?.nextAttemptAt)
        repository.enqueue(item(songId = 1L).copy(lastError = "otro error"))
        val persisted = PendingTagQueueRepository(RuntimeEnvironment.getApplication())
            .snapshot()
            .single()
        assertEquals(1, persisted.attemptCount)
        assertEquals(now + 60_000L, persisted.nextAttemptAt)
        assertEquals("otro error", persisted.lastError)
        assertEquals(emptyList<Long>(), repository.dueSnapshot(now + 59_999L).map { it.songId })
        assertEquals(listOf(1L), repository.dueSnapshot(now + 60_000L).map { it.songId })
    }

    @Test
    fun candidatoAutomaticoEsperaRevisionYNoEntraEnDueSnapshot() = runBlocking {
        repository.enqueue(item(songId = 1L))
        val candidate = PendingTagReviewCandidate(
            title = "Candidato",
            artist = "Artista",
            score = 92f,
            source = "Deezer"
        )

        val marked = repository.markReviewReady(1L, candidate)

        assertTrue(marked?.awaitingReview == true)
        assertEquals(candidate, marked?.reviewCandidate)
        assertEquals(Long.MAX_VALUE, marked?.nextAttemptAt)
        assertTrue(repository.dueSnapshot().isEmpty())
        assertEquals(1, repository.snapshot().size)

        assertTrue(repository.resetBackoff(1L))
        val reset = repository.snapshot().single()
        assertFalse(reset.awaitingReview)
        assertEquals(null, reset.reviewCandidate)
        assertEquals(0L, reset.nextAttemptAt)
    }

    @Test
    fun resetBackoffPermiteReintentarYConservaIntentos() = runBlocking {
        val now = 1_700_000_100_000L
        repository.enqueue(item(songId = 1L))
        repository.recordFailure(1L, "fallo", now)

        assertTrue(repository.resetBackoff(1L))

        val reset = repository.snapshot().single()
        assertEquals(1, reset.attemptCount)
        assertEquals(0L, reset.nextAttemptAt)
        assertEquals(listOf(1L), repository.dueSnapshot(now).map { it.songId })
    }

    private fun item(songId: Long) = PendingTagItem(
        songId = songId,
        path = "/music/$songId.mp3",
        title = "Canción $songId",
        artist = "Artista",
        album = "Álbum",
        queuedAt = 1_700_000_000_000L + songId
    )
}
