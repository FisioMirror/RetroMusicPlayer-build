package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

enum class DjAssistantMessageKind {
    USER,
    ASSISTANT,
    COMMENT,
    SYSTEM
}

data class DjAssistantMessage(
    val id: String,
    val kind: DjAssistantMessageKind,
    val text: String,
    val createdAt: Long,
    val trackId: Long? = null,
    val trackTitle: String? = null,
    val trackArtist: String? = null
)

enum class DjAssistantMetadataField {
    GENRE,
    ARTIST
}

enum class DjAssistantSessionField {
    STATUS,
    ACTIVITY
}

enum class DjUnifiedTool {
    TAG_TOOLS,
    IDENTIFY,
    DUPLICATES,
    DJ_SESSIONS,
    RECOMMENDATIONS,
    ACTIVITY,
    AUDIO_EFFECTS,
    ASSISTANT,
    DRIVE_CLOUD,
    JAM,
    VAULT,
    SEARCH,
    PLAYLISTS,
    ARTISTS,
    ALBUMS,
    GENRES,
    RELEASE_RADAR
}

sealed interface DjAssistantCommand {
    data class Text(val raw: String) : DjAssistantCommand
    data class Voice(val command: DjVoiceCommands.Command) : DjAssistantCommand
    data class Comment(val text: String) : DjAssistantCommand
    data class Playlist(val prompt: String) : DjAssistantCommand
    data class Contextual(val command: DjContextualCommand) : DjAssistantCommand
    data class MetadataChange(val field: DjAssistantMetadataField, val value: String) : DjAssistantCommand
    data class SessionState(val field: DjAssistantSessionField, val value: String) : DjAssistantCommand
    data class Rules(val result: DjFreeTextParser.Result) : DjAssistantCommand
    data class Tool(val tool: DjUnifiedTool) : DjAssistantCommand
    data object Stats : DjAssistantCommand
    // Comandos expandidos (lenguaje natural contextual):
    data class Search(val query: String) : DjAssistantCommand
    data class PlayArtist(val artist: String, val limit: Int) : DjAssistantCommand
    data object ListPlaylists : DjAssistantCommand
    data class OpenPlaylist(val name: String) : DjAssistantCommand
    data class DeletePlaylist(val name: String) : DjAssistantCommand
    data class RenamePlaylist(val oldName: String, val newName: String) : DjAssistantCommand
    data object FavoriteToggle : DjAssistantCommand
    data object QueueList : DjAssistantCommand
    data object QueueClear : DjAssistantCommand
    data class StatsPeriod(val period: DjStatsPeriod) : DjAssistantCommand
    data object TopArtists : DjAssistantCommand
    data object TopSongs : DjAssistantCommand
    data object TopGenres : DjAssistantCommand
    data object Help : DjAssistantCommand
    data class ShuffleMode(val enabled: Boolean) : DjAssistantCommand
    data class RepeatMode(val mode: DjRepeatMode) : DjAssistantCommand
    data class RenameCurrent(val newName: String) : DjAssistantCommand
    data object Unknown : DjAssistantCommand
}

enum class DjStatsPeriod { TODAY, WEEK, MONTH, YEAR, ALL }

enum class DjRepeatMode { OFF, ALL, ONE }

