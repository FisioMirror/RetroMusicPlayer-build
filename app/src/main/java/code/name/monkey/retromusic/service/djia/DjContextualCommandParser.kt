package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

sealed interface DjContextualCommand {
    data class PlayArtists(val artists: List<String>, val limit: Int) : DjContextualCommand
    data class CreatePlaylist(
        val prompt: String,
        val artists: List<String>,
        val genres: List<String>,
        val moods: List<String>,
        val limit: Int
    ) : DjContextualCommand
}

object DjContextualCommandParser {
    private val genres = mapOf(
        "balada" to "balada",
        "baladas" to "balada",
        "merengue" to "merengue",
        "zongo" to "zongo",
        "rock" to "rock",
        "pop" to "pop",
        "jazz" to "jazz",
        "clasica" to "clásica",
        "electronica" to "electrónica",
        "techno" to "techno",
        "hip hop" to "hip hop",
        "rap" to "rap",
        "reggaeton" to "reguetón",
        "cumbia" to "cumbia",
        "folk" to "folk",
        "metal" to "metal",
        "blues" to "blues",
        "country" to "country",
        "lounge" to "lounge",
        "soul" to "soul",
        "funk" to "funk",
        "disco" to "disco"
    )
    private val moods = mapOf(
        "tranquilo" to "calm",
        "tranquila" to "calm",
        "relajado" to "calm",
        "relajada" to "calm",
        "chill" to "calm",
        "energetico" to "energetic",
        "energetica" to "energetic",
        "intenso" to "energetic",
        "intensa" to "energetic",
        "fiesta" to "party",
        "festivo" to "party",
        "festiva" to "party",
        "estudio" to "study",
        "concentracion" to "study",
        "feliz" to "happy",
        "alegre" to "happy",
        "triste" to "sad"
    )
    private val numberWords = mapOf(
        "una" to 1,
        "uno" to 1,
        "dos" to 2,
        "tres" to 3,
        "cuatro" to 4,
        "cinco" to 5,
        "seis" to 6,
        "siete" to 7,
        "ocho" to 8,
        "nueve" to 9,
        "diez" to 10,
        "once" to 11,
        "doce" to 12,
        "trece" to 13,
        "catorce" to 14,
        "quince" to 15,
        "veinte" to 20,
        "treinta" to 30
    )
    private val trailingNoise = Regex(
        "\\s+(?:por favor|porfa|necesito que|quita esos ruidos|ignora el resto).*$"
    )

    fun parse(raw: String): DjContextualCommand? {
        val text = raw.trim()
        if (text.isBlank()) return null
        val normalized = normalize(text)
        if (normalized.contains("playlist") && normalized.containsPlaylistVerb()) {
            return parsePlaylist(text, normalized)
        }
        if (normalized.contains("sesion") && normalized.containsSessionVerb()) {
            return parseSession(normalized)
        }
        return parsePlayback(normalized)
    }

    private fun parsePlaylist(raw: String, normalized: String): DjContextualCommand? {
        val artists = extractArtists(normalized, playlist = true)
        val requestedGenres = genres.keys.filter { normalized.containsWord(it) }.map { genres.getValue(it) }
        val requestedMoods = moods.keys.filter { normalized.containsWord(it) }.map { moods.getValue(it) }
        if (artists.isEmpty() && requestedGenres.isEmpty() && requestedMoods.isEmpty()) return null
        return DjContextualCommand.CreatePlaylist(
            prompt = raw,
            artists = artists,
            genres = requestedGenres.distinct(),
            moods = requestedMoods.distinct(),
            limit = extractLimit(normalized, default = 25)
        )
    }

    private fun parseSession(normalized: String): DjContextualCommand? {
        val match = Regex("\\bsesion\\b.*?\\b(?:canciones?|temas?)\\s+(?:de|del|con)\\s+(.+)$")
            .find(normalized)
            ?: Regex("\\bsesion\\b.*\\b(?:de|del|con|para)\\s+(.+)$").find(normalized)
            ?: return null
        val artists = cleanArtists(match.groupValues[1])
        if (artists.isEmpty()) return null
        return DjContextualCommand.PlayArtists(artists, extractLimit(normalized, default = 25))
    }

    private fun parsePlayback(normalized: String): DjContextualCommand? {
        if (!Regex("\\b(?:reproduc|escuch|pon|pas[ae])").containsMatchIn(normalized)) return null
        val match = Regex(
            "\\b(?:canciones?|temas?|musica|pistas?)\\s+(?:de|del|de la|de los|de las)\\s+(.+)$"
        ).find(normalized) ?: Regex("\\b(?:artistas?)\\s+(?:de|del)?\\s*(.+)$").find(normalized) ?: return null
        val artists = cleanArtists(match.groupValues[1])
        if (artists.isEmpty()) return null
        return DjContextualCommand.PlayArtists(artists, extractLimit(normalized, default = 10))
    }

    private fun extractArtists(normalized: String, playlist: Boolean): List<String> {
        val colon = Regex("\\bartistas?\\s*:\\s*(.+)$").find(normalized)
        if (colon != null) return cleanArtists(colon.groupValues[1])
        if (!playlist) return emptyList()
        val marker = Regex("\\b(?:artistas?|generos?|estilos?|vibras?)\\s+(?:de|del|con)\\s+(.+)$")
            .find(normalized) ?: return emptyList()
        val value = marker.groupValues[1]
        if (marker.value.contains("genero") || marker.value.contains("estilo") || marker.value.contains("vibra")) {
            return emptyList()
        }
        return cleanArtists(value)
    }

    private fun cleanArtists(raw: String): List<String> {
        val cleaned = raw.replace(trailingNoise, "")
            .replace(Regex("\\b(?:para|con)\\s+(?:una|un)\\s+(?:playlist|sesion).*$"), "")
            .trim { it in " .,:;!-" }
        if (cleaned.isBlank()) return emptyList()
        return cleaned.split(Regex("\\s*(?:,|\\by\\b|\\be\\b|\\band\\b)\\s*"))
            .map { it.trim { char -> char in " .,:;!-" } }
            .filter { it.isNotBlank() && it.length > 1 && it !in setOf("favor", "porfa", "por") }
            .distinct()
    }

    private fun extractLimit(normalized: String, default: Int): Int {
        val numeric = Regex("\\b(\\d{1,3})\\s+(?:canciones?|temas?|pistas?|cancioness?)\\b")
            .find(normalized)?.groupValues?.get(1)?.toIntOrNull()
        if (numeric != null) return numeric.coerceIn(1, 100)
        val word = Regex("\\b(\\p{L}+)\\s+(?:canciones?|temas?|pistas?)\\b")
            .find(normalized)?.groupValues?.get(1)
        return word?.let { numberWords[it] }?.coerceIn(1, 100) ?: default
    }

    private fun String.containsPlaylistVerb(): Boolean =
        Regex("\\b(?:haz|haceme|crea|crear|genera|arm[aá]|arme|prepara|preparar|mezcla|mezclar)\\b")
            .containsMatchIn(this)

    private fun String.containsSessionVerb(): Boolean =
        Regex("\\b(?:haz|haceme|crea|crear|genera|arm[aá]|arme|prepara|inicia|iniciar)\\b")
            .containsMatchIn(this)

    private fun String.containsWord(word: String): Boolean =
        Regex("\\b${Regex.escape(word)}\\b").containsMatchIn(this)

    private fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^a-z0-9:,]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
