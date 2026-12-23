/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import java.util.Locale
import kotlin.math.roundToInt

/**
 * DJ-B1 (v1): narradora de bloques 100% pura y determinista.
 *
 * Construye título y justificación en español para cada bloque de una sesión usando
 * plantillas ponderadas por fase y franja horaria. No usa Android, Room, LLM ni `Random`;
 * los mismos [BlockFacts] siempre producen el mismo [BlockNarrative].
 *
 * Los campos opcionales ausentes (energía nula, BPM <= 0, género en blanco, franja nula)
 * son neutrales: nunca interrumpen la narrativa.
 */
object DjBlockNarrator {

    /** Origen de la narrativa. "template" en v1; reservado "llm" para v2. */
    const val SOURCE_TEMPLATE = "template"

    /**
     * Datos neutrales de un bloque para construir su narrativa.
     *
     * @param phase fase de la mezcla.
     * @param songCount cantidad de canciones del bloque.
     * @param totalMinutes duración total del bloque en minutos (truncada).
     * @param avgEnergy energía promedio 0..1 de las canciones con features; null si no hay.
     * @param avgBpm BPM promedio entero; null si no hay features o es <= 0.
     * @param topGenre género más frecuente; null si no hay géneros.
     * @param deepCutCount deep cuts del bloque (por intersección de ids).
     * @param throwbackCount throwbacks del bloque (por intersección de ids).
     * @param dayPart franja horaria actual; null si no se conoce.
     */
    data class BlockFacts(
        val phase: DjIaEngine.MixPhase,
        val songCount: Int,
        val totalMinutes: Long,
        val avgEnergy: Float?,
        val avgBpm: Int?,
        val topGenre: String?,
        val deepCutCount: Int,
        val throwbackCount: Int,
        val dayPart: DayPart?
    )

    /**
     * Narrativa de un bloque.
     *
     * @param title título del bloque (encabezado de fila).
     * @param justification justificación de una línea.
     * @param source origen: "template" en v1.
     */
    data class BlockNarrative(
        val title: String,
        val justification: String,
        val source: String
    )

    /**
     * Arma la narrativa de un bloque a partir de sus hechos. Determinista:
     * mismos hechos, misma narrativa.
     */
    fun narrate(facts: BlockFacts): BlockNarrative {
        val title = when (facts.phase) {
            DjIaEngine.MixPhase.WARM_UP -> tituloWarmUp(facts)
            DjIaEngine.MixPhase.MAIN_SET -> tituloMainSet(facts)
            DjIaEngine.MixPhase.WIND_DOWN -> tituloWindDown(facts)
        }
        val justification = justificacion(facts)
        return BlockNarrative(
            title = title,
            justification = justification,
            source = SOURCE_TEMPLATE
        )
    }

    // ---------- Títulos por fase ----------

    private fun tituloWarmUp(f: BlockFacts): String {
        val energy = f.avgEnergy
        val base = when {
            energy == null -> "Calentamiento"
            energy != null && energy < 0.4f -> "Calentamiento suave"
            energy != null && energy < 0.7f -> "Calentamiento"
            else -> "Subiendo el motor"
        }
        return when (f.dayPart) {
            DayPart.MADRUGADA -> "Calentamiento de madrugada"
            DayPart.MANANA -> "Calentamiento matinal"
            DayPart.TARDE -> "Calentamiento de tarde"
            DayPart.NOCHE -> "Calentamiento nocturno"
            null -> base
        }
    }

    private fun tituloMainSet(f: BlockFacts): String {
        val energy = f.avgEnergy
        return when {
            energy != null && energy >= 0.7f -> "Pico de energía"
            energy != null && energy >= 0.5f -> "En el meollo de la mezcla"
            else -> "Bloque principal"
        }
    }

    private fun tituloWindDown(f: BlockFacts): String {
        val energy = f.avgEnergy
        val base = when {
            energy == null -> "Cierre"
            energy != null && energy < 0.4f -> "Cierre tranquilo"
            energy != null && energy < 0.7f -> "Para bajar las revoluciones"
            else -> "Cierre"
        }
        return if (f.dayPart == DayPart.NOCHE) "Cierre nocturno" else base
    }

    // ---------- Justificación ----------

    private fun justificacion(f: BlockFacts): String {
        val segments = mutableListOf<String>()
        segments.add(
            String.format(Locale.ROOT, "%d canciones · %d min", f.songCount, f.totalMinutes)
        )

        f.avgBpm?.takeIf { it > 0 }?.let {
            segments.add(String.format(Locale.ROOT, "%d BPM", it))
        }

        f.avgEnergy?.let {
            segments.add(
                String.format(
                    Locale.ROOT,
                    "energía %d%%",
                    (it * 100).roundToInt().coerceIn(0, 100)
                )
            )
        }

        f.topGenre?.takeIf { it.isNotBlank() }?.let { segments.add(it) }

        if (f.deepCutCount > 0) {
            segments.add(String.format(Locale.ROOT, "%d deep cuts", f.deepCutCount))
        }
        if (f.throwbackCount > 0) {
            segments.add(String.format(Locale.ROOT, "%d throwbacks", f.throwbackCount))
        }

        return segments.joinToString(" · ")
    }

    // ---------- Construcción de hechos ----------

    /**
     * Calcula los [BlockFacts] de un bloque.
     *
     * Los promedios de energía y BPM usan solo las canciones presentes en
     * [featuresBySongId]; las ausentes se ignoran y, si no hay ninguna, quedan en null.
     * [topGenre] es el género más frecuente; ante empate gana el alfabéticamente primero.
     * [deepCutCount] y [throwbackCount] cuentan intersección de ids de canciones.
     */
    fun factsFrom(
        block: DjIaEngine.MixBlock,
        phase: DjIaEngine.MixPhase,
        featuresBySongId: Map<Long, DjIaEngine.MixAudioFeatures>,
        deepCutIds: Set<Long>,
        throwbackIds: Set<Long>,
        dayPart: DayPart?
    ): BlockFacts {
        val songs = block.songs
        val songCount = songs.size
        val totalMinutes = songs.sumOf { it.duration } / 60_000L

        val present = songs.mapNotNull { featuresBySongId[it.id] }

        val avgEnergy: Float? = if (present.isEmpty()) null
        else present.map { it.energy.toDouble() }.average().toFloat()
        val avgBpm: Int? = if (present.isEmpty()) null
        else present.map { it.bpm.toDouble() }.average().roundToInt()

        val genreCounts = present
            .mapNotNull { it.genre.takeIf { it.isNotBlank() } }
            .groupingBy { it }
            .eachCount()
        // Género más frecuente; ante empate gana el alfabéticamente primero (determinista).
        val topGenre: String? = if (genreCounts.isEmpty()) null else {
            val maxValue = genreCounts.values.max()
            genreCounts.entries.filter { it.value == maxValue }.minOf { it.key }
        }

        val blockIds = songs.map { it.id }.toSet()
        val deepCutCount = blockIds.intersect(deepCutIds).size
        val throwbackCount = blockIds.intersect(throwbackIds).size

        return BlockFacts(
            phase = phase,
            songCount = songCount,
            totalMinutes = totalMinutes,
            avgEnergy = avgEnergy,
            avgBpm = avgBpm,
            topGenre = topGenre,
            deepCutCount = deepCutCount,
            throwbackCount = throwbackCount,
            dayPart = dayPart
        )
    }
}
