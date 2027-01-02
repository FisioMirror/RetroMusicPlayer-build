/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.tagclean

import java.util.Locale

/**
 * A1 — Motor puro de limpieza de títulos (sin Android, testeable con JUnit).
 *
 * Reglas conservadoras, heredadas de `TitleCleaner` y ampliadas:
 *  - entre paréntesis/corchetes/llaves se quita cualquiera de los marcadores activos, al final;
 *  - con separador (`-`, `–`, `—`, `|`) se quita el marcador final;
 *  - sin separador sólo se quitan indicadores técnicos inequívocos (HD, HQ, 4K, 320K, kbps);
 *  - marcadores «prefijables» (Nightcore, 8D, Slowed) también al inicio: «Nightcore - Tema»;
 *  - «feat.» se conserva, se quita o se mueve al artista según [FeatMode];
 *  - si el título contiene una excepción del usuario no se toca;
 *  - si la limpieza dejaría el título vacío, se devuelve el original.
 *
 * Referencias de diseño: los «plugins» de limpieza de beets (`ftintitle`, MIT) y las
 * «Tagger Scripts» de MusicBrainz Picard (GPL-2.0+). No se copió código: sólo la idea de
 * separar «feat.» del título y mover el invitado al artista sin duplicarlo.
 */
object TitleCleanEngine {

    /** Marcadores históricos, siempre activos (los mismos que tenía `TitleCleaner`). */
    private const val LEGACY_TAG =
        "official\\s+(?:music\\s+)?video|official\\s+lyric\\s+video|official\\s+audio" +
            "|lyric\\s+video|music\\s+video|visualizer|videoclip\\s+oficial|video\\s+oficial" +
            "|audio\\s+oficial|letra\\s+oficial|lyrics|letra|audio|hd|hq|4k|8k" +
            "|\\d{2,3}\\s?kbps|\\d{3}\\s?k"

    /** Sin separador sólo lo técnico inequívoco (evita recortar «Mi Audio», «La Letra», etc.). */
    private const val SAFE_TAG = "(?:hd|hq|4k|8k|\\d{2,3}\\s?kbps|\\d{3}\\s?k)"

    private const val OPEN = "[\\(\\[\\{]"
    private const val CLOSE = "[\\)\\]\\}]"
    private const val FEAT_WORD = "(?:feat\\.?|ft\\.|featuring|con\\s+la\\s+participaci[oó]n\\s+de)"

