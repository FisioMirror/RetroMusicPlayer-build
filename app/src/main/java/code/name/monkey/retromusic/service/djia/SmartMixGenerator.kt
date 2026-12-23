package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.service.djia.DjIaEngine.MixPhase
import code.name.monkey.retromusic.service.djia.DjIaEngine.Mood
import code.name.monkey.retromusic.service.djia.DjIaEngine.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixRules
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixAudioFeatures

/**
 * DJ-B2 — Generador puro de Smart Mixes determinista.
 *
 * Dada una lista de candidatos + reglas, devuelve una mezcla ordenada (`List<Song>`)
 * con título, duración total y metadatos. Reusa los tipos existentes del paquete
 * (`MixRules`, `MixAudioFeatures`, `TrackSimilarity`, `ArtistFatigueDecay`) y la
 * puntuación interna de [Song.mixScore] sin excluir nunca una pista por tags faltantes.
 *
 * Reglas de seguridad:
 *  - 100% puro: sin imports de Android, sin Room, sin red, sin `Random`.
 *  - Toda la aleatoriedad es una semilla inyectada (`seed`) usada solo para romper
 *    empates de forma reproducible (no `Math.random` ni `kotlin.random`).
 *  - Campos ausentes (BPM, energía, género, idioma, año) son neutrales (0.5), nunca excluyen.
 *  - Respeta `avoidSameArtist` / `avoidSameAlbum` entre canciones consecutivas.
 *  - Corta por `maxMinutes` sin exceder.
 *
 * Cableado pendiente: usar [generate] en `DjSessionActivity` cuando el usuario pida un
 * Smart Mix ("gym", "enfoque", "fiesta", etc.); validar en dispositivo.
 */
object SmartMixGenerator {

    /** Resultado de una mezcla Smart Mix. */
    data class SmartMixResult(
        val songs: List<Song>,
        val title: String,
        val totalMinutes: Int,
        val skippedByRule: Int,
        val seedUsed: Long
    )

    /** Semilla por defecto cuando no se provee una. */
    private const val DEFAULT_SEED: Long = 0xC0FFEE

