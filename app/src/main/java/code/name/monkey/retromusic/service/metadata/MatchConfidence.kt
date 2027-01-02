/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.metadata

import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A2/C6 — Señales disponibles para juzgar si un candidato (huella o búsqueda textual)
 * corresponde de verdad al archivo local. Toda señal es opcional: si falta, no suma ni resta
 * y su peso se reparte entre las presentes.
 *
 * @param fingerprintScore score de AcoustID/AudD en 0..100 (null si fue búsqueda textual).
 * @param localTitle/localArtist/localAlbum tags actuales del archivo (pueden estar sucios).
 * @param fileName nombre del archivo sin extensión (fallback cuando el título está vacío).
 * @param folderName nombre de la carpeta contenedora (señal de carpeta).
 * @param siblingAlbumVotes cuántos hermanos de carpeta apuntan al mismo álbum que el candidato
 *   (por tag actual o por su propio candidato) y [siblingCount] cuántos hermanos hay.
 */
data class MatchSignals(
    val fingerprintScore: Float? = null,
    val localTitle: String? = null,
    val localArtist: String? = null,
    val localAlbum: String? = null,
    val fileName: String? = null,
    val folderName: String? = null,
    val localDurationSeconds: Int? = null,
    val candidateTitle: String? = null,
    val candidateArtist: String? = null,
    val candidateAlbum: String? = null,
    val candidateDurationSeconds: Int? = null,
    val siblingAlbumVotes: Int = 0,
    val siblingCount: Int = 0,
    val hasCover: Boolean? = null,
    val hasSyncedLyrics: Boolean? = null
)

enum class ConfidenceLevel { HIGH, MEDIUM, LOW }

enum class SignalKind { FINGERPRINT, TITLE, ARTIST, DURATION, ALBUM_SIBLINGS, FOLDER, COVER, LYRICS }

/** Aporte de una señal: [value] en 0..1 y el peso efectivo tras renormalizar. */
data class SignalContribution(val kind: SignalKind, val value: Double, val weight: Double)

data class ConfidenceReport(
    val score: Int,
    val level: ConfidenceLevel,
    val contributions: List<SignalContribution>,
    /** Motivos fuertes para pedir revisión aunque el score dé alto (p. ej. duración muy distinta). */
    val vetoes: List<SignalKind> = emptyList()
) {
    fun passes(threshold: Int): Boolean = score >= threshold && vetoes.isEmpty()
    fun valueOf(kind: SignalKind): Double? = contributions.firstOrNull { it.kind == kind }?.value
}

/**
 * Puntaje de confianza multi-señal 0..100 (puro, determinista, testeable).
 *
 * Pesos base (se renormalizan sobre las señales presentes):
 * huella 0.40 · título 0.20 · artista 0.15 · duración 0.10 · hermanos de álbum 0.08 ·
 * carpeta 0.03 · portada 0.02 · letra sincronizada 0.02.
 *
 * Vetos (fuerzan revisión manual): duración que difiere más de 15 s cuando ambas se conocen,
 * o huella presente pero < 50.
 *
 * Inspirado en el «distance» ponderado de beets (`autotag/hooks.py`, MIT) y en los pesos de
 * coincidencia de MusicBrainz Picard (`picard/metadata.py`, GPL-2.0+): sin código copiado.
 */
object MatchConfidence {

    const val DEFAULT_THRESHOLD = 70

    private val BASE_WEIGHTS = mapOf(
        SignalKind.FINGERPRINT to 0.40,
        SignalKind.TITLE to 0.20,
        SignalKind.ARTIST to 0.15,
        SignalKind.DURATION to 0.10,
        SignalKind.ALBUM_SIBLINGS to 0.08,
        SignalKind.FOLDER to 0.03,
        SignalKind.COVER to 0.02,
        SignalKind.LYRICS to 0.02
    )

