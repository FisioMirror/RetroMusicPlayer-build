package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

/**
 * Parser de lenguaje natural contextual para el DJ asistente.
 *
 * Entiende frases completas del usuario ("quiero escuchar rock para estudiar",
 * "dame canciones de Bad Bunny", "mis playlists", "cuánto escuché esta semana")
 * y las convierte en [DjAssistantCommand] tipificados.
 *
 * 100% local, sin Android ni red. Retorna null cuando el texto no matchea ningún
 * patrón natural, para que el flujo continúe con los parsers existentes.
 *
 * Los patrones de artista requieren marcador explícito ("de X", "a X", "canciones de X")
 * para no solaparse con DjVoiceCommands.PlayQuery ("poné <canción>").
 */
object DjNaturalCommandParser {

    private val numberWords = mapOf(
        "una" to 1, "uno" to 1, "dos" to 2, "tres" to 3, "cuatro" to 4,
        "cinco" to 5, "seis" to 6, "siete" to 7, "ocho" to 8, "nueve" to 9,
        "diez" to 10, "once" to 11, "doce" to 12, "trece" to 13,
        "catorce" to 14, "quince" to 15, "veinte" to 20, "treinta" to 30,
        "cuarenta" to 40, "cincuenta" to 50
    )

    fun parse(raw: String): DjAssistantCommand? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val normalized = normalize(text)
        if (normalized.isBlank()) return null

        // 1. Ayuda
        helpCommand(normalized)?.let { return it }

        // 2. Gestión de playlists
        playlistCommand(text, normalized)?.let { return it }

        // 3. Favoritos
        favoriteCommand(normalized)?.let { return it }

        // 4. Cola
        queueCommand(normalized)?.let { return it }

        // 5. Estadísticas por período y tops
        statsCommand(normalized)?.let { return it }

        // 6. Búsqueda explícita
        searchCommand(text, normalized)?.let { return it }

        // 7. Reproducir por artista (requiere marcador explícito)
        artistCommand(text, normalized)?.let { return it }

        // 7a. Renombrar la canción/archivo actual
        renameCommand(normalized)?.let { return it }

        // 7b. Deseo contextual: "quiero escuchar rock para estudiar" → playlist contextual
        wishCommand(text, normalized)?.let { return it }

        // 8. Modos explícitos (shuffle/repeat on-off)
        modeCommand(normalized)?.let { return it }

