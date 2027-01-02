package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DjIntentProtocolTest {

    @Test fun `parse search con query`() {
        val cmd = DjIntentProtocol.parseIntent("ACTION: search\nQUERY: bohemian rhapsody")
        assertEquals(DjAssistantCommand.Search("bohemian rhapsody"), cmd)
    }

    @Test fun `parse play_artist con limit`() {
        val cmd = DjIntentProtocol.parseIntent("ACTION: play_artist\nARTIST: bad bunny\nLIMIT: 5")
        assertEquals(DjAssistantCommand.PlayArtist("bad bunny", 5), cmd)
    }

    @Test fun `parse play_artist sin limit usa default 10`() {
        val cmd = DjIntentProtocol.parseIntent("ACTION: play_artist\nARTIST: rosalia")
        assertEquals(DjAssistantCommand.PlayArtist("rosalia", 10), cmd)
    }

    @Test fun `parse create_playlist con prompt`() {
        assertEquals(
            DjAssistantCommand.Playlist("rock para estudiar"),
            DjIntentProtocol.parseIntent("ACTION: create_playlist\nPROMPT: rock para estudiar")
        )
    }

    @Test fun `parse adjust_rules con descripcion`() {
        val command = DjIntentProtocol.parseIntent("ACTION: adjust_rules\nARG: rock de los 80 con bpm 100 a 120")
        assertTrue(command is DjAssistantCommand.Rules)
    }

    @Test fun `parse acciones simples`() {
        assertEquals(DjAssistantCommand.ListPlaylists, DjIntentProtocol.parseIntent("ACTION: list_playlists"))
        assertEquals(DjAssistantCommand.FavoriteToggle, DjIntentProtocol.parseIntent("ACTION: favorite_toggle"))
        assertEquals(DjAssistantCommand.QueueList, DjIntentProtocol.parseIntent("ACTION: queue_list"))
        assertEquals(DjAssistantCommand.TopArtists, DjIntentProtocol.parseIntent("ACTION: top_artists"))
        assertEquals(DjAssistantCommand.TopSongs, DjIntentProtocol.parseIntent("ACTION: top_songs"))
        assertEquals(DjAssistantCommand.TopGenres, DjIntentProtocol.parseIntent("ACTION: top_genres"))
        assertEquals(DjAssistantCommand.Help, DjIntentProtocol.parseIntent("ACTION: help"))
    }

    @Test fun `parse open_playlist con nombre`() {
        assertEquals(
            DjAssistantCommand.OpenPlaylist("ranchera"),
            DjIntentProtocol.parseIntent("ACTION: open_playlist\nNAME: ranchera")
        )
    }

    @Test fun `parse stats_period con periodo`() {
        assertEquals(
            DjAssistantCommand.StatsPeriod(DjStatsPeriod.WEEK),
            DjIntentProtocol.parseIntent("ACTION: stats_period\nPERIOD: week")
        )
        assertEquals(
            DjAssistantCommand.StatsPeriod(DjStatsPeriod.ALL),
            DjIntentProtocol.parseIntent("ACTION: stats_period\nPERIOD: all")
        )
    }

    @Test fun `parse stats_period periodo invalido retorna null`() {
        assertNull(DjIntentProtocol.parseIntent("ACTION: stats_period\nPERIOD: decade"))
    }

    @Test fun `parse shuffle y repeat`() {
        assertEquals(DjAssistantCommand.ShuffleMode(true), DjIntentProtocol.parseIntent("ACTION: shuffle_on"))
        assertEquals(DjAssistantCommand.ShuffleMode(false), DjIntentProtocol.parseIntent("ACTION: shuffle_off"))
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.OFF), DjIntentProtocol.parseIntent("ACTION: repeat_off"))
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.ALL), DjIntentProtocol.parseIntent("ACTION: repeat_all"))
        assertEquals(DjAssistantCommand.RepeatMode(DjRepeatMode.ONE), DjIntentProtocol.parseIntent("ACTION: repeat_one"))
    }

    @Test fun `none y respuestas invalidas retornan null`() {
        assertNull(DjIntentProtocol.parseIntent("ACTION: none"))
        assertNull(DjIntentProtocol.parseIntent(null))
        assertNull(DjIntentProtocol.parseIntent(""))
        assertNull(DjIntentProtocol.parseIntent("texto libre sin action"))
        assertNull(DjIntentProtocol.parseIntent("ACTION: delete_playlist\nNAME: x"))
        assertNull(DjIntentProtocol.parseIntent("ACTION: queue_clear"))
    }

    @Test fun `search sin query retorn null`() {
        assertNull(DjIntentProtocol.parseIntent("ACTION: search"))
        assertNull(DjIntentProtocol.parseIntent("ACTION: search\nQUERY: "))
    }

    @Test fun `parse tolera texto extra alrededor`() {
        val cmd = DjIntentProtocol.parseIntent("Aquí va:\nACTION: search\nQUERY: imagine\nFin.")
        assertEquals(DjAssistantCommand.Search("imagine"), cmd)
    }

    @Test fun `prompt incluye acciones y mensaje`() {
        val prompt = DjIntentProtocol.buildPrompt("quiero música de jazz", "Canción actual: X")
        assertTrue(prompt.contains("quiero música de jazz"))
        assertTrue(prompt.contains("search"))
        assertTrue(prompt.contains("play_artist"))
        assertTrue(prompt.contains("ACTION:"))
        // Las acciones destructivas no se exponen al modelo
        assertTrue(!prompt.contains("delete_playlist"))
        assertTrue(!prompt.contains("queue_clear"))
    }
}
