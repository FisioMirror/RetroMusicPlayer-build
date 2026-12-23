/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.service.djia

import java.text.Normalizer

/**
 * Detección heurística de idioma para Smart Mix (Plan C, 100% local, sin red).
 *
 * Compara el texto contra stopwords cortas y representativas de cada idioma,
 * sin acentos y en minúsculas. Devuelve el código ISO 639-1 (`"es"`, `"en"`,
 * `"pt"`, `"fr"`, `"it"`, `"de"`) del idioma con más aciertos si supera el umbral
 * mínimo; de lo contrario devuelve `""` (neutral: nunca excluye pistas).
 *
 * Umbrales: al menos [MIN_TOKENS] tokens, al menos [MIN_HITS] aciertos y
 * proporción de aciertos >= [MIN_HIT_RATIO]. Ante empate entre idiomas, devuelve `""`.
 * No usa dependencias externas ni generadores aleatorios: totalmente determinista.
 */
object LanguageHeuristic {

    private const val MIN_TOKENS = 6
    private const val MIN_HITS = 2
    private const val MIN_HIT_RATIO = 0.25f

    /** Stopwords por idioma, sin acentos, minúsculas y listas cortas/representativas. */
    private val STOPWORDS: Map<String, Set<String>> = mapOf(
        "es" to setOf(
            "el", "la", "los", "las", "un", "una", "unos", "unas", "y", "o",
            "que", "en", "de", "del", "al", "a", "por", "con", "para", "como",
            "es", "esta", "esto", "ese", "esa", "mas", "muy", "no", "si", "me",
            "te", "se", "le", "lo", "hay", "ser", "estar", "tener", "hacer",
            "ir", "ver", "dar", "saber", "querer", "poder", "haber"
        ),
        "en" to setOf(
            "the", "a", "an", "and", "or", "but", "in", "on", "at", "to",
            "for", "of", "with", "from", "by", "as", "is", "are", "was", "were",
            "be", "been", "have", "has", "had", "do", "does", "did", "will",
            "would", "could", "should", "can", "must", "it", "its", "you", "your",
            "i", "me", "my", "we", "our", "us", "he", "him", "she", "her",
            "they", "them", "their", "this", "that", "not", "no", "yes",
            "what", "which", "who", "when", "where", "why", "how"
        ),
        "pt" to setOf(
            "o", "a", "os", "as", "um", "uma", "uns", "umas", "e", "ou",
            "que", "em", "de", "do", "da", "dos", "das", "para", "por", "com",
            "como", "esta", "isso", "esse", "mais", "muito", "nao", "sim",
            "me", "te", "se", "lhe", "ha", "ser", "estar", "ter", "fazer",
            "dizer", "ir", "ver", "dar", "saber", "querer", "poder", "haver"
        ),
        "fr" to setOf(
            "le", "la", "les", "un", "une", "des", "et", "ou", "que", "en",
            "de", "du", "au", "a", "par", "avec", "pour", "comme", "est",
            "sont", "etre", "avoir", "ce", "cette", "ces", "mon", "ma",
            "mes", "son", "sa", "ses", "je", "tu", "il", "elle", "nous", "vous",
            "ils", "elles", "ne", "pas", "plus", "tres", "oui", "non",
            "quoi", "qui", "quand", "ou", "comment", "pourquoi", "sur",
            "sans", "vers", "depuis", "pendant"
        ),
        "it" to setOf(
            "il", "lo", "la", "i", "gli", "le", "un", "uno", "una", "e",
            "o", "ma", "che", "in", "di", "da", "a", "con", "per", "su",
            "e", "sono", "essere", "avere", "questo", "quella", "mio", "mia",
            "tuo", "tua", "suo", "sua", "noi", "voi", "loro", "mi", "ti", "si",
            "non", "si", "no", "piu", "molto", "tanto", "bene", "male",
            "cosa", "chi", "quando", "dove", "come", "perche", "gia", "ancora",
            "sempre", "mai", "forse", "anche", "solo", "tutto"
        ),
        "de" to setOf(
            "der", "die", "das", "den", "dem", "des", "ein", "eine", "einen",
            "einem", "einer", "und", "oder", "aber", "in", "von", "zu", "auf",
            "fur", "mit", "aus", "bei", "nach", "vor", "uber", "unter", "ohne",
            "durch", "um", "ist", "sind", "war", "waren", "sein", "haben",
            "hatte", "werden", "wird", "wurde", "ich", "du", "er", "sie", "es",
            "wir", "ihr", "mich", "dich", "ihn", "uns", "euch", "ihnen", "mir",
            "dir", "ihm", "mein", "meine", "dein", "deine", "sein", "seine",
            "nicht", "nein", "ja", "was", "wer", "wann", "wo", "wie", "warum",
            "auch", "nur", "sehr", "gut", "schlecht", "immer", "nie", "vielleicht",
            "schon", "noch", "jetzt", "hier", "dort", "da", "dann", "weil",
            "obwohl", "wenn", "bis", "seit", "so", "also"
        )
    )

    /** Tokens: solo letras; se normalizan con NFD para quitar diacríticos antes de hacer match. */
    private val TOKEN_REGEX = Regex("[a-z]+")
    private val DIACRITICS = Regex("\\p{Mn}+")

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .lowercase()

    private fun tokensOf(text: String): List<String> =
        TOKEN_REGEX.findAll(normalize(text)).map { it.value }.toList()

    /**
     * Detecta el idioma de [text].
     *
     * @return código ISO 639-1 o `""` si no hay evidencia suficiente:
     * texto muy corto, basura, mezcla sin mayoría clara o empate entre idiomas.
     */
    fun detect(text: String): String {
        val tokens = tokensOf(text)
        if (tokens.size < MIN_TOKENS) return ""

        val counts = STOPWORDS.mapValues { (_, words) ->
            tokens.count { it in words }
        }

        val maxHits = counts.values.maxOrNull() ?: 0
        if (maxHits < MIN_HITS) return ""
        if (maxHits.toFloat() / tokens.size < MIN_HIT_RATIO) return ""

        val winners = counts.entries.filter { it.value == maxHits }.map { it.key }
        return if (winners.size == 1) winners.first() else ""
    }
}