        return null
    }

    /* ---------- Deseo contextual ---------- */

    private fun wishCommand(raw: String, normalized: String): DjAssistantCommand? {
        // "quiero escuchar X", "quiero X para Y", "necesito musica de X"
        // normalized no tiene acentos: "poné" -> "pone", "musica" -> "musica"
        val patterns = listOf(
            Regex("\\b(?:quiero|necesito|deseo|me gusta|me encantaria)\\s+(?:escuchar|poner|ponerle)?\\s*(?:un[ao]?\\s+)?(?:poco\\s+)?(?:de\\s+)?(.+?)(?:\\s+para\\s+(.+))?$"),
            Regex("\\b(?:pon|pone|ponele)\\s+(?:algo|algo de|una|un)\\s+(?:de\\s+)?(.+?)(?:\\s+para\\s+(.+))?$")
        )
        for (pattern in patterns) {
            val match = pattern.find(normalized)
            if (match != null) {
                val main = match.groupValues[1].trim()
                val purpose = match.groupValues.getOrNull(2)?.trim().orEmpty()
                if (main.length < 2) continue
                // Si el texto principal es un artista conocido con marcador, dejar que artistCommand lo maneje
                if (normalized.contains("canciones de") || normalized.contains("temas de") ||
                    normalized.contains("musica de") || normalized.contains("artista")) {
                    continue
                }
                val genres = extractGenres(main + " " + purpose)
                val moods = extractMoods(main + " " + purpose)
                val artists = extractArtistsFromWish(main)
                if (genres.isEmpty() && moods.isEmpty() && artists.isEmpty()) continue
                return DjAssistantCommand.Contextual(
                    DjContextualCommand.CreatePlaylist(
                        prompt = raw,
                        artists = artists,
                        genres = genres,
                        moods = moods,
                        limit = extractLimit(normalized, default = 25)
                    )
                )
            }
        }
        return null
    }

    private fun extractGenres(text: String): List<String> {
        val genreMap = mapOf(
            "rock" to "rock", "pop" to "pop", "jazz" to "jazz", "clasica" to "clásica",
            "electronica" to "electrónica", "techno" to "techno", "hip hop" to "hip hop",
            "rap" to "rap", "reggaeton" to "reguetón", "reguetón" to "reguetón",
            "cumbia" to "cumbia", "folk" to "folk", "metal" to "metal", "blues" to "blues",
            "country" to "country", "lounge" to "lounge", "soul" to "soul", "funk" to "funk",
            "disco" to "disco", "balada" to "balada", "merengue" to "merengue"
        )
        return genreMap.keys.filter { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(text) }
            .map { genreMap.getValue(it) }.distinct()
    }

    private fun extractMoods(text: String): List<String> {
        val moodMap = mapOf(
            "tranquilo" to "calm", "tranquila" to "calm", "relajado" to "calm",
            "relajada" to "calm", "chill" to "calm", "suave" to "calm",
            "energetico" to "energetic", "energetica" to "energetic", "intenso" to "energetic",
            "fiesta" to "party", "festivo" to "party", "alegre" to "happy", "feliz" to "happy",
            "triste" to "sad", "estudio" to "study", "concentracion" to "study",
            "concentrada" to "study", "trabajar" to "study", "estudiar" to "study",
            "estudiando" to "study"
        )
        return moodMap.keys.filter { Regex("\\b${Regex.escape(it)}\\b").containsMatchIn(text) }
            .map { moodMap.getValue(it) }.distinct()
    }

    private fun extractArtistsFromWish(text: String): List<String> {
        // texto normalizado (minúsculas): "rock de bad bunny" -> artista "bad bunny"
        val match = Regex("\\b(?:de|del|a|al)\\s+([a-z][a-z\\s]+)$").find(text)
        val artist = match?.groupValues?.get(1)?.trim().orEmpty()
        // No tratar como artista si es solo un género/mood conocido
        val knownWords = setOf("rock", "pop", "jazz", "calm", "party", "study", "happy", "sad", "energetic")
        return artist.takeIf { it.length > 2 && it !in knownWords }?.let { listOf(it) }.orEmpty()
    }

    /* ---------- Ayuda ---------- */

    private fun helpCommand(normalized: String): DjAssistantCommand? {
        val phrases = listOf(
            "ayuda", "que puedes hacer", "que podes hacer", "que haces",
            "comandos", "que comandos", "help", "que puedo decir"
        )
        return if (phrases.any { normalized == it || normalized.contains(it) && normalized.length < 40 }) {
            DjAssistantCommand.Help
        } else null
    }

    /* ---------- Playlists ---------- */

    private fun playlistCommand(raw: String, normalized: String): DjAssistantCommand? {
        // Listar playlists
        if (listOf("mis playlists", "listar playlists", "ver playlists", "mostrame playlists",
                "que playlists", "cuales son mis playlists", "mis listas").any { normalized.contains(it) }) {
            return DjAssistantCommand.ListPlaylists
        }
        // Borrar playlist: "borra playlist X", "elimina la playlist X" (normalized sin acentos)
        val delete = Regex("\\b(?:borra|borrar|elimina|eliminar|quita|quitar|borrame)\\s+(?:la\\s+)?playlist\\s+(.+)$")
            .find(normalized)
        if (delete != null) {
            val name = cleanName(delete.groupValues[1])
            if (name.isNotBlank()) return DjAssistantCommand.DeletePlaylist(name)
        }
        // Renombrar playlist: "renombra playlist X a Y", "cambia nombre de playlist X por Y"
        val rename = Regex("\\b(?:renombra|renombrar|cambia\\s+el\\s+nombre\\s+de|cambia\\s+nombre\\s+de)\\s+(?:la\\s+)?playlist\\s+(.+?)\\s+(?:a|por|como)\\s+(.+)$")
            .find(normalized)
        if (rename != null) {
            val oldName = cleanName(rename.groupValues[1])
            val newName = cleanName(rename.groupValues[2])
            if (oldName.isNotBlank() && newName.isNotBlank()) {
                return DjAssistantCommand.RenamePlaylist(oldName, newName)
            }
        }
        // Abrir/reproducir playlist: "abre playlist X", "reproduce playlist X" (normalized sin acentos)
        val open = Regex("\\b(?:abre|abrir|reproduce|reproducir|pon|pone|ponele|escucha|escuchar)\\s+(?:la\\s+)?playlist\\s+(.+)$")
            .find(normalized)
        if (open != null) {
            val name = cleanName(open.groupValues[1])
            if (name.isNotBlank()) return DjAssistantCommand.OpenPlaylist(name)
        }
        return null
    }

    /* ---------- Favoritos ---------- */

    private fun favoriteCommand(normalized: String): DjAssistantCommand? {
        val add = Regex(
            "\\b(?:agreg|guard|marca)\\w*\\s+(?:esto|esto a|la cancion|la cancio|esta|esto en|en)?\\s*(?:a|en)?\\s*favorit"
        )
        val remove = Regex(
            "\\b(?:quit|saca|sacar|elimina)\\w*\\s+(?:de|del)?\\s*favorit"
        )
        val simplePhrases = listOf("me gusta esta", "no me gusta esta", "es favorito")
        return when {
            add.containsMatchIn(normalized) || simplePhrases.any { normalized.contains(it) && !normalized.contains("no me gusta") } ->
                DjAssistantCommand.FavoriteToggle
            remove.containsMatchIn(normalized) || normalized.contains("no me gusta esta") ->
                DjAssistantCommand.FavoriteToggle
            else -> null
        }
    }

    /* ---------- Cola ---------- */

    private fun queueCommand(normalized: String): DjAssistantCommand? {
        if (listOf("ver la cola", "mostrar cola", "que hay en la cola", "cola actual",
                "ver cola", "mostrame la cola").any { normalized.contains(it) }) {
            return DjAssistantCommand.QueueList
        }
        if (listOf("limpiar cola", "vacia la cola", "vaciar cola", "borra la cola",
                "limpiar la cola", "quita todo de la cola", "limpia la cola", "limpia cola",
                "vacia cola", "borra cola").any { normalized.contains(it) }) {
            return DjAssistantCommand.QueueClear
        }
        return null
    }

    /* ---------- Estadísticas ---------- */

    private fun statsCommand(normalized: String): DjAssistantCommand? {
        // Tops
        if (listOf("artista favorito", "artistas mas escuchados", "mis artistas favoritos",
                "top artistas", "quien es mi artista").any { normalized.contains(it) }) {
            return DjAssistantCommand.TopArtists
        }
        if (listOf("cancion favorita", "canciones mas escuchadas", "mis canciones favoritas",
                "top canciones", "cual es mi cancion").any { normalized.contains(it) }) {
            return DjAssistantCommand.TopSongs
        }
        if (listOf("genero favorito", "generos mas escuchados", "mis generos favoritos",
                "top generos", "que genero escucho").any { normalized.contains(it) }) {
            return DjAssistantCommand.TopGenres
        }
        // Períodos
        val period = when {
            listOf("hoy", "el dia de hoy", "en el dia").any { normalized.contains(it) } -> DjStatsPeriod.TODAY
            listOf("esta semana", "la semana", "ultima semana", "semana pasada").any { normalized.contains(it) } -> DjStatsPeriod.WEEK
            listOf("este mes", "el mes", "ultimo mes", "mes pasado").any { normalized.contains(it) } -> DjStatsPeriod.MONTH
            listOf("este ano", "el ano", "ultimo ano", "ano pasado").any { normalized.contains(it) } -> DjStatsPeriod.YEAR
            listOf("todas mis estadisticas", "historial completo", "desde siempre", "total").any { normalized.contains(it) } -> DjStatsPeriod.ALL
            else -> null
        }
        if (period != null && (
                normalized.contains("escuche") ||
                normalized.contains("cuanto") ||
                normalized.contains("estadistica") || normalized.contains("minutos") ||
                normalized.contains("canciones") || normalized.contains("tiempo")
            )) {
            return DjAssistantCommand.StatsPeriod(period)
        }
        return null
    }

    /* ---------- Búsqueda ---------- */

    private fun searchCommand(raw: String, normalized: String): DjAssistantCommand? {
        val patterns = listOf(
            Regex("\\b(?:busca|buscar|recuerda|encuentra|encontrar|encontra)\\s+(?:la\\s+)?cancion\\s+(.+)$"),
            Regex("\\b(?:busca|buscar|encuentra|encontrar|encontra)\\s+(?:al\\s+)?artista\\s+(.+)$"),
            Regex("\\b(?:busca|buscar|encuentra|encontrar|encontra)\\s+(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(normalized)
            if (match != null) {
                val query = cleanName(match.groupValues[1])
                if (query.length >= 2) {
                    return DjAssistantCommand.Search(query.take(200))
                }
            }
        }
        return null
    }

    /* ---------- Artista ---------- */

    private fun artistCommand(raw: String, normalized: String): DjAssistantCommand? {
        // "dame canciones de X", "dame temas de X", "canciones de X"
        val patterns = listOf(
            Regex("\\b(?:dame|darme|quiero|quiere|pon|pone|ponele|reproduce|escucha|escuchar)\\s+(?:\\d{1,3}\\s+|[\\p{L}]+\\s+)?(?:unas?\\s+)?(?:canciones|temas|musica|pistas)\\s+(?:de|del|de la|de los|de las)\\s+(.+)$"),
            Regex("\\b(?:canciones|temas|musica|pistas)\\s+(?:de|del|de la|de los|de las)\\s+(.+)$"),
            Regex("\\b(?:pon|pone|ponele|reproduce|escucha)\\s+(?:al|la|los|las|a)\\s+(.+)$"),
            Regex("\\b(?:quiero|necesito|dame|darme)\\s+(?:escuchar\\s+)?(?:al|la|los|las|a)\\s+(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(normalized)
            if (match != null) {
                val artist = cleanArtistName(match.groupValues[1])
                if (artist.isNotBlank() && artist.length > 1) {
                    val limit = extractLimit(normalized, default = 10)
                    return DjAssistantCommand.PlayArtist(artist, limit)
                }
            }
        }
        return null
    }

    /* ---------- Renombrar canción actual ---------- */

    private fun renameCommand(normalized: String): DjAssistantCommand? {
        // normalized sin acentos: "renombra esta canción a X" -> "renombra esta cancion a x"
        val patterns = listOf(
            Regex("\\b(?:renombra|renombrar)\\s+(?:la\\s+)?(?:cancion|archivo|tema|pista)(?:\\s+actual|\\s+de\\s+esta|\\s+de\\s+este)?\\s+(?:a|como)\\s+(.+)$"),
            Regex("\\b(?:renombra|renombrar)\\s+(?:esta|este)\\s+(?:cancion|archivo|tema|pista)\\s+(?:a|como)\\s+(.+)$"),
            Regex("\\b(?:cambia|cambiar|cambia\\s+el\\s+nombre|cambiar\\s+el\\s+nombre|cambia\\s+nombre|cambiar\\s+nombre|ponle\\s+nombre)\\s+(?:el\\s+nombre\\s+)?(?:de\\s+)?(?:la\\s+)?(?:cancion|archivo|tema|pista)?(?:\\s+actual|\\s+de\\s+esta)?\\s*(?:a|como)\\s+(.+)$")
        )
        for (pattern in patterns) {
            val match = pattern.find(normalized)
            if (match != null) {
                val newName = cleanName(match.groupValues[1])
                if (newName.length >= 2) {
                    return DjAssistantCommand.RenameCurrent(newName)
                }
            }
        }
        return null
    }

    /* ---------- Modos explícitos ---------- */

    private fun modeCommand(normalized: String): DjAssistantCommand? {
        // Shuffle on/off
        val shuffleOn = listOf("activa el aleatorio", "activar aleatorio", "modo aleatorio activado",
            "shuffle on", "activa shuffle", "aleatorio activado")
        val shuffleOff = listOf("desactiva el aleatorio", "desactivar aleatorio", "modo aleatorio desactivado",
            "shuffle off", "desactiva shuffle", "aleatorio desactivado", "quitar aleatorio")
        // Off primero: "desactiva el aleatorio" contiene el substring "activa el aleatorio"
        if (shuffleOff.any { normalized.contains(it) }) return DjAssistantCommand.ShuffleMode(false)
        if (shuffleOn.any { normalized.contains(it) }) return DjAssistantCommand.ShuffleMode(true)

        // Repeat
        if (listOf("repetir todo", "repeat all", "repetir todos", "repetir la cola").any { normalized.contains(it) }) {
            return DjAssistantCommand.RepeatMode(DjRepeatMode.ALL)
        }
        if (listOf("repetir una", "repeat one", "repetir una cancion", "repetir esta").any { normalized.contains(it) }) {
            return DjAssistantCommand.RepeatMode(DjRepeatMode.ONE)
        }
        if (listOf("desactiva repetir", "desactivar repetir", "no repetir", "repeat off",
                "quitar repetir", "desactiva repeat").any { normalized.contains(it) }) {
            return DjAssistantCommand.RepeatMode(DjRepeatMode.OFF)
        }
        return null
    }

    /* ---------- Utilidades ---------- */

    private fun extractLimit(normalized: String, default: Int): Int {
        val numeric = Regex("\\b(\\d{1,3})\\s+(?:canciones|temas|pistas)\\b").find(normalized)
            ?.groupValues?.get(1)?.toIntOrNull()
        if (numeric != null) return numeric.coerceIn(1, 100)
        val word = Regex("\\b(\\p{L}+)\\s+(?:canciones|temas|pistas)\\b").find(normalized)
            ?.groupValues?.get(1)
        return word?.let { numberWords[it] }?.coerceIn(1, 100) ?: default
    }

    private fun cleanName(raw: String): String =
        raw.replace(Regex("\\s+(?:por favor|porfa|necesito que).*$"), "")
            .replace(Regex("^(?:al|la|las|el|los|la|a|de|del)\\s+"), "")
            .trim { it in " .,:;!?-" }
            .take(120)

    private fun cleanArtistName(raw: String): String =
        raw.replace(Regex("\\s+(?:por favor|porfa|para|con|una|un)\\s+(?:playlist|sesion|canciones).*$"), "")
            .replace(Regex("\\s+(?:por favor|porfa).*$"), "")
            .trim { it in " .,:;!?-" }
            .take(120)

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
