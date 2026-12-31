package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjContextualCommandParserTest {
    @Test
    fun `parses artist playback with count and ignores trailing noise`() {
        val command = DjContextualCommandParser.parse(
            "Reproduce cinco canciones de Marcos Witt, por favor ignora las palabras de relleno"
        )
        assertEquals(
            DjContextualCommand.PlayArtists(listOf("marcos witt"), 5),
            command
        )
    }

    @Test
    fun `parses playlist with a list of artists`() {
        val command = DjContextualCommandParser.parse(
            "Haz una playlist que incluya estos artistas: artista 1, artista 2, artista 3, artista 4"
        ) as DjContextualCommand.CreatePlaylist
        assertEquals(listOf("artista 1", "artista 2", "artista 3", "artista 4"), command.artists)
        assertEquals(25, command.limit)
    }

    @Test
    fun `parses playlist that combines genres`() {
        val command = DjContextualCommandParser.parse(
            "Haz una playlist de diez canciones que junte la balada con el merengue y el zongo"
        ) as DjContextualCommand.CreatePlaylist
        assertEquals(listOf("balada", "merengue", "zongo"), command.genres)
        assertEquals(10, command.limit)
    }

    @Test
    fun `parses artist session and vibe mix`() {
        assertEquals(
            DjContextualCommand.PlayArtists(listOf("marcos witt", "luis alberto"), 12),
            DjContextualCommandParser.parse("Armá una sesión de doce canciones de Marcos Witt y Luis Alberto")
        )
        val mix = DjContextualCommandParser.parse(
            "Crea una playlist con vibra tranquila y rock"
        ) as DjContextualCommand.CreatePlaylist
        assertEquals(listOf("calm"), mix.moods)
        assertEquals(listOf("rock"), mix.genres)
    }

    @Test
    fun `does not turn metadata edits or unrelated chat into actions`() {
        assertNull(DjContextualCommandParser.parse("artista: Artist"))
        assertNull(DjContextualCommandParser.parse("¿Dónde están las herramientas de etiquetas?"))
        assertNull(DjContextualCommandParser.parse("pausa"))
    }

    @Test
    fun `assistant parser exposes contextual commands before generic playlists`() {
        assertTrue(
            DjAssistantCommandParser.parse("Reproduce cinco canciones de Marcos Witt")
                is DjAssistantCommand.Contextual
        )
        assertTrue(
            DjAssistantCommandParser.parse("Haz una playlist que junte balada con merengue")
                is DjAssistantCommand.Contextual
        )
    }
}
