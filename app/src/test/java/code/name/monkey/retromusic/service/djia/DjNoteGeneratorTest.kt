package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjNoteGeneratorTest {

    private fun song(id: Long, title: String, artist: String = "Artista"): Song =
        Song(
            id = id,
            title = title,
            trackNumber = 1,
            year = 2020,
            duration = 240_000L,
            data = "/sdcard/$id.mp3",
            dateModified = 0L,
            albumId = 1L,
            albumName = "Álbum",
            artistId = 1L,
            artistName = artist,
            composer = null,
            albumArtist = null
        )

    private fun context(
        phase: DjIaEngine.MixPhase? = null,
        song: Song? = null,
        dayPart: DayPart? = null,
        avgEnergy: Float? = null,
        avgBpm: Int? = null,
        isDeepCut: Boolean = false,
        isThrowback: Boolean = false
    ): DjNoteGenerator.NoteContext =
        DjNoteGenerator.NoteContext(
            phase = phase,
            currentSong = song,
            dayPart = dayPart,
            avgEnergy = avgEnergy,
            avgBpm = avgBpm,
            isDeepCut = isDeepCut,
            isThrowback = isThrowback
        )

    @Test
    fun cancionActualConTituloYArtistaProduceNotaNoVacia() {
        val note = DjNoteGenerator.noteFor(context(song = song(1, "Bohemian Rhapsody", "Queen")))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertTrue(note.text.contains("Bohemian Rhapsody"))
        assertTrue(note.text.contains("Queen"))
        assertEquals("current_song", note.kind)
    }

    @Test
    fun cancionActualSoloTituloProduceNota() {
        val note = DjNoteGenerator.noteFor(context(song = song(2, "Imagine", "")))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertTrue(note.text.contains("Imagine"))
        assertFalse(note.text.contains("de "))
    }

    @Test
    fun faseWarmUpProduceNota() {
        val note = DjNoteGenerator.noteFor(context(phase = DjIaEngine.MixPhase.WARM_UP))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertTrue(note.text.length <= 80)
        assertEquals("phase_warm_up", note.kind)
    }

    @Test
    fun faseMainSetProduceNota() {
        val note = DjNoteGenerator.noteFor(context(phase = DjIaEngine.MixPhase.MAIN_SET))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertTrue(note.text.length <= 80)
        assertEquals("phase_main_set", note.kind)
    }

    @Test
    fun faseWindDownProduceNota() {
        val note = DjNoteGenerator.noteFor(context(phase = DjIaEngine.MixPhase.WIND_DOWN))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertTrue(note.text.length <= 80)
        assertEquals("phase_wind_down", note.kind)
    }

    @Test
    fun diaMadrugadaProduceNota() {
        val note = DjNoteGenerator.noteFor(context(dayPart = DayPart.MADRUGADA))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertEquals("day_part_madrugada", note.kind)
    }

    @Test
    fun diaNocheProduceNota() {
        val note = DjNoteGenerator.noteFor(context(dayPart = DayPart.NOCHE))

        assertNotNull(note)
        assertTrue(note!!.text.isNotEmpty())
        assertEquals("day_part_noche", note.kind)
    }

    @Test
    fun mismoContextoProduceMismaNotaDeterminismo() {
        val ctx = context(
            phase = DjIaEngine.MixPhase.WARM_UP,
            song = song(3, "Hello", "Adele"),
            dayPart = DayPart.TARDE,
            isDeepCut = true
        )
        val a = DjNoteGenerator.noteFor(ctx)
        val b = DjNoteGenerator.noteFor(ctx)
        val c = DjNoteGenerator.noteFor(ctx)

        assertNotNull(a)
        assertEquals(a!!.text, b!!.text)
        assertEquals(b.text, c!!.text)
        assertEquals(a.kind, b.kind)
    }

    @Test
    fun contextoVacioDevuelveNull() {
        val note = DjNoteGenerator.noteFor(context())

        assertNull(note)
    }

    @Test
    fun longuitudMaximaRespetaTope() {
        val largo = "A".repeat(200)
        val notaLarga = DjNote("texto", "k")
        // La prioridad canción acorta a 80; verificar con título muy largo.
        val cancion = song(9, largo, "Artista")
        val note = DjNoteGenerator.noteFor(context(song = cancion))

        assertNotNull(note)
        assertTrue(note!!.text.length <= 80)
    }

    @Test
    fun deepCutEnWarmUpMencionaDeepCuts() {
        val note = DjNoteGenerator.noteFor(
            context(phase = DjIaEngine.MixPhase.WARM_UP, isDeepCut = true)
        )

        assertNotNull(note)
        assertTrue(note!!.text.contains("deep cuts"))
    }

    @Test
    fun throwbackEnWindDownMencionaClasicos() {
        val note = DjNoteGenerator.noteFor(
            context(phase = DjIaEngine.MixPhase.WIND_DOWN, isThrowback = true)
        )

        assertNotNull(note)
        assertTrue(note!!.text.contains("clásicos"))
    }

    @Test
    fun energiaAltaEnMainSetMencionaPico() {
        val note = DjNoteGenerator.noteFor(
            context(phase = DjIaEngine.MixPhase.MAIN_SET, avgEnergy = 0.85f)
        )

        assertNotNull(note)
        assertTrue(note!!.text.contains("Pico de energía"))
    }

    @Test
    fun noLanzaConCamposNulos() {
        val note = DjNoteGenerator.noteFor(
            DjNoteGenerator.NoteContext(
                phase = null,
                currentSong = null,
                dayPart = null,
                avgEnergy = null,
                avgBpm = null,
                isDeepCut = false,
                isThrowback = false
            )
        )

        assertNull(note)
    }
}
