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

sealed interface DjAssistantCommand {
    data class Text(val raw: String) : DjAssistantCommand
    data class Voice(val command: DjVoiceCommands.Command) : DjAssistantCommand
    data class Comment(val text: String) : DjAssistantCommand
    data class Playlist(val prompt: String) : DjAssistantCommand
    data class Contextual(val command: DjContextualCommand) : DjAssistantCommand
    data class MetadataChange(val field: DjAssistantMetadataField, val value: String) : DjAssistantCommand
    data class SessionState(val field: DjAssistantSessionField, val value: String) : DjAssistantCommand
    data class Rules(val result: DjFreeTextParser.Result) : DjAssistantCommand
    data object Stats : DjAssistantCommand
    data object Unknown : DjAssistantCommand
}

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

        val voice = DjVoiceCommands.parse(text)
        if (voice !is DjVoiceCommands.Command.Unknown &&
            voice !is DjVoiceCommands.Command.PlayQuery &&
            voice !is DjVoiceCommands.Command.OpenVault
        ) {
            return DjAssistantCommand.Voice(voice)
        }
        DjFreeTextParser.parse(text)?.let { result ->
            return DjAssistantCommand.Rules(result)
        }
        return if (normalized.length < 3) DjAssistantCommand.Unknown else DjAssistantCommand.Text(text)
    }

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
    }
}
