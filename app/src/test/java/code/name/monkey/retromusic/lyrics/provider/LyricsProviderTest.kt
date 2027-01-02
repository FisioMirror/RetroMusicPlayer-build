package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.network.LrclibTrack
import code.name.monkey.retromusic.service.vault.VaultSong
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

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

    /** Respuesta de búsqueda de NetEase con un candidato que coincide con título "B" y artista "A". */
    private fun searchResponse(songId: Long = 123L): NetEaseSearchResponse =
        NetEaseSearchResponse(
            result = NetEaseSearchResult(
                songs = listOf(
                    NetEaseSong(
                        id = songId,
                        name = "B",
                        artists = listOf(NetEaseArtist(name = "A"))
                    )
                )
            )
        )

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

            override suspend fun searchSong(
                query: String,
                type: String,
                limit: String,
                offset: String,
                total: String
            ): NetEaseSearchResponse = searchResponse(123L)
        }
        val provider = NetEaseLyricsProvider(service)
        val result = runBlocking { provider.fetch(song(id = 123L), "A", "B", null, null) }

        assertEquals("fuente NETEASE", LyricsSource.NETEASE, result.source)
        // B5 (fix 28-dic): lrc = original sincronizada, tlyric = traducción (antes estaban cruzadas).
        assertEquals("plain sin marcas", "Letra original", result.plain)
        assertEquals("synced original", "[00:00.000]Letra original", result.synced)
        assertEquals("traducción aparte", "[00:00.000]Letra traducida", result.translation)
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

            override suspend fun searchSong(
                query: String,
                type: String,
                limit: String,
                offset: String,
                total: String
            ): NetEaseSearchResponse = searchResponse(999L)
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

            override suspend fun searchSong(
                query: String,
                type: String,
                limit: String,
                offset: String,
                total: String
            ): NetEaseSearchResponse = searchResponse(55L)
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

    // ---------- LyricsOrchestrator (fallback LRCLIB → NetEase) ----------

    @Test
    fun orquestador_lrclibEncuentra_noLlamaANetease() {
        val neteaseCalled = AtomicBoolean(false)
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult("Letra LRCLIB", "[00:00.000]Letra LRCLIB", LyricsSource.LRCLIB)
        }
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult {
                neteaseCalled.set(true)
                return LyricsResult(null, null, LyricsSource.NONE)
            }
        }
        val orch = LyricsOrchestrator(primary = primary, fallback = fallback, remoteEnabled = true, neteaseFallback = true)

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertEquals("Letra LRCLIB", result?.first)
        assertFalse("NetEase no debería llamarse si LRCLIB ya encontró", neteaseCalled.get())
    }

    @Test
    fun orquestador_remotoDesactivado_devuelveNull() {
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult("Letra", null, LyricsSource.LRCLIB)
        }
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult(null, null, LyricsSource.NONE)
        }
        val orch = LyricsOrchestrator(primary = primary, fallback = fallback, remoteEnabled = false, neteaseFallback = true)

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertNull("con letras remotas desactivadas no debe buscar", result)
    }

    @Test
    fun orquestador_redMetadatosDesactivada_noLlamaProveedores() {
        val providerCalled = AtomicBoolean(false)
        val provider = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult {
                providerCalled.set(true)
                return LyricsResult("Letra", null, LyricsSource.LRCLIB)
            }
        }
        val orch = LyricsOrchestrator(
            primary = provider,
            fallback = provider,
            remoteEnabled = true,
            neteaseFallback = true,
            networkEnabled = false
        )

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertNull(result)
        assertFalse(providerCalled.get())
    }

    @Test
    fun orquestador_lrclibFalla_neteaseFallbackApagado_devuelveNull() {
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult(null, null, LyricsSource.NONE)
        }
        val fallbackCalled = AtomicBoolean(false)
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult {
                fallbackCalled.set(true)
                return LyricsResult("Letra NetEase", null, LyricsSource.NETEASE)
            }
        }
        val orch = LyricsOrchestrator(primary = primary, fallback = fallback, remoteEnabled = true, neteaseFallback = false)

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertNull("con fallback NetEase apagado no debe buscar", result)
        assertFalse(fallbackCalled.get())
    }

    @Test
    fun orquestador_lrclibFalla_neteaseFallbackEncendido_devuelveNetease() {
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult(null, null, LyricsSource.NONE)
        }
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult("Letra NetEase", "[00:00.000]Letra NetEase", LyricsSource.NETEASE)
        }
        val orch = LyricsOrchestrator(primary = primary, fallback = fallback, remoteEnabled = true, neteaseFallback = true)

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertNotNull("debe devolver letra de NetEase", result)
        assertEquals("Letra NetEase", result!!.first)
        assertFalse("NetEase no entrega word-sync a nivel de palabra", result!!.second == true)
    }

    @Test
    fun orquestador_baulNoLlamaAProveedores() {
        val primaryCalled = AtomicBoolean(false)
        val fallbackCalled = AtomicBoolean(false)
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult {
                primaryCalled.set(true)
                return LyricsResult("Letra", null, LyricsSource.LRCLIB)
            }
        }
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult {
                fallbackCalled.set(true)
                return LyricsResult(null, null, LyricsSource.NONE)
            }
        }
        val orch = LyricsOrchestrator(
            primary = primary,
            fallback = fallback,
            remoteEnabled = true,
            neteaseFallback = true
        )
        val vaultSong = song(id = VaultSong.syntheticIdFor(1))

        val result = runBlocking {
            orch.fetchLyrics(vaultSong, "A", "B", null, null)
        }

        assertNull(result)
        assertFalse(primaryCalled.get())
        assertFalse(fallbackCalled.get())
    }

    @Test
    fun orquestador_ambosFallan_devuelveNull() {
        val primary = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult(null, null, LyricsSource.NONE)
        }
        val fallback = object : LyricsProvider {
            override suspend fun fetch(
                song: Song, artistName: String, trackName: String,
                albumName: String?, durationSec: Int?
            ): LyricsResult = LyricsResult(null, null, LyricsSource.NONE)
        }
        val orch = LyricsOrchestrator(primary = primary, fallback = fallback, remoteEnabled = true, neteaseFallback = true)

        val result = runBlocking { orch.fetchLyrics(song(), "A", "B", null, null) }

        assertNull(result)
    }
}
