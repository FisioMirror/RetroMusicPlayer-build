/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.app.Application
import android.content.Context
import code.name.monkey.retromusic.db.PlayEventEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class LearnedTasteStoreTest {

    private lateinit var context: Context
    private lateinit var store: LearnedTasteStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(LearnedTasteStore.PREFS, Context.MODE_PRIVATE)
            .edit().clear().commit()
        store = LearnedTasteStore(context)
    }

    private fun event(
        artist: String = "Daft Punk",
        genre: String = "",
        completed: Boolean = false,
        skipped: Boolean = false,
        msPlayed: Long = 0L,
        inVault: Boolean = false
    ) = PlayEventEntity(
        songId = 1L,
        title = "One More Time",
        artist = artist,
        genre = genre,
        album = "Discovery",
        startedAt = 1_000L,
        endedAt = 2_000L,
        msPlayed = msPlayed,
        durationMs = 200_000L,
        completed = completed,
        skipped = skipped,
        inVault = inVault
    )

    @Test
    fun completarPersisteElPesoEnLasMismasPreferenciasQueUsaLaSesionDj() = runBlocking {
        store.onPlaybackClosed(event(completed = true, msPlayed = 200_000L), repeated = false)

        val stored = LearnedTasteStore(context).load()
        assertEquals(0.05f, stored["daft punk"]!!.weight, 0.0001f)
        val raw = context.getSharedPreferences(LearnedTasteStore.PREFS, Context.MODE_PRIVATE)
            .getString(LearnedTasteStore.KEY_WEIGHTS, null)
        assertTrue(raw.orEmpty().contains("daft punk"))
    }

    @Test
    fun aprendizajePersisteTambienElPesoDelGenero() = runBlocking {
        store.onPlaybackClosed(
            event(genre = "Electronic", completed = true, msPlayed = 200_000L),
            repeated = false
        )

        val stored = LearnedTasteStore(context).load()
        assertEquals(0.05f, stored[LearnedTasteWeights.genreKey("Electronic")]!!.weight, 0.0001f)
    }

    @Test
    fun repetirSumaBonusSobreLoYaAprendido() = runBlocking {
        store.onPlaybackClosed(event(completed = true, msPlayed = 200_000L), repeated = false)
        store.onPlaybackClosed(
            event(completed = false, skipped = true, msPlayed = 5_000L),
            repeated = true
        )

        assertEquals(0.13f, store.load()["daft punk"]!!.weight, 0.0001f)
    }

    @Test
    fun saltosTempranosSucesivosBajanElPeso() = runBlocking {
        repeat(3) {
            store.onPlaybackClosed(
                event(skipped = true, msPlayed = 10_000L),
                repeated = false
            )
        }

        assertEquals(-0.24f, store.load()["daft punk"]!!.weight, 0.0001f)
    }

    @Test
    fun elBaulNuncaSeAprende() = runBlocking {
        store.onPlaybackClosed(
            event(completed = true, msPlayed = 200_000L, inVault = true),
            repeated = false
        )

        assertTrue(store.load().isEmpty())
    }

    @Test
    fun elAprendizajeNoPisaPesosManuales() = runBlocking {
        store.save(LearnedTasteWeights.adjust(emptyMap(), "Manual", "Manual", 0.4f, nowMs = 1L))

        store.onPlaybackClosed(event(artist = "Otra Artista", completed = true, msPlayed = 200_000L), repeated = false)

        val stored = store.load()
        assertEquals(0.4f, stored["manual"]!!.weight, 0.0001f)
        assertEquals(0.05f, stored["otra artista"]!!.weight, 0.0001f)
    }

    @Test
    fun resetBorraTodosLosPesos() = runBlocking {
        store.onPlaybackClosed(event(completed = true, msPlayed = 200_000L), repeated = false)
        store.reset()

        assertTrue(store.load().isEmpty())
    }

    @Test
    fun jsonCorruptoNoRompeLaCarga() {
        context.getSharedPreferences(LearnedTasteStore.PREFS, Context.MODE_PRIVATE)
            .edit().putString(LearnedTasteStore.KEY_WEIGHTS, "{no-es-json").commit()

        assertTrue(LearnedTasteStore(context).load().isEmpty())
    }
}
