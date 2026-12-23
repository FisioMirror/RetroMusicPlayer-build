/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under the terms of the
 * GNU General Public License as published by the Free Software Foundation, either version 3
 * of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.util

import kotlin.math.roundToInt

/**
 * DJ-D2 — Score priorizado del radar de salud (100% local y determinista).
 *
 * A partir de un [LibraryHealthReport] calcula:
 *  - un índice de salud 0..100 (100 = biblioteca sin pendientes; 0 = todos los problemas al tope),
 *  - la lista de categorías con pendientes ordenada por impacto (`peso × proporción de canciones`).
 *
 * No lee archivos ni toca el baúl: trabaja solo sobre los contadores del reporte existente.
 */
object LibraryHealthPriority {

    const val ID_UNREADABLE = "unreadable"
    const val ID_MISSING_METADATA = "missing_metadata"
    const val ID_DUPLICATE = "duplicate"
    const val ID_CLEAN_DUPLICATE = "clean_duplicate"
    const val ID_MISSING_COVER = "missing_cover"
    const val ID_MISSING_LYRICS = "missing_lyrics"
    const val ID_MISSING_GENRE = "missing_genre"
    const val ID_MISSING_BPM = "missing_bpm"
    const val ID_DIRTY_TITLE = "dirty_title"
    const val ID_MISSING_YEAR = "missing_year"
    const val ID_VERSION = "version"

    /**
     * Pesos de gravedad relativa por categoría (de mayor a menor impacto).
     * La suma total normaliza el índice para que quede siempre en 0..100.
     */
    private val WEIGHTS: List<Pair<String, Int>> = listOf(
        ID_UNREADABLE to 10,
        ID_MISSING_METADATA to 8,
        ID_DUPLICATE to 6,
        ID_MISSING_COVER to 4,
        ID_MISSING_LYRICS to 4,
        ID_MISSING_GENRE to 3,
        ID_MISSING_BPM to 3,
        ID_DIRTY_TITLE to 2,
        ID_CLEAN_DUPLICATE to 2,
        ID_MISSING_YEAR to 2,
        ID_VERSION to 1
    )

    private val TOTAL_WEIGHT: Int = WEIGHTS.sumOf { it.second }

    /** Categoría priorizada: [impact] = [weight] × proporción de canciones afectadas. */
    data class Item(
        val id: String,
        val count: Int,
        val weight: Int,
        val impact: Float
    )

    /** Resultado completo: índice 0..100 y pendientes ordenados por impacto. */
    data class Priority(
        val scorePercent: Int,
        val items: List<Item>
    )

    /**
     * Calcula el índice y las prioridades del [report].
     *
     * Si no hay canciones (`totalSongs <= 0`) o no hay pendientes, el índice es 100.
     * Los ítems con contador 0 no se incluyen.
     */
    fun priorities(report: LibraryHealthReport): Priority {
        val total = report.totalSongs
        if (total <= 0) return Priority(100, emptyList())
        val items = WEIGHTS.mapNotNull { (id, weight) ->
            val count = countOf(report, id)
            if (count <= 0) return@mapNotNull null
            val ratio = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
            Item(
                id = id,
                count = count,
                weight = weight,
                impact = weight * ratio
            )
        }.sortedWith(
            compareByDescending<Item> { it.impact }
                .thenByDescending { it.weight }
                .thenBy { it.id }
        )
        val penalty = items.sumOf { it.impact.toDouble() } / TOTAL_WEIGHT.toDouble()
        val score = ((1.0 - penalty).coerceIn(0.0, 1.0) * 100.0).roundToInt()
        return Priority(score, items)
    }

    /** Contador del reporte para una categoría del índice. */
    private fun countOf(report: LibraryHealthReport, id: String): Int = when (id) {
        ID_UNREADABLE -> report.unreadable
        ID_MISSING_METADATA -> report.missingMetadata
        ID_DUPLICATE -> report.duplicateCount
        ID_CLEAN_DUPLICATE -> report.cleanDuplicateCount
        ID_MISSING_COVER -> report.missingCover
        ID_MISSING_LYRICS -> report.missingLyrics
        ID_MISSING_GENRE -> report.missingGenre
        ID_MISSING_BPM -> report.missingBpm
        ID_DIRTY_TITLE -> report.dirtyTitleCount
        ID_MISSING_YEAR -> report.missingYear
        ID_VERSION -> report.versionCount
        else -> 0
    }
}
