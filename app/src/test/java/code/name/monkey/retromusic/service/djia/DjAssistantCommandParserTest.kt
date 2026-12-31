package code.name.monkey.retromusic.service.djia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DjAssistantCommandParserTest {
    @Test
    fun parsesCommentsPlaylistsAndMetadata() {
        assertEquals(
            DjAssistantCommand.Comment("buen.transition"),
            DjAssistantCommandParser.parse("Comentario: buen.transition")
        )
        assertTrue(DjAssistantCommandParser.parse("crea playlist para estudiar") is DjAssistantCommand.Playlist)
        assertEquals(
            DjAssistantCommand.MetadataChange(DjAssistantMetadataField.GENRE, "Rock"),
            DjAssistantCommandParser.parse("cambiar género a Rock")
        )
        assertEquals(
            DjAssistantCommand.MetadataChange(DjAssistantMetadataField.ARTIST, "Artist"),
            DjAssistantCommandParser.parse("artista: Artist")
        )
    }

    @Test
    fun keepsSessionStateAndFreeTextRulesSeparate() {
        assertEquals(
            DjAssistantCommand.SessionState(DjAssistantSessionField.ACTIVITY, "fiesta"),
            DjAssistantCommandParser.parse("actividad: fiesta")
        )
        val rules = DjAssistantCommandParser.parse("rock tranquilo por 30 minutos")
        assertTrue(rules is DjAssistantCommand.Rules)
    }

    @Test
    fun recognizesTransportCommandsWithoutTreatingThemAsChat() {
        assertTrue(DjAssistantCommandParser.parse("pausa") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("pon Bohemian Rhapsody") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("abrir el baúl") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("") is DjAssistantCommand.Unknown)
    }
}
