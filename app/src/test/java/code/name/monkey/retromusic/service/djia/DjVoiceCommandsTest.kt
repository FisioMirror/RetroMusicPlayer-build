package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pruebas del parser puro de comandos de voz/texto del DJ asistente.
 *
 * Todas las etiquetas usan métodos de JUnit 4 existentes ({@code assertEquals}, {@code assertTrue}).
 * Cubre español rioplatense e inglés, frases largas tipo STT y casos límite.
 */
class DjVoiceCommandsTest {

    // ---------- normalize ----------

    @Test
    fun normalizeQuitaDiacriticosYPoneMinusculas() {
        assertEquals("mas energia", DjVoiceCommands.normalize("Más Energía"))
        assertEquals("que esta sonando", DjVoiceCommands.normalize("¿Qué está sonando?"))
    }

    @Test
    fun normalizeEspacioColapsadoYSinAcentos() {
        assertEquals("poneme la cancion",
            DjVoiceCommands.normalize("  Ponéme   la  canción  "))
    }

    // ---------- Sesión (compatibles con DjIaEngine.applyLiveCommand) ----------

    @Test
    fun masEnergiaEspanyolYIngles() {
        assertEquals(DjVoiceCommands.Command.MoreEnergy,
            DjVoiceCommands.parse("Che, por favor más energía"))
        assertEquals(DjVoiceCommands.Command.MoreEnergy,
            DjVoiceCommands.parse("can you more energy please"))
    }

    @Test
    fun calmDown() {
        assertEquals(DjVoiceCommands.Command.CalmDown,
            DjVoiceCommands.parse("can you calm down please"))
        assertEquals(DjVoiceCommands.Command.CalmDown,
            DjVoiceCommands.parse("bajale, por favor"))
    }

    @Test
    fun changeVibe() {
        assertEquals(DjVoiceCommands.Command.ChangeVibe,
            DjVoiceCommands.parse("cambia de vibra"))
        assertEquals(DjVoiceCommands.Command.ChangeVibe,
            DjVoiceCommands.parse("change vibe now"))
    }

    @Test
    fun siguienteBloqueNoEsNext() {
        assertEquals(DjVoiceCommands.Command.NextBlock,
            DjVoiceCommands.parse("siguiente bloque"))
        assertEquals(DjVoiceCommands.Command.NextBlock,
            DjVoiceCommands.parse("next block ahora"))
    }

    // ---------- Volumen ----------

    @Test
    fun volumenSetClampeado() {
        assertEquals(DjVoiceCommands.Command.VolumeSet(70),
            DjVoiceCommands.parse("volumen 70"))
        // >100 se clampea a 100
        assertEquals(DjVoiceCommands.Command.VolumeSet(100),
            DjVoiceCommands.parse("volume 150"))
        assertEquals(DjVoiceCommands.Command.VolumeSet(0),
            DjVoiceCommands.parse("volumen 0"))
    }

    @Test
    fun volumenUpDown() {
        assertEquals(DjVoiceCommands.Command.VolumeUp,
            DjVoiceCommands.parse("subí el volumen"))
        assertEquals(DjVoiceCommands.Command.VolumeDown,
            DjVoiceCommands.parse("bajá el volumen"))
        assertEquals(DjVoiceCommands.Command.VolumeUp,
            DjVoiceCommands.parse("turn it up louder"))
        assertEquals(DjVoiceCommands.Command.VolumeDown,
            DjVoiceCommands.parse("volume down quieter"))
    }

    // ---------- Transporte ----------

    @Test
    fun pausa() {
        assertEquals(DjVoiceCommands.Command.Pause, DjVoiceCommands.parse("pausa"))
        assertEquals(DjVoiceCommands.Command.Pause, DjVoiceCommands.parse("pause"))
        assertEquals(DjVoiceCommands.Command.Pause, DjVoiceCommands.parse("para la música"))
        assertEquals(DjVoiceCommands.Command.Pause, DjVoiceCommands.parse("detener"))
        assertEquals(DjVoiceCommands.Command.Pause, DjVoiceCommands.parse("parar"))
    }

    @Test
    fun resume() {
        assertEquals(DjVoiceCommands.Command.Resume, DjVoiceCommands.parse("reanuda"))
        assertEquals(DjVoiceCommands.Command.Resume, DjVoiceCommands.parse("continuar"))
        assertEquals(DjVoiceCommands.Command.Resume, DjVoiceCommands.parse("resume"))
        assertEquals(DjVoiceCommands.Command.Resume, DjVoiceCommands.parse("seguir"))
    }

    @Test
    fun siguienteYAnterior() {
        assertEquals(DjVoiceCommands.Command.Next, DjVoiceCommands.parse("siguiente"))
        assertEquals(DjVoiceCommands.Command.Next, DjVoiceCommands.parse("next"))
        assertEquals(DjVoiceCommands.Command.Next, DjVoiceCommands.parse("salta"))
        assertEquals(DjVoiceCommands.Command.Previous, DjVoiceCommands.parse("anterior"))
        assertEquals(DjVoiceCommands.Command.Previous, DjVoiceCommands.parse("previous"))
        assertEquals(DjVoiceCommands.Command.Previous, DjVoiceCommands.parse("atras"))
    }

