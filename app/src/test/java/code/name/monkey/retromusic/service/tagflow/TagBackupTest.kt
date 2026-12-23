package code.name.monkey.retromusic.service.tagflow

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagBackupTest {

    private val cancion = TagBackupSong(
        path = "/storage/emulated/0/Music/cancion.mp3",
        title = "Título",
        artist = "Artista",
        album = "Álbum",
        albumArtist = "Álbum Artista",
        composer = "Compositor",
        year = 2021,
        genre = "Rock",
        trackNumber = 5
    )

    private val backup = TagBackup(
        app = TAG_BACKUP_APP,
        schema = TAG_BACKUP_SCHEMA,
        includesVault = false,
        exportedAt = 1_766_400_000_000L,
        count = 1,
        songs = listOf(cancion)
    )

    // ---------- encode / decode ida y vuelta ----------

    @Test
    fun roundTripConservaTodosLosCampos() {
        val json = encode(backup)
        val resultado = decode(json)

        assertTrue("debe decodificar con éxito", resultado is TagBackupDecodeResult.Success)
        val b = (resultado as TagBackupDecodeResult.Success).backup

        assertEquals(TAG_BACKUP_APP, b.app)
        assertEquals(TAG_BACKUP_SCHEMA, b.schema)
        assertFalse(b.includesVault)
        assertEquals(1_766_400_000_000L, b.exportedAt)
        assertEquals(1, b.count)
        assertEquals(1, b.songs.size)

        val s = b.songs.first()
        assertEquals("/storage/emulated/0/Music/cancion.mp3", s.path)
        assertEquals("Título", s.title)
        assertEquals("Artista", s.artist)
        assertEquals("Álbum", s.album)
        assertEquals("Álbum Artista", s.albumArtist)
        assertEquals("Compositor", s.composer)
        assertEquals(2021, s.year)
        assertEquals("Rock", s.genre)
        assertEquals(5, s.trackNumber)
    }

    @Test
    fun encodeSiempreTieneIncludesVaultFalse() {
        val json = encode(backup)
        assertTrue(json.contains("\"includesVault\": false"))
        assertFalse(json.contains("\"includesVault\": true"))
    }

    @Test
    fun encodeDeterministaMismoInputMismoString() {
        val json1 = encode(backup)
        val json2 = encode(backup)
        assertEquals(json1, json2)
    }

    @Test
    fun countCorrecto() {
        val backupMuchas = TagBackup(
            app = TAG_BACKUP_APP,
            schema = TAG_BACKUP_SCHEMA,
            includesVault = false,
            exportedAt = 0,
            count = 3,
            songs = listOf(cancion, cancion.copy(path = "/a/b.mp3"), cancion.copy(path = "/a/c.mp3"))
        )
        val json = encode(backupMuchas)
        val resultado = decode(json)
        assertTrue(resultado is TagBackupDecodeResult.Success)
        assertEquals(3, (resultado as TagBackupDecodeResult.Success).backup.count)
        assertEquals(3, (resultado as TagBackupDecodeResult.Success).backup.songs.size)
    }

    // ---------- decode rechazos ----------

    @Test
    fun decodeRechazaTextoNoJson() {
        // El texto vacío/blank es EMPTY (ver decodeVacioEsEmpty), no NOT_JSON.
        assertRazon(TagBackupInvalidReason.NOT_JSON, "hola mundo")
        assertRazon(TagBackupInvalidReason.NOT_JSON, "{")
        assertRazon(TagBackupInvalidReason.NOT_JSON, "[1, 2, 3]")
    }

    @Test
    fun decodeRechazaAppDistinta() {
        assertRazon(
            TagBackupInvalidReason.WRONG_APP,
            """{"app":"Otra App","schema":1,"includesVault":false,"songs":[]}"""
        )
    }

    @Test
    fun decodeRechazaSchemaFuturo() {
        assertRazon(
            TagBackupInvalidReason.UNSUPPORTED_SCHEMA,
            """{"app":"RetroMusicPlayer","schema":2,"includesVault":false,"songs":[]}"""
        )
    }

    @Test
    fun decodeRechazaSchemaCero() {
        assertRazon(
            TagBackupInvalidReason.UNSUPPORTED_SCHEMA,
            """{"app":"RetroMusicPlayer","schema":0,"includesVault":false,"songs":[]}"""
        )
    }

    @Test
    fun decodeRechazaIncludesVaultTrue() {
        assertRazon(
            TagBackupInvalidReason.VAULT_FORBIDDEN,
            """{"app":"RetroMusicPlayer","schema":1,"includesVault":true,"songs":[]}"""
        )
    }

    @Test
    fun decodeVacioEsEmpty() {
        assertRazon(TagBackupInvalidReason.EMPTY, "")
        assertRazon(TagBackupInvalidReason.EMPTY, "   ")
    }

    // ---------- sanitizeSong ----------

    @Test
    fun sanitizeSongRutaRelativaEsNulo() {
        val invalida = cancion.copy(path = "Music/cancion.mp3")
        assertNull(sanitizeSong(invalida))
    }

    @Test
    fun sanitizeSongRutaConPuntosPuntosEsNulo() {
        val invalida = cancion.copy(path = "/storage/emulated/0/../vault/cancion.mp3")
        assertNull(sanitizeSong(invalida))
    }

    @Test
    fun sanitizeSongConCaracteresDeControlEsNulo() {
        val invalida = cancion.copy(path = "/storage/emulated/0/Music/can\u0001cion.mp3")
        assertNull(sanitizeSong(invalida))
    }

    @Test
    fun sanitizeSongRutaAbsolutaValidaPasa() {
        val valida = cancion.copy(path = "/storage/emulated/0/Music/cancion.mp3")
        assertNotNull(sanitizeSong(valida))
    }

    @Test
    fun sanitizeSongTrimEAñosNegativosACero() {
        val sucia = cancion.copy(
            path = "  /storage/emulated/0/Music/cancion.mp3  ",
            title = "  Título  ",
            artist = "  Artista  ",
            year = -5,
            trackNumber = -3
        )
        val sana = sanitizeSong(sucia) ?: error("esperaba canción válida")
        assertEquals("/storage/emulated/0/Music/cancion.mp3", sana.path)
        assertEquals("Título", sana.title)
        assertEquals("Artista", sana.artist)
        assertEquals(0, sana.year)
        assertEquals(0, sana.trackNumber)
    }

    // ---------- unicode y tolerancia ----------

    @Test
    fun unicodeEnTitulosYGenero() {
        val unicode = cancion.copy(title = "Canción en español 🎵", artist = "Artista 日本", genre = "Rock/Progressivo")
        val json = encode(TagBackup(
            app = TAG_BACKUP_APP,
            schema = TAG_BACKUP_SCHEMA,
            includesVault = false,
            exportedAt = 0,
            count = 1,
            songs = listOf(unicode)
        ))
        val resultado = decode(json)
        assertTrue(resultado is TagBackupDecodeResult.Success)
        val s = (resultado as TagBackupDecodeResult.Success).backup.songs.first()
        assertEquals("Canción en español 🎵", s.title)
        assertEquals("Artista 日本", s.artist)
        assertEquals("Rock/Progressivo", s.genre)
    }

    @Test
    fun decodeToleranteACamposFaltantes() {
        val jsonMinimo = """{"app":"RetroMusicPlayer","schema":1,"includesVault":false,"songs":[{"path":"/storage/emulated/0/Music/solo.mp3","title":"Solo título"}]}"""
        val resultado = decode(jsonMinimo)
        assertTrue(resultado is TagBackupDecodeResult.Success)
        val b = (resultado as TagBackupDecodeResult.Success).backup
        val s = b.songs.first()
        assertEquals("/storage/emulated/0/Music/solo.mp3", s.path)
        assertEquals("Solo título", s.title)
        assertEquals("", s.artist)
        assertEquals("", s.album)
        assertEquals(0, s.year)
        assertEquals(0, s.trackNumber)
    }

    // ---------- helpers ----------

    private fun assertRazon(esperada: TagBackupInvalidReason, texto: String) {
        val resultado = decode(texto)
        assertTrue("esperaba Invalid($esperada) pero fue Success", resultado is TagBackupDecodeResult.Invalid)
        assertEquals(esperada, (resultado as TagBackupDecodeResult.Invalid).reason)
    }
}
