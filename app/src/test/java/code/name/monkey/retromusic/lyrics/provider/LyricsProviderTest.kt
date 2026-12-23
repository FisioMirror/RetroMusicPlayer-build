package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.network.LrclibTrack
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * B5 — Pruebas puras de los proveedores de letras (LyricsProvider).
 *
 * Sin red: se inyectan servicios mockeados. Ejecuta en JVM con JUnit 4.
 */
class LyricsProviderTest {

    private fun song(
        id: Long = 1L,
        title: String = "Test Song",
        artistName: String = "Test Artist",
        albumName: String? = "Test Album",
        duration: Long = 200_000
    ): Song =
        Song(
            id = id,
            title = title,
            trackNumber = 1,
            year = 2000,
            duration = duration,
            data = "/path/song.mp3",
            dateModified = 0L,
            albumId = 1L,
            albumName = albumName ?: "",
            artistId = 1L,
            artistName = artistName,
            composer = null,
            albumArtist = null
        )

    // ---------- LrclibLyricsProvider ----------

    @Test
    fun lrclib_conLetra_devuelvePlainYSynced() {
        val service = object : LrclibService {
            override suspend fun get(
                artistName: String,
                trackName: String,
                albumName: String?,
                duration: Int?,
                userAgent: String,
                appId: String?
            ): LrclibTrack =
                LrclibTrack(
                    plainLyrics = "Letra de prueba",
                    syncedLyrics = "[00:00.000]Letra de prueba"
                )

            override suspend fun search(
                query: String,
                userAgent: String,
                appId: String?
            ): List<LrclibTrack> = emptyList()
        }
        val provider = LrclibLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(), "Test Artist", "Test Song", "Test Album", 200) }

        assertEquals("fuente LRCLIB", LyricsSource.LRCLIB, result.source)
        assertEquals("letra plain", "Letra de prueba", result.plain)
        assertEquals("letra synced", "[00:00.000]Letra de prueba", result.synced)
    }

    @Test
    fun lrclib_sinLetra_devuelveNone() {
        val service = object : LrclibService {
            override suspend fun get(
                artistName: String,
                trackName: String,
                albumName: String?,
                duration: Int?,
                userAgent: String,
                appId: String?
            ): LrclibTrack = LrclibTrack()

            override suspend fun search(
                query: String,
                userAgent: String,
                appId: String?
            ): List<LrclibTrack> = emptyList()
        }
        val provider = LrclibLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(), "Test Artist", "Test Song", null, null) }

        assertEquals("fuente NONE", LyricsSource.NONE, result.source)
        assertNull("plain nulo", result.plain)
        assertNull("synced nulo", result.synced)
    }

    @Test
    fun lrclib_soloPlain_devuelvePlain() {
        val service = object : LrclibService {
            override suspend fun get(
                artistName: String,
                trackName: String,
                albumName: String?,
                duration: Int?,
                userAgent: String,
                appId: String?
            ): LrclibTrack = LrclibTrack(plainLyrics = "Solo letra plana")

            override suspend fun search(
                query: String,
                userAgent: String,
                appId: String?
            ): List<LrclibTrack> = emptyList()
        }
        val provider = LrclibLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(), "A", "B", null, null) }

        assertEquals("fuente LRCLIB", LyricsSource.LRCLIB, result.source)
        assertEquals("plain", "Solo letra plana", result.plain)
        assertNull("synced nulo", result.synced)
    }

    // ---------- NetEaseLyricsProvider ----------

    @Test
    fun netease_conLetra_devuelvePlainYSynced() {
        val service = object : NetEaseLyricsService {
            override suspend fun getLyric(
                songId: String,
                lv: String,
                tv: String,
                kv: String
            ): NetEaseLyricResponse =
                NetEaseLyricResponse(
                    code = 200,
                    lrc = NetEaseLrc(lyric = "[00:00.000]Letra original"),
                    tlyric = NetEaseLrc(lyric = "[00:00.000]Letra traducida")
                )
        }
        val provider = NetEaseLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(id = 123L), "A", "B", null, null) }

        assertEquals("fuente NETEASE", LyricsSource.NETEASE, result.source)
        assertEquals("plain original", "[00:00.000]Letra original", result.plain)
        assertEquals("synced traducida", "[00:00.000]Letra traducida", result.synced)
    }

    @Test
    fun netease_codigoError_devuelveNone() {
        val service = object : NetEaseLyricsService {
            override suspend fun getLyric(
                songId: String,
                lv: String,
                tv: String,
                kv: String
            ): NetEaseLyricResponse = NetEaseLyricResponse(code = 404)
        }
        val provider = NetEaseLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(id = 999L), "A", "B", null, null) }

        assertEquals("fuente NONE por error", LyricsSource.NONE, result.source)
        assertNull("plain nulo", result.plain)
        assertNull("synced nulo", result.synced)
    }

    @Test
    fun netease_soloLetraOriginal_devuelvePlain() {
        val service = object : NetEaseLyricsService {
            override suspend fun getLyric(
                songId: String,
                lv: String,
                tv: String,
                kv: String
            ): NetEaseLyricResponse =
                NetEaseLyricResponse(code = 200, lrc = NetEaseLrc(lyric = "Solo original"))
        }
        val provider = NetEaseLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(id = 55L), "A", "B", null, null) }

        assertEquals("fuente NETEASE", LyricsSource.NETEASE, result.source)
        assertEquals("plain", "Solo original", result.plain)
        assertNull("synced nulo (no hay traducción)", result.synced)
    }

    // ---------- LyricsResult y LyricsSource ----------

    @Test
    fun lyricsResult_none_esNulo() {
        val result = LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        assertNull(result.plain)
        assertNull(result.synced)
        assertEquals(LyricsSource.NONE, result.source)
    }

    @Test
    fun lyricsSource_tieneTresValores() {
        assertTrue(LyricsSource.values().isNotEmpty())
        assertEquals(3, LyricsSource.values().size)
    }
}
