package code.name.monkey.retromusic.lyrics.provider

/**
 * N5 — Helper de romanización para letras en japonés/coreano/chino.
 *
 * Detecta si un texto contiene escritura no latina (CJK, hangul, etc.) y provee
 * utilidades para mostrar la romanización junto al original. Lógica 100 % pura.
 *
 * El dato de romanización (`romalrc` de NetEase) ya viaja en [LyricsCandidate.romanized]
 * y [ResolvedLyrics.romanized]; este helper resuelve la lógica de presentación.
 */
object RomanizationHelper {

    /** Resultado del análisis de escritura de un texto. */
    data class ScriptAnalysis(
        val hasJapanese: Boolean,      // Kanji, hiragana, katakana
        val hasKorean: Boolean,        // Hangul
        val hasChinese: Boolean,       // Han (común a japonés/chino)
        val hasCyrillic: Boolean,      // Cirílico
        val hasArabic: Boolean,        // Árabe
        val hasGreek: Boolean,         // Griego
        val hasHebrew: Boolean,        // Hebreo
        val isPurelyLatin: Boolean,    // Solo caracteres latinos
        val dominantScript: String     // "ja", "ko", "zh", "ru", "ar", "el", "he", "la", "mixed"
    )

    /**
     * Analiza el sistema de escritura predominante de un texto.
     *
     * @param text Texto a analizar.
     * @return Análisis de scripts detectados.
     */
    fun analyzeScript(text: String?): ScriptAnalysis {
        if (text.isNullOrBlank()) {
            return ScriptAnalysis(false, false, false, false, false, false, false, true, "la")
        }

        var hasJapanese = false
        var hasKorean = false
        var hasChinese = false
        var hasCyrillic = false
        var hasArabic = false
        var hasGreek = false
        var hasHebrew = false
        var latinCount = 0
        var cjkCount = 0
        var hangulCount = 0
        var otherCount = 0

        for (char in text) {
            val code = char.code
            when {
                // Hiragana: U+3040–U+309F
                code in 0x3040..0x309F -> { hasJapanese = true; cjkCount++ }
                // Katakana: U+30A0–U+30FF
                code in 0x30A0..0x30FF -> { hasJapanese = true; cjkCount++ }
                // Kanji/CJK Unificado: U+4E00–U+9FFF
                code in 0x4E00..0x9FFF -> { hasChinese = true; cjkCount++ }
                // Hangul Syllables: U+AC00–U+D7AF
                code in 0xAC00..0xD7AF -> { hasKorean = true; hangulCount++ }
                // Hangul Jamo: U+1100–U+11FF
                code in 0x1100..0x11FF -> { hasKorean = true; hangulCount++ }
                // Cirílico: U+0400–U+04FF
                code in 0x0400..0x04FF -> { hasCyrillic = true; otherCount++ }
                // Árabe: U+0600–U+06FF
                code in 0x0600..0x06FF -> { hasArabic = true; otherCount++ }
                // Griego: U+0370–U+03FF
                code in 0x0370..0x03FF -> { hasGreek = true; otherCount++ }
                // Hebreo: U+0590–U+05FF
                code in 0x0590..0x05FF -> { hasHebrew = true; otherCount++ }
                // Latín básico y extendido
                code in 0x0020..0x007F || code in 0x00A0..0x024F -> latinCount++
                // Otros (números, puntuación, etc.)
                else -> { /* ignorado */ }
            }
        }

        val totalScriptChars = latinCount + cjkCount + hangulCount + otherCount
        val isPurelyLatin = totalScriptChars > 0 && cjkCount == 0 && hangulCount == 0 && otherCount == 0

        val dominantScript = when {
            hangulCount > cjkCount && hangulCount > otherCount -> "ko"
            cjkCount > 0 && hasJapanese && !hasChinese -> "ja"
            cjkCount > 0 && hasChinese && !hasJapanese -> "zh"
            cjkCount > 0 && hasJapanese && hasChinese -> "ja" // Kanji es japonés por defecto
            cjkCount > 0 -> "zh"
            hasCyrillic -> "ru"
            hasArabic -> "ar"
            hasGreek -> "el"
            hasHebrew -> "he"
            latinCount > 0 -> "la"
            else -> "unknown"
        }

        return ScriptAnalysis(
            hasJapanese = hasJapanese,
            hasKorean = hasKorean,
            hasChinese = hasChinese,
            hasCyrillic = hasCyrillic,
            hasArabic = hasArabic,
            hasGreek = hasGreek,
            hasHebrew = hasHebrew,
            isPurelyLatin = isPurelyLatin,
            dominantScript = dominantScript
        )
    }