    private val TRAILING = Regex("\\s+$SAFE_TAG\\s*$", RegexOption.IGNORE_CASE)
    private val SPACES = Regex("\\s+")
    private val FEAT_BRACKETED = Regex("\\s*$OPEN\\s*$FEAT_WORD\\s+([^\\)\\]\\}]+?)\\s*$CLOSE", RegexOption.IGNORE_CASE)
    private val FEAT_TRAILING = Regex("\\s+$FEAT_WORD\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
    private val FEAT_SPLIT = Regex("\\s+$FEAT_WORD\\s+", RegexOption.IGNORE_CASE)
    private val ARTIST_SPLIT = Regex("\\s*(?:,|&|\\by\\b|\\band\\b|\\bx\\b|/)\\s*", RegexOption.IGNORE_CASE)

    /** Caché de regex compiladas por combinación de reglas (las reglas cambian poco). */
    private val compiled = java.util.concurrent.ConcurrentHashMap<String, Compiled>()

    private class Compiled(
        val bracketed: Regex,
        val dashed: Regex,
        val leading: Regex?
    )

    /**
     * Limpia [title] con [rules].
     *
     * @param includeVersionMarkers false = sólo basura (búsqueda/DJ/salud): nunca quita
     *   remix/en vivo/nightcore aunque estén activos, ni toca «feat.».
     */
    fun clean(
        title: String,
        rules: TitleCleanRules = TitleCleanRules.DEFAULT,
        includeVersionMarkers: Boolean = true
    ): CleanResult {
        val original = title.trim()
        if (original.isEmpty()) return CleanResult(title, original)
        if (isProtected(original, rules.exceptions)) {
            return CleanResult(title, original, protectedByException = true)
        }

        val regex = compile(rules, includeVersionMarkers)
        val removed = mutableListOf<String>()
        var current = original

        // 1) feat. (antes que el resto: «Tema (feat. X) [Official Video]» deja el feat. al final).
        val featured = mutableListOf<String>()
        val featMode = if (includeVersionMarkers) rules.featMode else FeatMode.KEEP

        // 2) prefijos tipo «Nightcore - Tema».
        regex.leading?.let { leading ->
            while (true) {
                val match = leading.find(current) ?: break
                val rest = current.substring(match.range.last + 1).trim()
                if (rest.isEmpty()) break
                removed += match.value.trim()
                current = rest
            }
        }

        // 3) sufijos iterativos.
        while (true) {
            var next = current
            if (featMode != FeatMode.KEEP) {
                next = extractFeat(next, featured, removed)
            }
            next = removeLast(regex.bracketed, next, removed)
            next = removeLast(regex.dashed, next, removed)
            next = removeLast(TRAILING, next, removed)
            next = next.trim()
            if (next == current) break
            current = next
            if (current.isEmpty()) return CleanResult(title, original)
        }

        val collapsed = SPACES.replace(current, " ")
            .trim()
            .trim('-', '–', '—', '|')
            .trim()
        if (collapsed.isEmpty()) return CleanResult(title, original)
        return CleanResult(
            original = title,
            title = collapsed,
            featuredArtists = if (featMode == FeatMode.MOVE_TO_ARTIST) featured.distinctBy(::norm) else emptyList(),
            removed = removed
        )
    }

    /**
     * Agrega [featured] al [artist] como «Artista feat. A, B» sin duplicar invitados que ya
     * estén en el campo (comparación sin mayúsculas ni acentos).
     */
    fun mergeArtist(artist: String, featured: List<String>): String {
        val base = artist.trim()
        if (featured.isEmpty()) return base
        // Se compara por nombre completo (no por subcadena): «B» no debe chocar con «Abba».
        val already = base.split(FEAT_SPLIT)
            .flatMap { it.split(ARTIST_SPLIT) }
            .map(::norm)
            .filter(String::isNotEmpty)
            .toSet()
        val extra = featured
            .flatMap { it.split(ARTIST_SPLIT) }
            .map { it.trim() }
            .filter { it.isNotEmpty() && norm(it) !in already }
            .distinctBy(::norm)
        if (extra.isEmpty()) return base
        if (base.isEmpty()) return extra.joinToString(", ")
        return "$base feat. ${extra.joinToString(", ")}"
    }

    /** Valida una regla personalizada; devuelve null si es válida o el motivo si no. */
    fun validateCustomMarker(marker: String): String? {
        val value = marker.trim()
        if (value.isEmpty()) return "vacía"
        if (!value.startsWith(TitleCleanRules.REGEX_PREFIX)) return null
        val body = value.removePrefix(TitleCleanRules.REGEX_PREFIX).trim()
        if (body.isEmpty()) return "vacía"
        return try {
            val probe = Regex(body, RegexOption.IGNORE_CASE)
            // Una regex que matchea vacío borraría todo: se rechaza.
            if (probe.matches("")) "acepta texto vacío" else null
        } catch (e: Exception) {
            e.message ?: "regex inválida"
        }
    }

    private fun extractFeat(value: String, featured: MutableList<String>, removed: MutableList<String>): String {
        FEAT_BRACKETED.find(value)?.let { match ->
            featured += match.groupValues[1].trim()
            removed += match.value.trim()
            return value.removeRange(match.range)
        }
        FEAT_TRAILING.find(value)?.let { match ->
            // Si lo que sigue a «feat.» abre un paréntesis de otro marcador, se corta ahí.
            val guest = match.groupValues[1].substringBefore('(').substringBefore('[').trim()
            if (guest.isNotEmpty()) {
                featured += guest
                removed += match.value.trim()
                val tail = match.groupValues[1].removePrefix(guest)
                return value.substring(0, match.range.first) + " " + tail
            }
        }
        return value
    }

    private fun removeLast(regex: Regex, value: String, removed: MutableList<String>): String {
        val match = regex.find(value) ?: return value
        if (match.range.first == 0) return value // nunca dejar el título vacío
        removed += match.value.trim()
        return value.removeRange(match.range)
    }

    private fun isProtected(title: String, exceptions: List<String>): Boolean {
        if (exceptions.isEmpty()) return false
        val normalized = norm(title)
        return exceptions.any { exception ->
            val phrase = norm(exception)
            phrase.isNotEmpty() && normalized.contains(phrase)
        }
    }

    private fun compile(rules: TitleCleanRules, includeVersionMarkers: Boolean): Compiled {
        val markers = rules.enabledMarkers
            .filter { includeVersionMarkers || !it.versionMarker }
            .sortedBy { it.ordinal }
        val custom = rules.customMarkers.mapNotNull(::customPattern)
        val key = buildString {
            append(includeVersionMarkers).append('|')
            markers.joinTo(this, ",") { it.key }
            append('|')
            custom.joinTo(this, "\u0000")
        }
        return compiled.getOrPut(key) {
            val alternatives = buildList {
                add(LEGACY_TAG)
                markers.forEach { add(it.pattern) }
                addAll(custom)
            }
            val tag = alternatives.joinToString("|", prefix = "(?:", postfix = ")")
            val prefixes = markers.filter { it.prefixable }
            Compiled(
                bracketed = Regex("\\s*$OPEN\\s*$tag\\s*$CLOSE\\s*$", RegexOption.IGNORE_CASE),
                dashed = Regex("\\s*[-–—|]\\s*$tag\\s*$", RegexOption.IGNORE_CASE),
                leading = prefixes.takeIf { it.isNotEmpty() }?.let { list ->
                    val p = list.joinToString("|", prefix = "(?:", postfix = ")") { it.pattern }
                    Regex("^\\s*(?:$OPEN\\s*$p\\s*$CLOSE\\s*(?:[-–—|:]\\s*)?|$p\\s*(?:[-–—|:]\\s*|(?=$OPEN)))", RegexOption.IGNORE_CASE)
                }
            )
        }
    }

    /** Frase literal → regex escapada; `re:` → regex del usuario si es válida. */
    private fun customPattern(marker: String): String? {
        val value = marker.trim()
        if (value.isEmpty() || validateCustomMarker(value) != null) return null
        return if (value.startsWith(TitleCleanRules.REGEX_PREFIX)) {
            "(?:" + value.removePrefix(TitleCleanRules.REGEX_PREFIX).trim() + ")"
        } else {
            value.split(SPACES).joinToString("\\s+") { Regex.escape(it) }
        }
    }

    internal fun norm(value: String): String {
        val decomposed = java.text.Normalizer.normalize(value.trim(), java.text.Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    }
}
