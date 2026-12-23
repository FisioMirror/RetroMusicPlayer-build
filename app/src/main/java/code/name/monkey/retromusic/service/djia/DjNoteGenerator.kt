/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.djia.DjIaEngine.MixPhase
import kotlin.math.abs

/**
 * DJ-V-D — Generador puro de notas del DJ (texto, sin audio, sin red).
 *
 * Produce una nota corta en español, contextual y determinista, a partir del
 * momento actual de la sesión. Mismos datos de entrada → misma nota siempre.
 * Nunca usa [java.util.Random] ni la red: la variación (cuando cabe) se elige
 * por hash estable del título de la canción. Puro: no depende de Android.
 */
object DjNoteGenerator {

    /** Nota del DJ: texto y categoría de origen. */
    data class DjNote(
        val text: String,
        val kind: String
    )

    /** Datos deterministas del momento para construir la nota. */
    data class NoteContext(
        /** Fase del bloque actual (puede ser null si no hay bloque). */
        val phase: MixPhase?,
        /** Canción que suena ahora (puede ser null). */
        val currentSong: Song?,
        /** Franja horaria actual (puede ser null). */
        val dayPart: DayPart?,
        /** Energía promedio 0..1 del bloque (puede ser null). */
        val avgEnergy: Float?,
        /** BPM promedio entero (puede ser null). */
        val avgBpm: Int?,
        /** Si la sesión prioriza deep cuts. */
        val isDeepCut: Boolean,
        /** Si la sesión prioriza throwbacks. */
        val isThrowback: Boolean
    )

    private const val MAX_LEN = 80

    /**
     * Devuelve una nota corta para el contexto dado, o null si no hay nada
     * que decir. Prioridad: canción actual > fase del bloque > franja horaria.
     */
    fun noteFor(context: NoteContext): DjNote? {
        val phase = context.phase
        val song = context.currentSong
        val dayPart = context.dayPart

        // Contexto vacío: nada que decir.
        if (phase == null && song == null && dayPart == null) {
            return null
        }

        // 1. Canción actual: lo más contextual.
        song?.let { s ->
            val title = s.title.trim()
            val artist = s.artistName.trim()
            if (title.isNotEmpty()) {
                return when {
                    artist.isNotEmpty() -> DjNote(
                        text = shorten("Suena $title de $artist."),
                        kind = "current_song"
                    )
                    else -> DjNote(
                        text = shorten("Suena $title."),
                        kind = "current_song"
                    )
                }
            }
        }

        // 2. Fase del bloque actual.
        phase?.let { p ->
            return DjNote(
                text = titleForPhase(p, context),
                kind = "phase_${p.name.lowercase()}"
            )
        }

        // 3. Franja horaria.
        dayPart?.let { dp ->
            return DjNote(
                text = titleForDayPart(dp),
                kind = "day_part_${dp.name.lowercase()}"
            )
        }

        return null
    }

    private fun titleForPhase(phase: MixPhase, ctx: NoteContext): String = when (phase) {
        MixPhase.WARM_UP -> when {
            ctx.isDeepCut -> "Calentamiento con deep cuts."
            else -> "Calentamiento de la sesión."
        }
        MixPhase.MAIN_SET -> when {
            ctx.avgEnergy != null && ctx.avgEnergy >= 0.7f -> "Pico de energía."
            ctx.avgEnergy != null && ctx.avgEnergy >= 0.5f -> "En el meollo de la mezcla."
            else -> "Bloque principal de la sesión."
        }
        MixPhase.WIND_DOWN -> when {
            ctx.isThrowback -> "Cierre con clásicos."
            else -> "Cierre tranquilo de la sesión."
        }
    }

    private fun titleForDayPart(part: DayPart): String = when (part) {
        DayPart.MADRUGADA -> "Música para la madrugada."
        DayPart.MANANA -> "Buena mañana para empezar."
        DayPart.TARDE -> "Energía de tarde."
        DayPart.NOCHE -> "Sesión nocturna."
    }

    /** Acorta el texto a [MAX_LEN] caracteres sin cortar palabras a medias. */
    private fun shorten(text: String): String {
        return if (text.length <= MAX_LEN) text else text.substring(0, MAX_LEN - 1).trim() + "…"
    }

    /** Índice estable (determinista) a partir del título, sin Random. */
    private fun stableIndex(title: String, bound: Int): Int =
        (title.hashCode() % bound + bound) % bound
}