    /**
     * Determina si un texto necesita romanización.
     *
     * @param text Texto a analizar.
     * @return true si contiene scripts que típicamente requieren romanización.
     */
    fun needsRomanization(text: String?): Boolean {
        val analysis = analyzeScript(text)
        return analysis.hasJapanese || analysis.hasKorean || analysis.hasChinese ||
            analysis.hasCyrillic || analysis.hasArabic || analysis.hasGreek || analysis.hasHebrew
    }

    /**
     * Combina original y romanización para mostrar en UI.
     *
     * @param original Texto original (puede ser no latino).
     * @param romanized Romanización (puede ser null).
     * @param separator Separador entre original y romanización.
     * @return Texto formateado para mostrar, o solo el original si no hay romanización.
     */
    fun formatForDisplay(
        original: String?,
        romanized: String?,
        separator: String = "  |  "
    ): String {
        if (original.isNullOrBlank()) return romanized.orEmpty()
        if (romanized.isNullOrBlank()) return original
        if (original == romanized) return original
        return "$original$separator$romanized"
    }

    /**
     * Extrae solo la parte romanizada de un texto combinado.
     *
     * @param combined Texto combinado con separador.
     * @param separator Separador usado.
     * @return Parte romanizada, o null si no hay.
     */
    fun extractRomanized(combined: String?, separator: String = "  |  "): String? {
        if (combined.isNullOrBlank()) return null
        val parts = combined.split(separator)
        return parts.getOrNull(1)?.trim()
    }

    /**
     * Determina el idioma probable de un texto basado en su script.
     *
     * @param text Texto a analizar.
     * @return Código de idioma ISO 639-1 probable, o "" si es indeterminado.
     */
    fun detectLanguage(text: String?): String {
        val analysis = analyzeScript(text)
        return when (analysis.dominantScript) {
            "ja" -> "ja"
            "ko" -> "ko"
            "zh" -> "zh"
            "ru" -> "ru"
            "ar" -> "ar"
            "el" -> "el"
            "he" -> "he"
            "la" -> "" // Latino es ambiguo: podría ser cualquier idioma occidental
            else -> ""
        }
    }

    fun mergePlain(original: String?, romanized: String?): String {
        if (original.isNullOrBlank() || romanized.isNullOrBlank() || !needsRomanization(original)) {
            return original.orEmpty()
        }
        val timeTag = Regex("""^\[[^\]]+]""")
        val romanizedLines = romanized.lines().mapNotNull { line ->
            val trimmed = line.trim()
            trimmed.removePrefix(timeTag.find(trimmed)?.value.orEmpty()).trim()
        }.filter { it.isNotBlank() }
        val originalLines = original.lines()
        if (originalLines.count { it.isNotBlank() } != romanizedLines.size) return original

        var romanizedIndex = 0
        return originalLines.joinToString("\n") { line ->
            if (line.isBlank()) {
                line
            } else {
                formatForDisplay(line, romanizedLines[romanizedIndex++])
            }
        }
    }

    /**
     * Valida que una romanización sea consistente con el original.
     *
     * @param original Texto original.
     * @param romanized Romanización propuesta.
     * @return true si la romanización parece válida (mismo número aproximado de sílabas/palabras).
     */
    fun isValidRomanization(original: String?, romanized: String?): Boolean {
        if (original.isNullOrBlank() || romanized.isNullOrBlank()) return false
        if (original == romanized) return true // No es romanización, es idéntico

        val originalWords = original.split(Regex("\\s+")).filter { it.isNotBlank() }
        val romanizedWords = romanized.split(Regex("\\s+")).filter { it.isNotBlank() }

        // Heurística: la romanización debería tener un número de palabras similar
        // (para japonés/coreano, cada carácter suele ser una sílaba)
        val analysis = analyzeScript(original)
        return when {
            analysis.hasJapanese || analysis.hasKorean -> {
                // Para CJK, comparar cantidad de caracteres (no palabras)
                val origChars = original.length
                val romChars = romanized.length
                val ratio = romChars.toDouble() / origChars.toDouble()
                ratio in 0.3..3.0 // Tolerancia amplia
            }
            else -> {
                val ratio = romanizedWords.size.toDouble() / originalWords.size.toDouble()
                ratio in 0.5..2.0
            }
        }
    }
}
