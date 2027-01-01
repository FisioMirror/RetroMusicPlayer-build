package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjNaturalCommandParserTest {

    @Test fun `ayuda retorna Help`() {
        assertEquals(DjAssistantCommand.Help, DjNaturalCommandParser.parse("ayuda"))
        assertEquals(DjAssistantCommand.Help, DjNaturalCommandParser.parse("¿qué puedes hacer?"))
        assertEquals(DjAssistantCommand.Help, DjNaturalCommandParser.parse("qué comandos tenés"))
    }

    @Test fun `listar playlists`() {
        assertEquals(DjAssistantCommand.ListPlaylists, DjNaturalCommandParser.parse("mis playlists"))
        assertEquals(DjAssistantCommand.ListPlaylists, DjNaturalCommandParser.parse("listá mis playlists"))
        assertEquals(DjAssistantCommand.ListPlaylists, DjNaturalCommandParser.parse("¿qué playlists tengo?"))
    }

    @Test fun `borrar playlist extrae nombre`() {
        val cmd = DjNaturalCommandParser.parse("borra la playlist Ranchera") as? DjAssistantCommand.DeletePlaylist
        assertEquals("ranchera", cmd?.name)
    }

    @Test fun `renombrar playlist extrae ambos nombres`() {
        val cmd = DjNaturalCommandParser.parse("renombra playlist vieja a nueva") as? DjAssistantCommand.RenamePlaylist
        assertEquals("vieja", cmd?.oldName)
        assertEquals("nueva", cmd?.newName)
    }

    @Test fun `abrir playlist extrae nombre`() {
        val cmd = DjNaturalCommandParser.parse("abre la playlist rock") as? DjAssistantCommand.OpenPlaylist
        assertEquals("rock", cmd?.name)
    }

    @Test fun `favoritos toggle`() {
        assertEquals(DjAssistantCommand.FavoriteToggle, DjNaturalCommandParser.parse("agregá esto a favoritos"))
        assertEquals(DjAssistantCommand.FavoriteToggle, DjNaturalCommandParser.parse("quitá de favoritos"))
        assertEquals(DjAssistantCommand.FavoriteToggle, DjNaturalCommandParser.parse("me gusta esta canción"))
    }

    @Test fun `cola listar y limpiar`() {
        assertEquals(DjAssistantCommand.QueueList, DjNaturalCommandParser.parse("ver la cola"))
        assertEquals(DjAssistantCommand.QueueList, DjNaturalCommandParser.parse("¿qué hay en la cola?"))
        assertEquals(DjAssistantCommand.QueueClear, DjNaturalCommandParser.parse("limpiá la cola"))
        assertEquals(DjAssistantCommand.QueueClear, DjNaturalCommandParser.parse("vaciá la cola"))
    }

    @Test fun `top artistas canciones generos`() {
        assertEquals(DjAssistantCommand.TopArtists, DjNaturalCommandParser.parse("mi artista favorito"))
        assertEquals(DjAssistantCommand.TopArtists, DjNaturalCommandParser.parse("cuáles son mis artistas más escuchados"))
        assertEquals(DjAssistantCommand.TopSongs, DjNaturalCommandParser.parse("mi canción favorita"))
        assertEquals(DjAssistantCommand.TopGenres, DjNaturalCommandParser.parse("mi género favorito"))
    }

    @Test fun `estadisticas por periodo`() {
        assertEquals(
            DjAssistantCommand.StatsPeriod(DjStatsPeriod.WEEK),
            DjNaturalCommandParser.parse("cuánto escuché esta semana")
        )
        assertEquals(
            DjAssistantCommand.StatsPeriod(DjStatsPeriod.TODAY),
            DjNaturalCommandParser.parse("¿cuánto escuché hoy?")
        )
        assertEquals(
            DjAssistantCommand.StatsPeriod(DjStatsPeriod.MONTH),
            DjNaturalCommandParser.parse("estadísticas de este mes")
        )
    }

    @Test fun `busqueda explicita`() {
        val cmd = DjNaturalCommandParser.parse("buscá la canción Bohemian Rhapsody") as? DjAssistantCommand.Search
        assertEquals("bohemian rhapsody", cmd?.query)
        val cmd2 = DjNaturalCommandParser.parse("encontrá a Bad Bunny") as? DjAssistantCommand.Search
        assertEquals("bad bunny", cmd2?.query)
    }

    @Test fun `reproducir por artista con marcador`() {
        val cmd = DjNaturalCommandParser.parse("dame canciones de Bad Bunny") as? DjAssistantCommand.PlayArtist
        assertEquals("bad bunny", cmd?.artist)
        assertEquals(10, cmd?.limit)

        val cmd2 = DjNaturalCommandParser.parse("poné a Rosalía") as? DjAssistantCommand.PlayArtist
        assertEquals("rosalia", cmd2?.artist)

        val cmd3 = DjNaturalCommandParser.parse("quiero escuchar a Bad Bunny") as? DjAssistantCommand.PlayArtist
        assertEquals("bad bunny", cmd3?.artist)
    }

    @Test fun `limite numerico de canciones`() {
        val cmd = DjNaturalCommandParser.parse("dame 5 canciones de Bad Bunny") as? DjAssistantCommand.PlayArtist
        assertEquals(5, cmd?.limit)
    }

    @Test fun `deseo contextual con genero y mood`() {
        val cmd = DjNaturalCommandParser.parse("quiero escuchar rock para estudiar") as? DjAssistantCommand.Contextual
        val inner = cmd?.command as? DjContextualCommand.CreatePlaylist
        assertTrue(inner?.genres?.contains("rock") == true)
        assertTrue(inner?.moods?.contains("study") == true)
    }

    @Test fun `deseo contextual solo genero`() {
        val cmd = DjNaturalCommandParser.parse("quiero poner algo de jazz") as? DjAssistantCommand.Contextual
        val inner = cmd?.command as? DjContextualCommand.CreatePlaylist
        assertTrue(inner?.genres?.contains("jazz") == true)
    }

    @Test fun `modos explicitos shuffle`() {
        assertEquals(DjAssistantCommand.ShuffleMode(true), DjNaturalCommandParser.parse("activá el aleatorio"))
        assertEquals(DjAssistantCommand.ShuffleMode(false), DjNaturalCommandParser.parse("desactivá el aleatorio"))
    }

    @Test fun `modos explicitos repeat`() {
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.ALL), DjNaturalCommandParser.parse("repetir todo"))
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.ONE), DjNaturalCommandParser.parse("repetir una"))
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.OFF), DjNaturalCommandParser.parse("desactivá repetir"))
    }

    @Test fun `texto sin patron retorna null`() {
        assertNull(DjNaturalCommandParser.parse("hola cómo estás"))
        assertNull(DjNaturalCommandParser.parse(""))
        assertNull(DjNaturalCommandParser.parse("   "))
    }

    @Test fun `pon sin marcador no es artista`() {
        // "poné rock" sin "a" no debe ser PlayArtist; lo maneja DjVoiceCommands como PlayQuery
        assertNull(DjNaturalCommandParser.parse("poné rock"))
    }

    @Test fun `renombrar cancion actual`() {
        val cmd = DjNaturalCommandParser.parse("renombra esta canción a Mi Canción") as? DjAssistantCommand.RenameCurrent
        assertEquals("mi cancion", cmd?.newName)

        val cmd2 = DjNaturalCommandParser.parse("renombra la canción a Nuevo Nombre") as? DjAssistantCommand.RenameCurrent
        assertEquals("nuevo nombre", cmd2?.newName)

        val cmd3 = DjNaturalCommandParser.parse("cambiar el nombre de la canción a Otro") as? DjAssistantCommand.RenameCurrent
        assertEquals("otro", cmd3?.newName)
    }

    @Test fun `renombrar sin nombre retorna null`() {
        assertNull(DjNaturalCommandParser.parse("renombra la canción"))
    }
}