    // ---------- Play query (>= 2 caracteres) ----------

    @Test
    fun playSoloEsPlayPause() {
        // "play" sin query -> PlayPause (documentado: Resume también aceptado)
        val cmd = DjVoiceCommands.parse("play")
        assertTrue(cmd == DjVoiceCommands.Command.PlayPause ||
            cmd == DjVoiceCommands.Command.Resume)
    }

    @Test
    fun playQueryExtraeRestoSinComillas() {
        assertEquals(DjVoiceCommands.Command.PlayQuery("Bohemian Rhapsody"),
            DjVoiceCommands.parse("poné Bohemian Rhapsody"))
        assertEquals(DjVoiceCommands.Command.PlayQuery("Bohemian Rhapsody de Queen"),
            DjVoiceCommands.parse("poné Bohemian Rhapsody de Queen"))
        assertEquals(DjVoiceCommands.Command.PlayQuery("Imagine"),
            DjVoiceCommands.parse("play Imagine"))
        assertEquals(DjVoiceCommands.Command.PlayQuery("Shape of You"),
            DjVoiceCommands.parse("reproduce \"Shape of You\""))
        assertEquals(DjVoiceCommands.Command.PlayQuery("mi canción favorita"),
            DjVoiceCommands.parse("poneme mi canción favorita"))
    }

    // ---------- Modos ----------

    @Test
    fun shuffleYRepeat() {
        assertEquals(DjVoiceCommands.Command.ShuffleToggle,
            DjVoiceCommands.parse("aleatorio"))
        assertEquals(DjVoiceCommands.Command.ShuffleToggle,
            DjVoiceCommands.parse("shuffle"))
        assertEquals(DjVoiceCommands.Command.ShuffleToggle,
            DjVoiceCommands.parse("modo aleatorio"))
        assertEquals(DjVoiceCommands.Command.RepeatToggle,
            DjVoiceCommands.parse("repetir"))
        assertEquals(DjVoiceCommands.Command.RepeatToggle,
            DjVoiceCommands.parse("repeat"))
        assertEquals(DjVoiceCommands.Command.RepeatToggle,
            DjVoiceCommands.parse("repetir una"))
    }

    // ---------- Baúl / now playing ----------

    @Test
    fun nowPlayingYOpenVault() {
        assertEquals(DjVoiceCommands.Command.NowPlaying,
            DjVoiceCommands.parse("qué está sonando"))
        assertEquals(DjVoiceCommands.Command.NowPlaying,
            DjVoiceCommands.parse("what's playing"))
        assertEquals(DjVoiceCommands.Command.NowPlaying,
            DjVoiceCommands.parse("now playing"))
        assertEquals(DjVoiceCommands.Command.OpenVault,
            DjVoiceCommands.parse("abrí el baúl"))
        assertEquals(DjVoiceCommands.Command.OpenVault,
            DjVoiceCommands.parse("abre el baul"))
        assertEquals(DjVoiceCommands.Command.OpenVault,
            DjVoiceCommands.parse("open vault"))
        assertEquals(DjVoiceCommands.Command.OpenVault,
            DjVoiceCommands.parse("mostra el baul"))
    }

    // ---------- Sin match / vacio ----------

    @Test
    fun textoVacioEsUnknown() {
        val cmd = DjVoiceCommands.parse("")
        assertTrue(cmd is DjVoiceCommands.Command.Unknown)
        assertEquals("", (cmd as DjVoiceCommands.Command.Unknown).raw)
    }

    @Test
    fun sinMatchDevuelveUnknownConOriginal() {
        val cmd = DjVoiceCommands.parse("algo completamente sin sentido xyz")
        assertTrue(cmd is DjVoiceCommands.Command.Unknown)
        assertEquals("algo completamente sin sentido xyz",
            (cmd as DjVoiceCommands.Command.Unknown).raw)
    }

    // ---------- Robustez: "para" dentro de "para la música" no es PlayQuery ----------

    @Test
    fun paraLaMusicaNoSeConfundeConPlayQuery() {
        val cmd = DjVoiceCommands.parse("para la música")
        assertEquals(DjVoiceCommands.Command.Pause, cmd)
    }

    @Test
    fun bajaleAlVolumenEsVolumenYNoCalmDown() {
        assertEquals(DjVoiceCommands.Command.VolumeDown,
            DjVoiceCommands.parse("bajale al volumen"))
        assertEquals(DjVoiceCommands.Command.CalmDown,
            DjVoiceCommands.parse("bajale"))
    }

    @Test
    fun fraseLargaSTTPriorizaSesion() {
        // "Che, por favor bajá el volumen" -> volumen gana sobre transporte ambiguo
        assertEquals(DjVoiceCommands.Command.VolumeDown,
            DjVoiceCommands.parse("Che, por favor bajá el volumen"))
    }
}
