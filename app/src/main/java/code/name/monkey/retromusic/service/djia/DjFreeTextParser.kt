package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

/**
 * N10 — Parser de pedidos libres en lenguaje natural para el DJ asistente.
 *
 * Convierte frases como "una hora para estudiar", "música tranquila por 30 minutos" o
 * "rock de los 80 con bpm 100 a 120" en [DjIaEngine.MixRules] tipadas.
 *
 * 100 % local, sin red ni Android. Nunca lanza excepciones: texto irreconocible → null.
 * No reemplaza [DjVoiceCommands]: ese maneja comandos explícitos (pausa, volumen, siguiente);
 * este.parser maneja requests descriptivas de sesión (duración, mood, género, época, BPM).
 */
object DjFreeTextParser {

    /** Resultado del parseo: reglas aplicadas + resumen legible para la UI. */
    data class Result(
        val rules: DjIaEngine.MixRules,
        val summary: String,
        val appliedFields: List<String>
    )

    private data class Duration(val minutes: Int)
    private data class MoodMatch(val mood: DjIaEngine.Mood, val energy: Float, val label: String)

    private val durationPatterns = listOf(
        Regex("(\\d+)\\s*(?:hora|horas|hr|hrs|h)\\b", RegexOption.IGNORE_CASE),
        Regex("(\\d+)\\s*(?:minuto|minutos|min|mins|m)\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(una|un|una)\\s+hora\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(una|un)\\s+hora\\b", RegexOption.IGNORE_CASE),
        Regex("\\bmedia\\s+hora\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(30|treinta)\\s+minutos?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(45|cuarenta y cinco)\\s+minutos?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(60|sesenta)\\s+minutos?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(90|noventa)\\s+minutos?\\b", RegexOption.IGNORE_CASE),
        Regex("\\b(120|dos\\s+horas|2\\s+horas)\\b", RegexOption.IGNORE_CASE)
    )