    fun score(signals: MatchSignals): ConfidenceReport {
        val raw = linkedMapOf<SignalKind, Double>()
        val vetoes = mutableListOf<SignalKind>()

        signals.fingerprintScore?.let { fp ->
            val value = (fp / 100f).toDouble().coerceIn(0.0, 1.0)
            raw[SignalKind.FINGERPRINT] = value
            if (value < 0.5) vetoes += SignalKind.FINGERPRINT
        }

        val localTitle = signals.localTitle?.takeIf { it.isNotBlank() } ?: signals.fileName
        if (!localTitle.isNullOrBlank() && !signals.candidateTitle.isNullOrBlank()) {
            // El nombre de archivo suele traer «Artista - Título»: se compara contra ambos.
            val direct = similarity(localTitle, signals.candidateTitle)
            val fromFile = signals.fileName?.let { containsScore(it, signals.candidateTitle) } ?: 0.0
            raw[SignalKind.TITLE] = max(direct, fromFile)
        }

        if (!signals.localArtist.isNullOrBlank() && !isUnknown(signals.localArtist) &&
            !signals.candidateArtist.isNullOrBlank()
        ) {
            raw[SignalKind.ARTIST] = artistSimilarity(signals.localArtist, signals.candidateArtist)
        }

        val local = signals.localDurationSeconds?.takeIf { it > 0 }
        val remote = signals.candidateDurationSeconds?.takeIf { it > 0 }
        if (local != null && remote != null) {
            val diff = abs(local - remote)
            raw[SignalKind.DURATION] = when {
                diff <= 2 -> 1.0
                diff <= 5 -> 0.8
                diff <= 10 -> 0.5
                diff <= 15 -> 0.2
                else -> 0.0
            }
            if (diff > 15) vetoes += SignalKind.DURATION
        }

        if (signals.siblingCount > 0 && !signals.candidateAlbum.isNullOrBlank()) {
            raw[SignalKind.ALBUM_SIBLINGS] =
                (signals.siblingAlbumVotes.toDouble() / signals.siblingCount).coerceIn(0.0, 1.0)
        }

        if (!signals.folderName.isNullOrBlank()) {
            val folder = signals.folderName
            val hit = listOfNotNull(signals.candidateAlbum, signals.candidateArtist)
                .maxOfOrNull { containsScore(folder, it) } ?: 0.0
            // Carpetas genéricas («Music», «Download») no dicen nada: sólo cuenta si acierta.
            if (hit > 0.0) raw[SignalKind.FOLDER] = hit
        }

        signals.hasCover?.let { raw[SignalKind.COVER] = if (it) 1.0 else 0.0 }
        signals.hasSyncedLyrics?.let { if (it) raw[SignalKind.LYRICS] = 1.0 }

        if (raw.isEmpty()) return ConfidenceReport(0, ConfidenceLevel.LOW, emptyList(), vetoes)

        val totalWeight = raw.keys.sumOf { BASE_WEIGHTS.getValue(it) }
        val contributions = raw.map { (kind, value) ->
            SignalContribution(kind, value, BASE_WEIGHTS.getValue(kind) / totalWeight)
        }
        var score = contributions.sumOf { it.value * it.weight } * 100.0
        // Con una sola señal débil no se puede estar «muy seguro».
        if (raw.size == 1 && SignalKind.FINGERPRINT !in raw) score = min(score, 60.0)
        val rounded = score.roundToInt().coerceIn(0, 100)
        val level = when {
            vetoes.isNotEmpty() -> ConfidenceLevel.LOW
            rounded >= 80 -> ConfidenceLevel.HIGH
            rounded >= 55 -> ConfidenceLevel.MEDIUM
            else -> ConfidenceLevel.LOW
        }
        return ConfidenceReport(rounded, level, contributions, vetoes)
    }

    /** Similitud 0..1 entre dos textos: máximo entre Jaccard de tokens y Levenshtein normalizado. */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        val tokensA = x.split(' ').filter { it.isNotEmpty() }.toSet()
        val tokensB = y.split(' ').filter { it.isNotEmpty() }.toSet()
        val jaccard = tokensA.intersect(tokensB).size.toDouble() / tokensA.union(tokensB).size
        val lev = 1.0 - levenshtein(x, y).toDouble() / max(x.length, y.length)
        return max(jaccard, lev).coerceIn(0.0, 1.0)
    }

    /** Artistas: tolera «A feat. B», «A & B», «A, B» comparando el artista principal. */
    fun artistSimilarity(a: String, b: String): Double {
        val direct = similarity(a, b)
        val mainA = mainArtist(a)
        val mainB = mainArtist(b)
        val main = similarity(mainA, mainB)
        val any = splitArtists(a).flatMap { x -> splitArtists(b).map { y -> similarity(x, y) } }.maxOrNull() ?: 0.0
        return maxOf(direct, main, any * 0.9)
    }

    /** 1.0 si [haystack] contiene [needle] normalizado; si no, similitud difusa recortada. */
    fun containsScore(haystack: String, needle: String): Double {
        val h = normalize(haystack)
        val n = normalize(needle)
        if (h.isEmpty() || n.isEmpty()) return 0.0
        if (h.contains(n)) return 1.0
        return if (similarity(h, n) >= 0.85) 0.85 else 0.0
    }

    fun normalize(value: String): String {
        val decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}+"), "")
            .lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }

    private fun isUnknown(artist: String): Boolean {
        val n = normalize(artist)
        return n.isEmpty() || n == "unknown" || n == "unknown artist" || n == "desconocido" ||
            n == "artista desconocido" || n == "<unknown>" || n == "various artists" || n == "va"
    }

    private val ARTIST_SEPARATORS = Regex(
        "\\s*(?:,|&|/|;|\\s+(?:feat\\.?|ft\\.?|featuring|with|con|y|and|x|vs\\.?)\\s+)\\s*",
        RegexOption.IGNORE_CASE
    )

    private fun splitArtists(value: String): List<String> =
        value.split(ARTIST_SEPARATORS).map { it.trim() }.filter { it.isNotEmpty() }

    private fun mainArtist(value: String): String = splitArtists(value).firstOrNull() ?: value

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        var prev = IntArray(b.length + 1) { it }
        var curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(curr[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[b.length]
    }
}
