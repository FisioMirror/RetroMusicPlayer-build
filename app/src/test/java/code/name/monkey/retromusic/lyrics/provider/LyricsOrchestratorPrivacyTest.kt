package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

@RunWith(RobolectricTestRunner::class)
class LyricsOrchestratorPrivacyTest {

    @Test
    fun orquestadorBloqueaRutaDelBaulAunquePierdaElTipo() {
        val context = RuntimeEnvironment.getApplication()
        val called = AtomicBoolean(false)
        val orchestrator = orchestrator(context, called)
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        val result = runBlocking { orchestrator.fetchLyrics(song(path), "A", "B", null, null) }

        assertNull(result)
        assertFalse(called.get())
    }

    @Test
    fun orquestadorPermiteRutaPublica() {
        val context = RuntimeEnvironment.getApplication()
        val called = AtomicBoolean(false)
        val orchestrator = orchestrator(context, called)
        val path = File(context.filesDir, "public.mp3").absolutePath

        val result = runBlocking { orchestrator.fetchLyrics(song(path), "A", "B", null, null) }

        assertEquals("Letra", result?.first)
        assertTrue(called.get())
    }

    private fun orchestrator(context: android.content.Context, called: AtomicBoolean) =
        LyricsOrchestrator(
            primary = provider(called),
            fallback = provider(called),
            remoteEnabled = true,
            neteaseFallback = true,
            networkEnabled = true,
            context = context
        )

    private fun provider(called: AtomicBoolean) = object : LyricsProvider {
        override suspend fun fetch(
            song: Song,
            artistName: String,
            trackName: String,
            albumName: String?,
            durationSec: Int?
        ): LyricsResult {
            called.set(true)
            return LyricsResult("Letra", null, LyricsSource.LRCLIB)
        }
    }

    private fun song(path: String) = Song(
        id = 1,
        title = "Title",
        trackNumber = 1,
        year = 2024,
        duration = 1000,
        data = path,
        dateModified = 1,
        albumId = 1,
        albumName = "Album",
        artistId = 1,
        artistName = "Artist",
        composer = "",
        albumArtist = ""
    )
}
