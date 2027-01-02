package code.name.monkey.retromusic.service.tagflow

import android.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.jaudiotagger.tag.FieldKey

@RunWith(RobolectricTestRunner::class)
class TagSnapshotTest {

    private lateinit var store: TagSnapshotStore

    @Before
    fun setUp() {
        store = TagSnapshotStore(RuntimeEnvironment.getApplication())
        runBlocking { store.clear() }
    }

    @After
    fun tearDown() {
        runBlocking { store.clear() }
    }

    @Test
    fun snapshotPersisteEntreInstanciasYConservaAusencia() = runBlocking {
        val snapshot = snapshot(path = "/storage/emulated/0/Music/uno.mp3")

        assertTrue(store.save(listOf(snapshot)))
        val restored = TagSnapshotStore(RuntimeEnvironment.getApplication()).latest().single()

        assertEquals(snapshot, restored)
        assertEquals("", restored.standardValues().getValue(FieldKey.TITLE))
        assertEquals("", restored.replayGainValues().getValue("REPLAYGAIN_TRACK_GAIN"))
        assertEquals("", restored.extraValues().getValue("COPYRIGHT"))
    }

    @Test
    fun snapshotConservaPortadasBinariasYMimeType() = runBlocking {
        val bytes = byteArrayOf(1, 2, 3, 4)
        val original = snapshot().copy(
            artworkCaptured = true,
            artwork = listOf(
                TagArtworkSnapshot(
                    mimeType = "image/png",
                    data = Base64.encodeToString(bytes, Base64.NO_WRAP)
                )
            )
        )

        assertTrue(store.save(listOf(original)))
        val restored = TagSnapshotStore(RuntimeEnvironment.getApplication()).latest().single()

        assertEquals(listOf(bytes.toList()), restored.artworkBytes()?.map { it.toList() })
        assertEquals(listOf("image/png"), restored.artworkMimeTypes())
    }

    @Test
    fun snapshotDelBaulNoSePersiste() = runBlocking {
        val snapshot = snapshot(path = "/storage/emulated/0/vault/privado.mp3")

        assertTrue(store.save(listOf(snapshot)))
        assertTrue(store.latest().isEmpty())
    }

    @Test
    fun snapshotConservaReplayGainYCopyrightDelLote() = runBlocking {
        val original = snapshot().copy(
            replayGainFields = listOf(
                TagFieldSnapshot("REPLAYGAIN_TRACK_GAIN", "-7.25 dB", true),
                TagFieldSnapshot("REPLAYGAIN_ALBUM_PEAK", "", false)
            ),
            extraFields = listOf(TagFieldSnapshot("COPYRIGHT", "Autor", true))
        )

        assertTrue(store.save(listOf(original)))
        val restored = TagSnapshotStore(RuntimeEnvironment.getApplication()).latest().single()

        assertEquals("-7.25 dB", restored.replayGainValues().getValue("REPLAYGAIN_TRACK_GAIN"))
        assertEquals("", restored.replayGainValues().getValue("REPLAYGAIN_ALBUM_PEAK"))
        assertEquals("Autor", restored.extraValues().getValue("COPYRIGHT"))
    }

    @Test
    fun clearEliminaElUndoPersistente() = runBlocking {
        store.save(listOf(snapshot()))
        assertEquals(1, store.count())

        assertTrue(store.clear())
        assertEquals(0, store.count())
    }

    private fun snapshot(path: String = "/storage/emulated/0/Music/uno.mp3") = TagSnapshot(
        path = path,
        fields = listOf(
            TagFieldSnapshot(FieldKey.TITLE.name, value = "", present = false),
            TagFieldSnapshot(FieldKey.ARTIST.name, value = "Artista", present = true)
        ),
        replayGainFields = listOf(
            TagFieldSnapshot("REPLAYGAIN_TRACK_GAIN", value = "", present = false)
        ),
        extraFields = listOf(
            TagFieldSnapshot("COPYRIGHT", value = "", present = false)
        ),
        createdAt = 123L
    )
}
