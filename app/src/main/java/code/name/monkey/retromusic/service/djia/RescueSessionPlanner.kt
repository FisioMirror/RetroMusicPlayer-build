/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.util.TitleCleaner
import java.util.Calendar

/**
 * DJ-D3 — Planificador de sesión de rescate.
 *
 * Cuando la mezcla normal de [DjIaEngine.buildMix] queda vacía (o por debajo de [MIN_SONGS])
 * y hay biblioteca, este planificador arma una cola alternativa reproducible con criterios
 * relajados, priorizada por severidad de problemas de la pista.
 *
 * Es 100% puro (sin Android, sin Room, sin red) y determinista: mismos datos de entrada
 * siempre producen el mismo plan.
 *
 * ## Severidad por canción (pesos)
 *
 * Cada señal suma puntos; mayor severidad = la canción aparece primero en la cola de rescate,
 * para que el usuario escuche primero las que más necesitan corrección de metadatos.
 *
 * | Señal | Peso | Origen del criterio |
 * |-------|------|---------------------|
 * | Título en blanco | +5 | heurística propia del rescate |
 * | Título sucio (TitleCleaner lo modifica) | +3 | [LibraryHealthScanner.dirtyTitleCount] / [TitleCleaner] |
 * | Sin año (year <= 0) | +3 | [LibraryHealthScanner.missingYear] |
 * | Año fuera de rango (<1900 o > año actual) | +2 | heurística de año raro |
 * | Sin álbum (albumName en blanco) | +2 | [LibraryHealthScanner.missingMetadata] |
 * | Sin artista (artistName en blanco) | +2 | [LibraryHealthScanner.missingMetadata] |
 *
 * Una canción "limpia" (sin ninguna señal) tiene severidad 0.
 *
 * ## Etapas de relajación (cola guiada)
 *
 * 1. Mismas reglas que la mezcla normal pero sin filtros de género/idioma/década/BPM,
 *    conservando anti-fatiga (no mismo artista/álbum seguido) y duración.
 * 2. Sin restricciones de ánimo/energía; se ordena por severidad descendente y desempate
 *    estable por id.
 * 3. Si aún queda vacío: todas las candidatas válidas ordenadas por severidad + id.
 *
 * Los parámetros ausentes (bpm/energy/mood ausentes) son neutrales: nunca excluyen.
 */
object RescueSessionPlanner {

    /** Mínimo de canciones para considerar que la mezcla normal es usable. */
    const val MIN_SONGS = 3

    /** Límite por defecto de canciones en el plan de rescate. */
    const val DEFAULT_LIMIT = 25

    /** Año más bajo considerado válido (por debajo es "año raro"). */
    private const val MIN_VALID_YEAR = 1900

    /**
     * Motivo de activación del rescate.
     */
    enum class RescueReason {
        /** La mezcla normal quedó vacía. */
        EMPTY_MIX,
        /** La mezcla normal tiene menos de [MIN_SONGS] canciones. */
        TOO_FEW_SONGS,
        /** No hay candidatas en la biblioteca. */
        NO_CANDIDATES
    }

    /**
     * Resultado del plan de rescate.
     *
     * @param songs canciones elegidas para la cola de rescate (máximo [limit], sin ids repetidos).
     * @param totalCandidates total de candidatas que se evaluaron (antes de filtrar).
     * @param relaxedStage etapa de relajación aplicada (0 = sin rescate, 1/2/3 = etapa usada).
     * @param reason por qué se activó el rescate.
     * @param severityBySong severidad calculada por canción (id -> severidad).
     */
    data class RescuePlan(
        val songs: List<Song>,
        val totalCandidates: Int,
        val relaxedStage: Int,
        val reason: RescueReason,
        val severityBySong: Map<Long, Int> = emptyMap()
    )

    /**
     * Calcula la severidad de una canción con heurísticas puras sobre [Song].
     * May severidad = más problemas de metadatos = prioridad más alta en rescate.
     *
     * @param song canción a evaluar.
     * @param features features opcionales (reservado; no excluye por datos ausentes).
     */
    fun severityOf(song: Song, features: DjIaEngine.MixAudioFeatures? = null): Int {
        var severity = 0
        val currentYear = Calendar.getInstance().get(Calendar.YEAR)

        // Título en blanco: el problema más grave.
        if (song.title.isBlank()) {
            severity += 5
        }

        // Título sucio: sufijos basura tipo "Official Video", "320K", "HD" que TitleCleaner quitaría.
        if (TitleCleaner.clean(song.title) != song.title) {
            severity += 3
        }

        // Sin año.
        if (song.year <= 0) {
            severity += 3
        } else if (song.year < MIN_VALID_YEAR || song.year > currentYear) {
            // Año fuera de rango raro (ej. 1800 o 2050).
            severity += 2
        }

        // Sin álbum.
        if (song.albumName.isBlank()) {
            severity += 2
        }

        // Sin artista.
        if (song.artistName.isBlank()) {
            severity += 2
        }

        return severity
    }

    /**
     * Calcula la severidad de todas las candidatas.
     */
    private fun severityMap(candidates: List<Song>, featuresBySongId: Map<Long, DjIaEngine.MixAudioFeatures>): Map<Long, Int> {
        return candidates.associate { song ->
            song.id to severityOf(song, featuresBySongId[song.id])
        }
    }

