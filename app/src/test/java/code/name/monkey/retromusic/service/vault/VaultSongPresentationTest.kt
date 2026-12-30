package code.name.monkey.retromusic.service.vault

import android.app.Application
import android.content.Context
import android.os.Parcel
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.toMediaSessionQueue
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.LibraryHealthAnalyzer
import code.name.monkey.retromusic.service.djia.updateSong
import code.name.monkey.retromusic.util.LyricUtil
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlinx.coroutines.runBlocking
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class VaultSongPresentationTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        ScrobbleKeyProvider(context).clear()
    }

    @Test
    fun vaultSongSurvivesParcelRoundTripWithoutLosingVaultType() {
        val song = vaultSong()
        val parcel = Parcel.obtain()
        try {
            song.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)

            val restored = VaultSong.CREATOR.createFromParcel(parcel)

            assertTrue(restored is VaultSong)
            assertEquals(song, restored)
            assertEquals(song.vaultItemId, restored.vaultItemId)
            assertEquals(song.id, restored.id)
            assertEquals(song.blobPath, restored.blobPath)
            assertEquals(song.title, restored.title)
            assertEquals(song.artistName, restored.artistName)
            assertTrue(restored.isVaultContent())
        } finally {
            parcel.recycle()
        }
    }

    @Test
    fun vaultSongUsesGenericPresentationWithoutOptIn() {
        val song = vaultSong()
        val presented = song.forExternalPresentation(context)

        assertNotEquals("Secret title", presented.title)
        assertNotEquals("Secret artist", presented.artistName)
        assertEquals("", presented.data)
        assertEquals(-1L, presented.albumId)
    }

    @Test
    fun syntheticVaultIdIsProtectedEvenWhenParcelableTypeIsLost() {
        val song = Song(
            id = VaultSong.syntheticIdFor(7),
            title = "Secret title",
            trackNumber = 1,
            year = 2024,
            duration = 1000,
            data = "/private/blob",
            dateModified = 1,
            albumId = 9,
            albumName = "Secret album",
            artistId = 2,
            artistName = "Secret artist",
            composer = "",
            albumArtist = ""
        )

        val presented = song.forExternalPresentation(context)
        assertNotEquals("Secret title", presented.title)
        assertEquals("", presented.data)
    }

    @Test
    fun publicSongKeepsItsPresentation() {
        val song = Song(
            id = 1,
            title = "Public title",
            trackNumber = 1,
            year = 2024,
            duration = 1000,
            data = "/public/song.mp3",
            dateModified = 1,
            albumId = 9,
            albumName = "Public album",
            artistId = 2,
            artistName = "Public artist",
            composer = "",
            albumArtist = ""
        )
        assertSame(song, song.forExternalPresentation(context))
    }

    @Test
    fun assistantContextNeverCopiesVaultMetadata() {
        DjAssistantContextStore.reset()
        DjAssistantContextStore.update { it.copy(vaultUnlocked = true) }
        DjAssistantContextStore.updateSong(
            vaultSong(),
            privateTitle = "Título privado",
            privateSubtitle = "Contenido privado"
        )

        val track = DjAssistantContextStore.snapshot().currentTrack!!
        assertNotEquals("Secret title", track.title)
        assertNotEquals("Secret artist", track.artist)
        assertTrue(track.isVault)
    }

    @Test
    fun lyricUtilitiesSkipVaultContent() {
        val song = vaultSong()

        assertEquals(null, LyricUtil.getSyncedLyricsFile(song))
        assertEquals(null, LyricUtil.getEmbeddedSyncedLyrics(song))
    }

    @Test
    fun pathBasedVaultDetectionProtectsPlainSong() {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        assertTrue(plainSong(path).isVaultContent(context))
    }

    @Test
    fun pathBasedVaultSongIsSanitizedForExternalPresentation() {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        val presented = plainSong(path).forExternalPresentation(context)

        assertNotEquals("Title", presented.title)
        assertEquals("", presented.data)
        assertEquals(-1L, presented.albumId)
    }

    @Test
    fun pathBasedVaultSongIsGenericInMediaSessionQueue() {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        val queue = arrayListOf(plainSong(path)).toMediaSessionQueue(
            context = context,
            privateTrackTitle = "Privado",
            privateTrackSubtitle = "Oculto"
        )

        assertEquals("Privado", queue.single().description.title)
        assertEquals("Oculto", queue.single().description.subtitle)
        assertEquals(null, queue.single().description.iconUri)
    }

    @Test
    fun pathBasedVaultSongUsesDefaultArtwork() {
        val path = File(context.filesDir, "vault/private.mp3").absolutePath

        assertEquals(
            R.drawable.default_audio_art,
            RetroGlideExtension.getSongModel(plainSong(path), context)
        )
    }

    @Test
    fun pathBasedVaultDetectionAllowsPublicSong() {
        val path = File(context.filesDir, "public.mp3").absolutePath

        assertFalse(plainSong(path).isVaultContent(context))
    }

    @Test
    fun healthAnalyzerSkipsVaultSongs() = runBlocking {
        val report = LibraryHealthAnalyzer.analyzeLibrary(context, listOf(vaultSong()))

        assertEquals(0, report.totalSongs)
        assertTrue(report.issues.isEmpty())
    }

    private fun plainSong(path: String) = Song(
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

    private fun vaultSong() = VaultSong(
        vaultItemId = 7,
        id = VaultSong.syntheticIdFor(7),
        title = "Secret title",
        blobPath = "/private/blob",
        duration = 1000,
        dateModified = 1,
        albumName = "Secret album",
        artistName = "Secret artist"
    )
}