object DjAssistantCommandParser {
    private val commentPrefix = Regex("^comentario\\b\\s*[:;-]?\\s*", RegexOption.IGNORE_CASE)
    private val playlistPrefix = Regex("^(?:crea|crear|genera|generar|haceme|haz|hacer)?\\s*playlist\\b", RegexOption.IGNORE_CASE)
    private val genrePrefix = Regex("^(?:cambiar|poner|actualizar)\\s+(?:el\\s+)?g[eé]nero\\s*(?:a|de|por|:|-)?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val genreOnly = Regex("^g[eé]nero\\s*[:;-]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val artistPrefix = Regex("^(?:cambiar|poner|actualizar)\\s+(?:el\\s+)?artista\\s*(?:a|de|por|:|-)?\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val artistOnly = Regex("^artista\\s*[:;-]\\s*(.+)$", RegexOption.IGNORE_CASE)
    private val sessionPrefix = Regex("^(estado|modo|actividad)\\s*[:;-]\\s*(.+)$", RegexOption.IGNORE_CASE)

    fun parse(raw: String): DjAssistantCommand {
        val text = raw.trim()
        if (text.isEmpty()) return DjAssistantCommand.Unknown
        val normalized = normalize(text)

        if (normalized.startsWith("comentario")) {
            val value = text.replace(commentPrefix, "").trim()
            return DjAssistantCommand.Comment(value)
        }
        DjContextualCommandParser.parse(text)?.let { command ->
            return DjAssistantCommand.Contextual(command)
        }
        if (normalized.contains("playlist") &&
            (playlistPrefix.containsMatchIn(normalized) || normalized.startsWith("crea playlist") || normalized.startsWith("crear playlist"))
        ) {
            return DjAssistantCommand.Playlist(text)
        }
        if (normalized.contains("estadisticas") || normalized.contains("mis estadisticas") ||
            normalized.contains("resumen de escuch") || normalized == "stats"
        ) {
            return DjAssistantCommand.Stats
        }

        genrePrefix.find(text)?.let { match ->
            return DjAssistantCommand.MetadataChange(DjAssistantMetadataField.GENRE, match.groupValues[1].trim())
        }
        genreOnly.find(text)?.let { match ->
            return DjAssistantCommand.MetadataChange(DjAssistantMetadataField.GENRE, match.groupValues[1].trim())
        }
        artistPrefix.find(text)?.let { match ->
            return DjAssistantCommand.MetadataChange(DjAssistantMetadataField.ARTIST, match.groupValues[1].trim())
        }
        artistOnly.find(text)?.let { match ->
            return DjAssistantCommand.MetadataChange(DjAssistantMetadataField.ARTIST, match.groupValues[1].trim())
        }
        sessionPrefix.find(text)?.let { match ->
            val field = when (match.groupValues[1].lowercase()) {
                "actividad" -> DjAssistantSessionField.ACTIVITY
                else -> DjAssistantSessionField.STATUS
            }
            return DjAssistantCommand.SessionState(field, match.groupValues[2].trim())
        }

        DjNaturalCommandParser.parse(text)?.let { return it }

        val voice = DjVoiceCommands.parse(text)
        if (voice !is DjVoiceCommands.Command.Unknown) {
            return DjAssistantCommand.Voice(voice)
        }
        unifiedTool(normalized)?.let { tool ->
            return DjAssistantCommand.Tool(tool)
        }
        DjFreeTextParser.parse(text)?.let { result ->
            return DjAssistantCommand.Rules(result)
        }
        return if (normalized.length < 3) DjAssistantCommand.Unknown else DjAssistantCommand.Text(text)
    }

    private fun unifiedTool(normalized: String): DjUnifiedTool? = when {
        normalized.contains("herramientas de etiquetas") ||
            normalized.contains("herramientas de tags") ||
            normalized.contains("editor de etiquetas") -> DjUnifiedTool.TAG_TOOLS
        normalized.contains("duplicado") || normalized.contains("duplicados") -> DjUnifiedTool.DUPLICATES
        normalized.contains("identificar cancion") ||
            normalized.contains("identificar audio") ||
            normalized.contains("reconocer cancion") -> DjUnifiedTool.IDENTIFY
        normalized.contains("ecualizador") ||
            normalized.contains("visualizador") ||
            normalized.contains("efectos de audio") -> DjUnifiedTool.AUDIO_EFFECTS
        normalized.contains("recomendacion") || normalized.contains("recomendame") -> DjUnifiedTool.RECOMMENDATIONS
        normalized.contains("centro de actividades") || normalized.contains("historial de tareas") -> DjUnifiedTool.ACTIVITY
        normalized.contains("sesion dj") || normalized.contains("sesiones dj") ||
            normalized == "abrir dj" -> DjUnifiedTool.DJ_SESSIONS
        normalized == "abrir asistente" || normalized == "asistente dj" -> DjUnifiedTool.ASSISTANT
        normalized == "drive" || normalized.contains("google drive") ||
            normalized.contains("guardar en la nube") -> DjUnifiedTool.DRIVE_CLOUD
        normalized == "jam" || normalized.contains("transferir canciones") ||
            normalized.contains("conectar dispositivos") -> DjUnifiedTool.JAM
        normalized == "buscar" || normalized.contains("abrir buscar") ||
            normalized.contains("ir a buscar") -> DjUnifiedTool.SEARCH
        normalized == "playlists" || normalized.contains("abrir playlists") ||
            normalized.contains("ir a playlists") || normalized.contains("ver mis playlists") ->
            DjUnifiedTool.PLAYLISTS
        normalized.contains("explorar artistas") || normalized.contains("ir a artistas") ||
            normalized == "artistas" -> DjUnifiedTool.ARTISTS
        normalized.contains("radar de lanzamientos") || normalized.contains("nuevos lanzamientos") ||
            normalized.contains("nuevos albumes") || normalized.contains("lanzamientos recientes") ->
            DjUnifiedTool.RELEASE_RADAR
        normalized.contains("explorar albumes") || normalized.contains("ir a albumes") ||
            normalized == "albumes" -> DjUnifiedTool.ALBUMS
        normalized.contains("explorar generos") || normalized.contains("ir a generos") ||
            normalized == "generos" -> DjUnifiedTool.GENRES
        else -> null
    }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