    /**
     * Genera una Smart Mix ordenada.
     *
     * @param candidates lista de canciones disponibles (ya filtrada: sin baúl si corresponde).
     * @param rules reglas de mezcla (mood, energía, minutos, género, década, BPM, idioma, deepCuts, throwbacks).
     * @param seed semilla para desempates deterministas (0 = default).
     * @param featuresBySongId features de audio por id (ausentes = neutrales).
     * @param playCountBySongId veces reproducidas por canción (deep cuts).
     * @param artistFatigue penalización suave por artista (desde [ArtistFatigueDecay]).
     * @param deepCutIds ids de cortes profundos (narrativa/conteo).
     * @param throwbackIds ids de temas viejos (narrativa/conteo).
     * @param excludeSongIds ids a excluir (sesión actual, recientes).
     * @param nowMs instante de referencia (inyectable en tests).
     */
    fun generate(
        candidates: List<Song>,
        rules: MixRules,
        seed: Long = DEFAULT_SEED,
        featuresBySongId: Map<Long, MixAudioFeatures> = emptyMap(),
        playCountBySongId: Map<Long, Int> = emptyMap(),
        artistFatigue: Map<String, Float> = emptyMap(),
        deepCutIds: Set<Long> = emptySet(),
        throwbackIds: Set<Long> = emptySet(),
        excludeSongIds: Set<Long> = emptySet(),
        nowMs: Long = System.currentTimeMillis()
    ): SmartMixResult {
        val effectiveSeed = if (seed == 0L) DEFAULT_SEED else seed

        // 1. Filtrar y dedupe por id, excluir ids pedidos.
        val remaining = candidates
            .filter { it.duration > 0L && it.id !in excludeSongIds }
            .distinctBy { it.id }
            .toMutableList()

        val durationLimitMs = rules.maxMinutes.coerceAtLeast(0) * 60_000L
        var accumulatedMs = 0L
        val skippedByRule = mutableSetOf<Long>()
        var lastArtist = -1L
        var lastAlbum = -1L

        // 2. Orden estable por score de mezcla + fatiga + deep cut + desempate por seed.
        fun ordered(targetEnergy: Float) = remaining.sortedWith(
            compareBy<Song> {
                -(it.mixScore(rules, targetEnergy, featuresBySongId[it.id]) -
                    ArtistFatigueDecay.penaltyFor(artistFatigue, it.artistName) -
                    deepCutBonus(it))
            }
                .thenBy {
                    if (rules.deepCuts) {
                        playCountBySongId[it.id] ?: 0
                    } else 0
                }
                .thenBy {
                    if (rules.throwbacks) it.year else -it.year
                }
                .thenBy {
                    // Desempate determinista con la semilla (sin Random).
                    val tie = (it.id * 31L + effectiveSeed).toInt()
                    tie
                }
                .thenBy { it.id }
        )

        fun deepCutBonus(song: Song): Float {
            if (!rules.deepCuts) return 0f
            val plays = playCountBySongId[song.id] ?: return 0f
            return 0.05f * plays.coerceAtMost(10)
        }

        // 3. Selección por fases: warm-up (20%), main set (60%), wind-down (20%).
        val phaseTargets = listOf(
            MixPhase.WARM_UP to (rules.targetEnergy * 0.65f).coerceIn(0.2f, 0.65f),
            MixPhase.MAIN_SET to rules.targetEnergy.coerceIn(0f, 1f),
            MixPhase.WIND_DOWN to (rules.targetEnergy * 0.35f).coerceIn(0.1f, 0.45f)
        )
        val phaseShares = listOf(0.2f, 0.6f, 0.2f)
        val blocks = mutableListOf<MixBlock>()

        phaseTargets.forEachIndexed { index, (phase, targetEnergy) ->
            val blockSongs = mutableListOf<Song>()
            val phaseLimitMs = (durationLimitMs * phaseShares[index]).toLong()
            var phaseDurationMs = 0L
            while (phaseDurationMs < phaseLimitMs && accumulatedMs < durationLimitMs) {
                val next = ordered(targetEnergy).firstOrNull { song ->
                    val fatigueSafe = (!rules.avoidSameArtist || lastArtist == -1L ||
                        song.artistId != lastArtist) &&
                        (!rules.avoidSameAlbum || lastAlbum == -1L || song.albumId != lastAlbum)
                    if (!fatigueSafe) skippedByRule += song.id
                    fatigueSafe && song.duration <= durationLimitMs - accumulatedMs
                } ?: break
                remaining.remove(next)
                blockSongs += next
                phaseDurationMs += next.duration
                accumulatedMs += next.duration
                lastArtist = next.artistId
                lastAlbum = next.albumId
            }
            if (blockSongs.isNotEmpty()) blocks += MixBlock(phase, blockSongs)
        }

        // 4. Relleno extra en MAIN_SET si sobra tiempo.
        if (accumulatedMs < durationLimitMs && remaining.isNotEmpty()) {
            val extraSongs = mutableListOf<Song>()
            while (accumulatedMs < durationLimitMs) {
                val next = ordered(rules.targetEnergy).firstOrNull { song ->
                    val fatigueSafe = (!rules.avoidSameArtist || lastArtist == -1L ||
                        song.artistId != lastArtist) &&
                        (!rules.avoidSameAlbum || lastAlbum == -1L || song.albumId != lastAlbum)
                    if (!fatigueSafe) skippedByRule += song.id
                    fatigueSafe && song.duration <= durationLimitMs - accumulatedMs
                } ?: break
                remaining.remove(next)
                extraSongs += next
                accumulatedMs += next.duration
                lastArtist = next.artistId
                lastAlbum = next.albumId
            }
            if (extraSongs.isNotEmpty()) {
                val mainBlockIndex = blocks.indexOfFirst { it.phase == MixPhase.MAIN_SET }
                if (mainBlockIndex >= 0) {
                    blocks[mainBlockIndex] = blocks[mainBlockIndex].copy(
                        songs = blocks[mainBlockIndex].songs + extraSongs
                    )
                } else {
                    blocks += MixBlock(MixPhase.MAIN_SET, extraSongs)
                }
            }
        }

        val picked = blocks.flatMap { it.songs }
        val title = sessionTitle(rules, picked.size, deepCutIds.size, throwbackIds.size)
        return SmartMixResult(
            picked,
            title,
            (accumulatedMs / 60_000L).toInt(),
            skippedByRule.count { skippedSongId ->
                picked.none { it.id == skippedSongId }
            },
            effectiveSeed
        )
    }

    /** Título determinista de la mezcla (mood + extras + duración + conteo). */
    private fun sessionTitle(rules: MixRules, count: Int, deepCutCount: Int, throwbackCount: Int): String {
        val moodPart = when (rules.targetMood) {
            Mood.HAPPY -> "Feliz", Mood.SAD -> "Triste", Mood.CALM -> "Calma",
            Mood.ENERGETIC -> "Energía", Mood.AGGRESSIVE -> "Fuerte", Mood.ROMANTIC -> "Romántico",
            Mood.UNKNOWN -> ""
        }
        val extra = buildString {
            if (rules.deepCuts) append(" +deep")
            if (rules.throwbacks) append(" +throwback")
            if (rules.targetGenre.isNotBlank()) append(" ${rules.targetGenre}")
        }
        val tag = if (deepCutCount + throwbackCount > 0) " ($deepCutCount deep, $throwbackCount viejo)" else ""
        return "${if (moodPart.isNotEmpty()) moodPart + " · " else ""}${rules.maxMinutes} min · $count canciones$tag"
    }
}
