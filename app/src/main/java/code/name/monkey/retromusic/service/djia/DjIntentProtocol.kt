package code.name.monkey.retromusic.service.djia

/**
 * Puente LLM → intención tipificada para el asistente DJ.
 *
 * Cuando un mensaje no matchea los parsers determinísticos, se le pide al modelo
 * local que clasifique la intención del usuario entre un conjunto cerrado de
 * acciones ejecutables y responda en un formato estricto line-based:
 *
 *   ACTION: search
 *   QUERY: bohemian rhapsody
 *
 * [parseIntent] convierte esa respuesta en un [DjAssistantCommand] o null
 * (fallback a chat de texto). Solo se exponen acciones no destructivas: las
 * acciones destructivas (borrar playlist, limpiar cola, renombrar) siguen
 * requiriendo comandos explícitos del parser determinístico (Regla 9).
 *
 * 100 % local y puro: sin Android ni red. Nunca lanza excepciones.
 */
object DjIntentProtocol {

    /** Acciones que el modelo puede sugerir; cada una mapea a un comando tipificado. */
    private val actionNames = setOf(
        "search", "play_artist", "create_playlist", "adjust_rules", "list_playlists", "open_playlist", "favorite_toggle",
        "queue_list", "stats_period", "top_artists", "top_songs", "top_genres",
        "shuffle_on", "shuffle_off", "repeat_off", "repeat_all", "repeat_one", "help"
    )

    /** Descripción de acciones para el prompt del modelo (conjunto cerrado). */
    val actionsDescription: String = buildString {
        append("search (buscar y reproducir; argumento QUERY)\n")
        append("play_artist (reproducir de un artista; argumentos ARTIST y opcional LIMIT)\n")
        append("create_playlist (crear una playlist desde una descripción; argumento PROMPT o ARG)\n")
        append("adjust_rules (ajustar la mezcla con una descripción; argumento ARG)\n")
        append("list_playlists (listar playlists locales)\n")
        append("open_playlist (abrir playlist local por nombre; argumento NAME)\n")
        append("favorite_toggle (agregar/quitar la canción actual de favoritos)\n")
        append("queue_list (mostrar la cola de reproducción)\n")
        append("stats_period (estadísticas de un período; argumento PERIOD: today|week|month|year|all)\n")
        append("top_artists / top_songs / top_genres (lo más escuchado)\n")
        append("shuffle_on / shuffle_off (modo aleatorio)\n")
        append("repeat_off / repeat_all / repeat_one (repetición)\n")
        append("help (mostrar ayuda)\n")
        append("none (si el mensaje es chat libre o no pide una acción)")
    }

    fun buildPrompt(userMessage: String, contextText: String): String = buildString {
        append("Sos el asistente DJ de un reproductor musical local.\n")
        append("El usuario escribió: \"").append(userMessage).append("\"\n")
        if (contextText.isNotBlank()) {
            append("Contexto actual:\n").append(contextText).append("\n")
        }
        append("Decidí si el usuario pide ejecutar una acción de la app. Acciones disponibles:\n")
        append(actionsDescription).append("\n\n")
        append("Respondé ONLY con este formato, sin texto extra:\n")
        append("ACTION: <una de las acciones>\n")
        append("ARG: <valor si la acción lo requiere; para create_playlist también aceptás PROMPT>\n")
        append("Si el usuario solo charla o no pide acción, respondé ACTION: none\n")
    }

    /**
     * Parsea la respuesta del modelo en un comando ejecutable.
     * Retorna null si la respuesta no tiene ACTION válido o falta el argumento
     * requerido (el caller hace fallback a chat de texto).
     */
    fun parseIntent(llmResponse: String?): DjAssistantCommand? {
        if (llmResponse.isNullOrBlank()) return null
        val lines = llmResponse.lines().map { it.trim() }.filter { it.isNotEmpty() }
        var action: String? = null
        val args = mutableMapOf<String, String>()
        for (line in lines) {
            val colon = line.indexOf(':')
            if (colon <= 0) continue
            val key = line.substring(0, colon).trim().lowercase()
            val value = line.substring(colon + 1).trim()
            when (key) {
                "action" -> action = value.lowercase()
                "query", "artist", "name", "limit", "period", "arg", "prompt" -> args[key] = value
            }
        }
        val act = action?.takeIf { it in actionNames } ?: return null
        val arg = if (act == "create_playlist") {
            args["prompt"] ?: args["arg"].orEmpty()
        } else {
            args["query"] ?: args["artist"] ?: args["name"] ?: args["arg"].orEmpty()
        }
        return when (act) {
            "none" -> null
            "search" -> arg.takeIf { it.length >= 2 }?.let { DjAssistantCommand.Search(it) }
            "play_artist" -> arg.takeIf { it.length >= 2 }?.let {
                DjAssistantCommand.PlayArtist(it, args["limit"]?.toIntOrNull()?.coerceIn(1, 100) ?: 10)
            }
            "create_playlist" -> arg.takeIf { it.isNotBlank() }?.let {
                DjAssistantCommand.Playlist(it.take(500))
            }
            "adjust_rules" -> arg.takeIf { it.isNotBlank() }?.let { value ->
                DjFreeTextParser.parse(value.take(500))?.let { DjAssistantCommand.Rules(it) }
            }
            "list_playlists" -> DjAssistantCommand.ListPlaylists
            "open_playlist" -> arg.takeIf { it.isNotBlank() }?.let { DjAssistantCommand.OpenPlaylist(it) }
            "favorite_toggle" -> DjAssistantCommand.FavoriteToggle
            "queue_list" -> DjAssistantCommand.QueueList
            "stats_period" -> when (args["period"]?.lowercase()) {
                "today" -> DjAssistantCommand.StatsPeriod(DjStatsPeriod.TODAY)
                "week" -> DjAssistantCommand.StatsPeriod(DjStatsPeriod.WEEK)
                "month" -> DjAssistantCommand.StatsPeriod(DjStatsPeriod.MONTH)
                "year" -> DjAssistantCommand.StatsPeriod(DjStatsPeriod.YEAR)
                "all" -> DjAssistantCommand.StatsPeriod(DjStatsPeriod.ALL)
                else -> null
            }
            "top_artists" -> DjAssistantCommand.TopArtists
            "top_songs" -> DjAssistantCommand.TopSongs
            "top_genres" -> DjAssistantCommand.TopGenres
            "shuffle_on" -> DjAssistantCommand.ShuffleMode(true)
            "shuffle_off" -> DjAssistantCommand.ShuffleMode(false)
            "repeat_off" -> DjAssistantCommand.RepeatMode(DjRepeatMode.OFF)
            "repeat_all" -> DjAssistantCommand.RepeatMode(DjRepeatMode.ALL)
            "repeat_one" -> DjAssistantCommand.RepeatMode(DjRepeatMode.ONE)
            "help" -> DjAssistantCommand.Help
            else -> null
        }
    }
}
