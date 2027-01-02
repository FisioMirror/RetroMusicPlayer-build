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
    fun recognizesSharedToolsForBothDjSurfaces() {
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.TAG_TOOLS),
            DjAssistantCommandParser.parse("abrir herramientas de etiquetas")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.AUDIO_EFFECTS),
            DjAssistantCommandParser.parse("abrir ecualizador y visualizador")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.RECOMMENDATIONS),
            DjAssistantCommandParser.parse("mostrar recomendaciones")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.IDENTIFY),
            DjAssistantCommandParser.parse("identificar canción por huella")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.DRIVE_CLOUD),
            DjAssistantCommandParser.parse("google drive")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.JAM),
            DjAssistantCommandParser.parse("transferir canciones")
        )
    }

    @Test
    fun recognizesTransportCommandsWithoutTreatingThemAsChat() {
        assertTrue(DjAssistantCommandParser.parse("pausa") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("pon Bohemian Rhapsody") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("abrir el baúl") is DjAssistantCommand.Voice)
        assertTrue(DjAssistantCommandParser.parse("") is DjAssistantCommand.Unknown)
    }

    @Test
    fun recognizesOriginalRetroMusicSectionsAsTools() {
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.SEARCH),
            DjAssistantCommandParser.parse("buscar")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.PLAYLISTS),
            DjAssistantCommandParser.parse("abrir playlists")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.ARTISTS),
            DjAssistantCommandParser.parse("artistas")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.ALBUMS),
            DjAssistantCommandParser.parse("álbumes")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.GENRES),
            DjAssistantCommandParser.parse("géneros")
        )
    }

    @Test
    fun recognizesReleaseRadarBeforeGenericAlbumSection() {
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.RELEASE_RADAR),
            DjAssistantCommandParser.parse("nuevos álbumes")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.RELEASE_RADAR),
            DjAssistantCommandParser.parse("radar de lanzamientos")
        )
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.ALBUMS),
            DjAssistantCommandParser.parse("álbumes")
        )
    }

    @Test
    fun listPlaylistsChatTakesPrecedenceOverOpenSection() {
        // "mis playlists" lista en el chat; "abrir playlists" abre la sección original.
        assertTrue(DjAssistantCommandParser.parse("mis playlists") is DjAssistantCommand.ListPlaylists)
        assertEquals(
            DjAssistantCommand.Tool(DjUnifiedTool.PLAYLISTS),
            DjAssistantCommandParser.parse("abrir playlists")
        )
    }
}