    /**
     * Arma un plan de rescate a partir de las candidatas y las reglas de mezcla.
     *
     * @param candidates canciones candidatas de la biblioteca (ya sin baúl privado).
     * @param rules reglas de mezcla actuales (pueden tener filtros estrictos).
     * @param featuresBySongId features de audio por id (ausentes = neutrales, no excluyen).
     * @param limit máximo de canciones en el plan.
     * @return [RescuePlan] con la cola de rescate, o plan vacío si no hay candidatas.
     */
    fun plan(
        candidates: List<Song>,
        rules: DjIaEngine.MixRules,
        featuresBySongId: Map<Long, DjIaEngine.MixAudioFeatures> = emptyMap(),
        limit: Int = DEFAULT_LIMIT
    ): RescuePlan {
        val totalCandidates = candidates.size
        val severity = severityMap(candidates, featuresBySongId)

        if (totalCandidates == 0) {
            return RescuePlan(
                songs = emptyList(),
                totalCandidates = 0,
                relaxedStage = 0,
                reason = RescueReason.NO_CANDIDATES,
                severityBySong = severity
            )
        }

        // Candidatas válidas: duración positiva y sin ids repetidos (orden estable por id original).
        val validCandidates = candidates
            .filter { it.duration > 0L }
            .distinctBy { it.id }

        // --- Etapa 1: mismas reglas pero sin filtros de género/idioma/década/BPM ---
        // Se conserva anti-fatiga (avoidSameArtist / avoidSameAlbum) y duración máxima.
        val relaxedRules = rules.copy(
            targetGenre = "",
            targetLanguage = "",
            targetDecade = null,
            minBpm = null,
            maxBpm = null
        )
        val stage1 = DjIaEngine.buildMix(
            candidates = validCandidates,
            rules = relaxedRules,
            featuresBySongId = featuresBySongId
        )
        if (stage1.songs.isNotEmpty()) {
            return RescuePlan(
                songs = orderForRescue(stage1.songs, severity).take(limit),
                totalCandidates = totalCandidates,
                relaxedStage = 1,
                reason = RescueReason.EMPTY_MIX,
                severityBySong = severity
            )
        }

        // --- Etapa 2: sin restricciones de ánimo/energía, orden por severidad desc + id ---
        val relaxedRules2 = relaxedRules.copy(
            targetMood = DjIaEngine.Mood.UNKNOWN,
            targetEnergy = 0.5f
        )
        val stage2 = DjIaEngine.buildMix(
            candidates = validCandidates,
            rules = relaxedRules2,
            featuresBySongId = featuresBySongId
        )
        if (stage2.songs.isNotEmpty()) {
            val ordered = orderForRescue(stage2.songs, severity).take(limit)
            return RescuePlan(
                songs = ordered,
                totalCandidates = totalCandidates,
                relaxedStage = 2,
                reason = RescueReason.TOO_FEW_SONGS,
                severityBySong = severity
            )
        }

        // --- Etapa 3: todas las candidatas, orden por severidad + id (último recurso) ---
        val stage3 = orderForRescue(validCandidates, severity).take(limit)
        if (stage3.isNotEmpty()) {
            return RescuePlan(
                songs = stage3,
                totalCandidates = totalCandidates,
                relaxedStage = 3,
                reason = RescueReason.TOO_FEW_SONGS,
                severityBySong = severity
            )
        }

        return RescuePlan(
            songs = emptyList(),
            totalCandidates = totalCandidates,
            relaxedStage = 0,
            reason = RescueReason.NO_CANDIDATES,
            severityBySong = severity
        )
    }

    /**
     * Orden final del plan de rescate (especificación: «priorizada por severidad»):
     * 1. Severidad descendente (más problemas de metadatos primero).
     * 2. Desempate estable por id ascendente.
     * 3. Pase de diversidad: evita dos canciones del mismo artista consecutivas cuando hay
     *    alternativa (greedy determinista sobre la lista ya ordenada; si no hay artista
     *    distinto disponible, respeta el orden por severidad).
     */
    private fun orderForRescue(songs: List<Song>, severity: Map<Long, Int>): List<Song> {
        val sorted = songs.sortedWith(
            compareByDescending<Song> { severity[it.id] ?: 0 }.thenBy { it.id }
        )
        val out = ArrayList<Song>(sorted.size)
        val remaining = sorted.toMutableList()
        var lastArtist: String? = null
        while (remaining.isNotEmpty()) {
            // Con lastArtist == null (arranque, o pista sin artista) se toma la primera disponible;
            // si no, la primera cuyo artista difiera del último colocado (diversidad determinista).
            val idx = remaining.indexOfFirst {
                lastArtist == null ||
                    ArtistFatigueDecay.normalizeArtist(it.artistName) != lastArtist
            }
            val pick = if (idx >= 0) remaining.removeAt(idx) else remaining.removeAt(0)
            out.add(pick)
            lastArtist = ArtistFatigueDecay.normalizeArtist(pick.artistName)
        }
        return out
    }
}
