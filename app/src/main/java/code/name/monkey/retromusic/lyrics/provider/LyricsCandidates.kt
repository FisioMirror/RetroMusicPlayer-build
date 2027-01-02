package code.name.monkey.retromusic.lyrics.provider

import java.text.Normalizer
import kotlin.math.abs

/**
 * B3 — Candidata de letra remota para el comparador manual.
 *
 * Las de LRCLIB v2 llegan sin texto (`hasSyncedLyrics`/`hasWordSync` son banderas) y se
 * completan con `/api/get/{id}` al elegirlas; las de NetEase traen original, traducción
 * (`tlyric`) y romanización (`romalrc`) cuando existen.
 */
data class LyricsCandidate(
    val source: LyricsSource,
    val remoteId: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String?,
    val durationSec: Double?,
    val hasPlain: Boolean,
    val hasSynced: Boolean,
    val hasWordSync: Boolean,
    val instrumental: Boolean,
    val plain: String? = null,
    val synced: String? = null,
    val lyricsfile: String? = null,
    val translation: String? = null,
    val romanized: String? = null
)

/** Letra elegida y completa, con la fuente para mostrarla en pantalla. */
data class ResolvedLyrics(
    val source: LyricsSource,
    val remoteId: Long?,
    val plain: String?,
    /** LRC por línea; si hay tiempos por palabra va como LRC mejorado. */
    val synced: String?,
    val wordSynced: Boolean,
    val instrumental: Boolean = false,
    val translation: String? = null,
    val romanized: String? = null,
    val durationSec: Double? = null
)

data class RankedCandidate(val candidate: LyricsCandidate, val score: Double, val durationDeltaSec: Double?)

/** B3 — Filtro por duración y orden de candidatas (lógica pura). */
object LyricsCandidateRanker {

    /** LRCLIB solo garantiza coincidencia con ±2 s; damos un poco más por redondeos. */
    const val DEFAULT_TOLERANCE_SEC = 3

    fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val noAccents = Normalizer.normalize(value, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
        return noAccents.lowercase()
            .replace(Regex("""\((feat|ft|with|con)[^)]*\)|\[(feat|ft)[^\]]*]"""), " ")
            .replace(Regex("""\b(feat|ft)\.? .*$"""), " ")
            .replace(Regex("""[^\p{L}\p{N}]+"""), " ")
            .trim()
    }

    fun similarity(a: String?, b: String?): Double {
        val na = normalize(a)
        val nb = normalize(b)
        if (na.isEmpty() || nb.isEmpty()) return 0.0
        if (na == nb) return 1.0
        if (na.contains(nb) || nb.contains(na)) return 0.85
        val ta = na.split(' ').toSet()
        val tb = nb.split(' ').toSet()
        val inter = ta.intersect(tb).size.toDouble()
        val union = ta.union(tb).size.toDouble()
        return if (union == 0.0) 0.0 else inter / union
    }

    fun durationDelta(candidate: LyricsCandidate, targetSec: Int?): Double? {
        val d = candidate.durationSec ?: return null
        if (targetSec == null || targetSec <= 0) return null
        return abs(d - targetSec)
    }

    fun score(candidate: LyricsCandidate, title: String, artist: String, album: String?, targetSec: Int?): Double {
        var s = similarity(candidate.trackName, title) * 4.0 + similarity(candidate.artistName, artist) * 3.0
        if (!album.isNullOrBlank()) s += similarity(candidate.albumName, album) * 0.5
        val delta = durationDelta(candidate, targetSec)
        if (delta != null) s += (2.0 - delta.coerceAtMost(10.0) / 5.0)
        if (candidate.hasWordSync) s += 0.6
        if (candidate.hasSynced) s += 1.0
        if (candidate.hasPlain) s += 0.2
        if (candidate.instrumental) s -= 0.5
        return s
    }

    /**
     * Ordena por puntaje y, con [dropMismatched], descarta las que difieren más de
     * [toleranceSec] en duración. Las candidatas sin duración se conservan al final.
     */
    fun rank(
        candidates: List<LyricsCandidate>,
        title: String,
        artist: String,
        album: String?,
        targetSec: Int?,
        toleranceSec: Int = DEFAULT_TOLERANCE_SEC,
        dropMismatched: Boolean = true
    ): List<RankedCandidate> = candidates
        .distinctBy { it.source to it.remoteId }
        .map { RankedCandidate(it, score(it, title, artist, album, targetSec), durationDelta(it, targetSec)) }
        .filter { r -> !dropMismatched || r.durationDeltaSec == null || r.durationDeltaSec <= toleranceSec }
        .sortedWith(compareByDescending<RankedCandidate> { it.score }.thenBy { it.candidate.remoteId })
}