    private val moodMatches = listOf(
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "tranquilo"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "tranquila"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.25f, "relajado"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.25f, "relajada"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "relajante"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.15f, "suave"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "chill"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "acústico"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "acústica"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "acustico"),
        MoodMatch(DjIaEngine.Mood.CALM, 0.2f, "acustica"),
        MoodMatch(DjIaEngine.Mood.SAD, 0.35f, "triste"),
        MoodMatch(DjIaEngine.Mood.SAD, 0.35f, "melancólico"),
        MoodMatch(DjIaEngine.Mood.SAD, 0.35f, "melancólica"),
        MoodMatch(DjIaEngine.Mood.SAD, 0.35f, "melancolico"),
        MoodMatch(DjIaEngine.Mood.SAD, 0.35f, "melancolica"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.65f, "alegre"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.65f, "feliz"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.65f, "animado"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.65f, "animada"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.65f, "fiesta"),
        MoodMatch(DjIaEngine.Mood.HAPPY, 0.7f, "baile"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "energético"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "energética"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "energetico"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "energica"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "enérgica"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "energetica"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.9f, "intenso"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.9f, "intensa"),
        MoodMatch(DjIaEngine.Mood.ENERGETIC, 0.85f, "fuerte"),
        MoodMatch(DjIaEngine.Mood.AGGRESSIVE, 0.95f, "agresivo"),
        MoodMatch(DjIaEngine.Mood.AGGRESSIVE, 0.95f, "agresiva"),
        MoodMatch(DjIaEngine.Mood.AGGRESSIVE, 0.95f, "rock"),
        MoodMatch(DjIaEngine.Mood.AGGRESSIVE, 0.9f, "metal"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "romántico"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "romántica"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "romantico"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "romantica"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "amor"),
        MoodMatch(DjIaEngine.Mood.ROMANTIC, 0.6f, "romance")
    )

    private val studyMatches = listOf(
        "estudiar", "estudio", "concentración", "concentracion", "trabajar",
        "focus", "enfoque", "lectura", "leer"
    )

    private val genreKeywords = mapOf(
        "rock" to "Rock",
        "pop" to "Pop",
        "jazz" to "Jazz",
        "blues" to "Blues",
        "clásica" to "Classical",
        "clasica" to "Classical",
        "clásica" to "Classical",
        "electrónica" to "Electronic",
        "electronica" to "Electronic",
        "techno" to "Techno",
        "house" to "House",
        "hip hop" to "Hip Hop",
        "hiphop" to "Hip Hop",
        "rap" to "Rap",
        "reggaetón" to "Reggaetón",
        "reggaeton" to "Reggaetón",
        "country" to "Country",
        "folk" to "Folk",
        "metal" to "Metal",
        "punk" to "Punk",
        "indie" to "Indie",
        "alternativo" to "Alternative",
        "alternativa" to "Alternative",
        "r&b" to "R&B",
        "soul" to "Soul",
        "funk" to "Funk",
        "disco" to "Disco",
        "salsa" to "Salsa",
        "merengue" to "Merengue",
        "bachata" to "Bachata",
        "cumbia" to "Cumbia",
        "tropical" to "Tropical",
        "latino" to "Latin",
        "latina" to "Latin",
        "español" to "Spanish",
        "espanol" to "Spanish",
        "inglés" to "English",
        "ingles" to "English",
        "francés" to "French",
        "frances" to "French",
        "alemán" to "German",
        "aleman" to "German",
        "italiano" to "Italian",
        "japonés" to "Japanese",
        "japones" to "Japanese",
        "coreano" to "Korean",
        "k-pop" to "K-Pop",
        "kpop" to "K-Pop"
    )

    private val decadePatterns = listOf(
        Regex("años?\\s*(?:80|ochenta)\\b", RegexOption.IGNORE_CASE) to 1980,
        Regex("años?\\s*(?:90|noventa)\\b", RegexOption.IGNORE_CASE) to 1990,
        Regex("años?\\s*(?:2000|dos mil)\\b", RegexOption.IGNORE_CASE) to 2000,
        Regex("años?\\s*(?:2010|diez)\\b", RegexOption.IGNORE_CASE) to 2010,
        Regex("años?\\s*(?:2020|veinte)\\b", RegexOption.IGNORE_CASE) to 2020,
        Regex("\\b80s?\\b", RegexOption.IGNORE_CASE) to 1980,
        Regex("\\b90s?\\b", RegexOption.IGNORE_CASE) to 1990,
        Regex("\\b2000s?\\b", RegexOption.IGNORE_CASE) to 2000,
        Regex("\\b2010s?\\b", RegexOption.IGNORE_CASE) to 2010,
        Regex("\\b2020s?\\b", RegexOption.IGNORE_CASE) to 2020,
        Regex("\\bretro\\b", RegexOption.IGNORE_CASE) to 1980,
        Regex("\\bclásico\\b|\\bclasico\\b|\\bviejo\\b|\\bantiguo\\b", RegexOption.IGNORE_CASE) to 1980
    )

    private val bpmRangePattern = Regex(
        "bpm\\s*(?:de\\s*)?(\\d+)\\s*(?:a|hasta|–|-)\\s*(\\d+)",
        RegexOption.IGNORE_CASE
    )
    private val bpmSinglePattern = Regex("bpm\\s*(?:de\\s*)?(\\d+)\\b", RegexOption.IGNORE_CASE)

    private val languagePatterns = mapOf(
        "español" to "es", "espanol" to "es", "spanish" to "es",
        "inglés" to "en", "ingles" to "en", "english" to "en",
        "francés" to "fr", "frances" to "fr", "french" to "fr",
        "alemán" to "de", "aleman" to "de", "german" to "de",
        "italiano" to "it", "italian" to "it",
        "japonés" to "ja", "japones" to "ja", "japanese" to "ja",
        "coreano" to "ko", "korean" to "ko",
        "portugués" to "pt", "portugues" to "pt", "portuguese" to "pt"
    )

    /**
     * Parsea texto libre y devuelve [Result] con las reglas aplicadas, o null si no se
     * reconoce ningún campo. Nunca lanza excepción.
     */
    fun parse(text: String): Result? {
        if (text.isBlank()) return null
        val normalized = normalize(text)
        if (normalized.isBlank()) return null

        var rules = DjIaEngine.MixRules()
        val applied = mutableListOf<String>()
        val summaryParts = mutableListOf<String>()
        var matched = false

        // 1. Duración
        parseDuration(normalized)?.let { duration ->
            rules = rules.copy(maxMinutes = duration.minutes)
            applied.add("duración: ${duration.minutes} min")
            summaryParts.add("${duration.minutes} minutos")
            matched = true
        }

        // 2. Mood / energía
        parseMood(normalized)?.let { moodMatch ->
            rules = rules.copy(targetMood = moodMatch.mood, targetEnergy = moodMatch.energy)
            applied.add("mood: ${moodMatch.label}")
            summaryParts.add(moodMatch.label)
            matched = true
        }

        // 2b. Modo estudio (mapea a CALM + baja energía)
        if (studyMatches.any { normalized.contains(it) }) {
            rules = rules.copy(targetMood = DjIaEngine.Mood.CALM, targetEnergy = 0.15f)
            applied.add("modo: estudio")
            summaryParts.add("para estudiar")
            matched = true
        }

        // 3. Género
        parseGenre(normalized)?.let { genre ->
            rules = rules.copy(targetGenre = genre)
            applied.add("género: $genre")
            summaryParts.add(genre)
            matched = true
        }

        // 4. Década / época
        parseDecade(normalized)?.let { decade ->
            rules = rules.copy(targetDecade = decade, throwbacks = true)
            applied.add("década: $decade")
            summaryParts.add("años $decade")
            matched = true
        }

        // 5. BPM
        parseBpm(normalized)?.let { (min, max) ->
            rules = rules.copy(minBpm = min, maxBpm = max)
            applied.add("BPM: $min-$max")
            summaryParts.add("BPM $min a $max")
            matched = true
        }

        // 6. Idioma
        parseLanguage(normalized)?.let { lang ->
            rules = rules.copy(targetLanguage = lang)
            applied.add("idioma: $lang")
            summaryParts.add("en $lang")
            matched = true
        }

        if (!matched) return null

        val summary = if (summaryParts.isEmpty()) "sesión personalizada" else summaryParts.joinToString(", ")
        return Result(rules, summary, applied)
    }

    private fun parseDuration(normalized: String): Duration? {
        // Patrones numéricos primero
        for (regex in durationPatterns.take(2)) {
            val match = regex.find(normalized)
            if (match != null) {
                val value = match.groupValues[1].toIntOrNull() ?: continue
                val isHours = regex.pattern.contains("hora") || regex.pattern.contains("hr") || regex.pattern.contains("\\bh\\b")
                val minutes = if (isHours) value * 60 else value
                return Duration(minutes.coerceIn(1, 600))
            }
        }
        // Patrones de palabras
        if (Regex("\\bmedia\\s+hora\\b").containsMatchIn(normalized)) return Duration(30)
        if (Regex("\\b(una|un)\\s+hora\\b").containsMatchIn(normalized)) return Duration(60)
        if (Regex("\\b(30|treinta)\\s+minutos?\\b").containsMatchIn(normalized)) return Duration(30)
        if (Regex("\\b(45|cuarenta y cinco)\\s+minutos?\\b").containsMatchIn(normalized)) return Duration(45)
        if (Regex("\\b(60|sesenta)\\s+minutos?\\b").containsMatchIn(normalized)) return Duration(60)
        if (Regex("\\b(90|noventa)\\s+minutos?\\b").containsMatchIn(normalized)) return Duration(90)
        if (Regex("\\b(120|dos\\s+horas|2\\s+horas)\\b").containsMatchIn(normalized)) return Duration(120)
        return null
    }

    private fun parseMood(normalized: String): MoodMatch? {
        // Prioridad: frases compuestas primero
        if (listOf("para estudiar", "de estudio", "modo estudio").any { normalized.contains(it) }) {
            return MoodMatch(DjIaEngine.Mood.CALM, 0.15f, "estudio")
        }
        for (match in moodMatches) {
            // normalizar(): quita acentos y pasa a minúsculas, igual que el texto de entrada
            if (normalized.contains(normalize(match.label))) return match
        }
        return null
    }

    private fun parseGenre(normalized: String): String? {
        for ((keyword, genre) in genreKeywords) {
            if (normalized.contains(normalize(keyword))) return genre
        }
        return null
    }

    private fun parseDecade(normalized: String): Int? {
        for ((regex, decade) in decadePatterns) {
            if (regex.containsMatchIn(normalized)) return decade
        }
        return null
    }

    private fun parseBpm(normalized: String): Pair<Int, Int>? {
        val rangeMatch = bpmRangePattern.find(normalized)
        if (rangeMatch != null) {
            val min = rangeMatch.groupValues[1].toIntOrNull()
            val max = rangeMatch.groupValues[2].toIntOrNull()
            if (min != null && max != null && min > 0 && max > 0) {
                return min.coerceAtMost(max) to max.coerceAtLeast(min)
            }
        }
        val singleMatch = bpmSinglePattern.find(normalized)
        if (singleMatch != null) {
            val bpm = singleMatch.groupValues[1].toIntOrNull()
            if (bpm != null && bpm in 40..250) {
                return (bpm - 10).coerceAtLeast(40) to (bpm + 10).coerceAtMost(250)
            }
        }
        return null
    }

    private fun parseLanguage(normalized: String): String? {
        for ((keyword, code) in languagePatterns) {
            if (normalized.contains(normalize(keyword))) return code
        }
        return null
    }

    /** Normaliza: minúsculas, sin diacríticos, espacios colapsados. */
    private fun normalize(text: String): String {
        val lowered = text.lowercase()
        val decomposed = Normalizer.normalize(lowered, Normalizer.Form.NFD)
        val withoutMarks = decomposed.replace(Regex("\\p{M}"), "")
        return withoutMarks.replace(Regex("[^a-z0-9 áéíóúñü\\-–]+"), " ").trim()
    }
}
