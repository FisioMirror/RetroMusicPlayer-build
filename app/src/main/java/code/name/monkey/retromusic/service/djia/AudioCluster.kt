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
 */
package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.util.TitleCleaner
import kotlin.math.abs
import kotlin.math.max

/**
 * DJ-C2 — Agrupamiento por similitud de audio (Plan C, 100% determinista, sin Android ni Room).
 *
 * Detecta agrupamientos de pistas que suenan igual o son versiones entre sí
 * (Live / Acústico / Remix / Instrumental) y duplicados con distinto bitrate,
 * usando solo metadatos locales (BPM, energía, loudness, tonalidad, género, mood, duración).
 *
 * Decisiones de diseño:
 * - Puro Kotlin: sin imports de Android, sin Room, sin generadores aleatorios ([Random] no se usa).
 * - Los datos ausentes/desconocidos (bpm<=0, loudness -999/NaN, strings vacíos) se tratan como
 *   neutrales (señal 0.5f) y NUNCA excluyen una candidata.
 * - Pre-agrupamiento por clave normalizada de título + artista (evita O(n²) global), luego
 *   clusterización greedy determinista dentro de cada bucket.
 * - Reutiliza [DjIaEngine.detectVersion] para clasificar variantes de título y [TitleCleaner] para
 *   normalizar sufijos basura ("(Official Video)", "[320K]", mayúsculas, acentos).
 * - Regla 9: solo informe/cuarentena, nunca borrado ni modificación automática.
 *
 * Uso típico desde un repositorio o la UI:
 *   val vectors = songs.map { song ->
 *       AudioCluster.trackVector(
 *           songId = song.id, title = song.title, artist = song.artistName,
 *           durationMs = song.duration, year = song.year,
 *           bitrate = ..., bpm = features.bpm, energy = features.energy,
 *           loudness = features.loudness, key = features.key,
 *           mood = features.mood, genre = features.genre
 *       )
 *   }
 *   val clusters = AudioCluster.cluster(vectors, threshold = 0.75f)
 */
object AudioCluster {

    /** Motivo del agrupamiento. */
    enum class Reason {
        /** Misma versión, distinto bitrate (ej. 320 kbps vs 128 kbps). */
        DUPLICATE_BITRATE,
        /** Variante de título detectada (Live > Acústico > Remix > Instrumental > Original). */
        VERSION_VARIANT,
        /** Features de audio muy cercanas sin diferencia de versión ni bitrate. */
        AUDIO_SIMILAR
    }

    /** Vector ligero de una pista para clustering. Todos los campos opcionales tienen valor neutral. */
    data class TrackVector(
        val songId: Long,
        val title: String,
        val artist: String,
        val durationMs: Long,
        val year: Int = -1,
        val bitrate: Int = -1,
        val bpm: Int = -1,
        val energy: Float = -1f,
        val loudness: Float = -999f,
        val key: String = "",
        val mood: String = "",
        val genre: String = ""
    )

    /** Resultado de un cluster: id estable, ids de pistas ordenadas, motivo y score 0..1. */
    data class Cluster(
        val id: String,
        val trackIds: List<Long>,
        val reason: Reason,
        val score: Float
    )

    /** Umbral de similitud por defecto (0 = estricto, 1 = permisivo). */
    @JvmField val DEFAULT_THRESHOLD: Float = 0.75f

    // Ventanas de tolerancia.
    private const val BPM_TOLERANCE = 0.10f   // +-10% de BPM
    private const val DURATION_TOLERANCE = 0.12f // +-12% de duración

    /**
     * Crea un [TrackVector] a partir de campos sueltos.
     *
     * Sirve para mapear desde [code.name.monkey.retromusic.db.DjAudioFeaturesEntity] + [Song]
     * sin que este archivo dependa de Room:
     *   AudioCluster.trackVector(
     *       songId = entity.songId, title = song.title, artist = song.artistName,
     *       durationMs = song.duration, year = song.year,
     *       bpm = entity.bpm, energy = entity.energy, loudness = entity.loudness,
     *       key = entity.key, mood = entity.mood, genre = entity.genre
     *   )
     */
    fun trackVector(
        songId: Long,
        title: String,
        artist: String,
        durationMs: Long,
        year: Int = -1,
        bitrate: Int = -1,
        bpm: Int = -1,
        energy: Float = -1f,
        loudness: Float = -999f,
        key: String = "",
        mood: String = "",
        genre: String = ""
    ): TrackVector =
        TrackVector(songId, title, artist, durationMs, year, bitrate, bpm, energy, loudness, key, mood, genre)

    /**
     * Agrupa [tracks] en clusters deterministas.
     *
     * - Pre-agrupa por clave normalizada de título + artista (TitleCleaner + lowercase).
     * - Dentro de cada bucket compara cada par y junta a los que superan [threshold].
     * - Los clusters se devuelven ordenados por el primer songId (orden estable).
     *
     * @param tracks pistas a agrupar.
     * @param threshold score mínimo (0..1) para que dos pistas formen parte de un mismo cluster.
     * @return lista de clusters (solo grupos con 2+ pistas), vacía si no hay coincidencias.
     */
    fun cluster(tracks: List<TrackVector>, threshold: Float = DEFAULT_THRESHOLD): List<Cluster> {
        if (tracks.size < 2) return emptyList()

        // Orden estable por id para que el resultado sea determinista sin importar el orden de entrada.
        val sorted = tracks.sortedBy { it.songId }
        val buckets = sorted.groupBy { bucketKey(it) }

        val clusters = mutableListOf<Cluster>()
        var index = 0

        for ((_, bucket) in buckets) {
            if (bucket.size < 2) continue
            val used = BooleanArray(bucket.size)
            for (i in bucket.indices) {
                if (used[i]) continue
                val members = mutableListOf<Int>()
                members.add(i)
                used[i] = true
                for (j in i + 1 until bucket.size) {
                    if (used[j]) continue
                    if (pairScore(bucket[i], bucket[j]) >= threshold) {
                        members.add(j)
                        used[j] = true
                    }
                }
                if (members.size >= 2) {
                    val memberTracks = members.map { bucket[it] }
                    val avgScore = members.map { pairScore(bucket[i], bucket[it]) }.average().toFloat()
                    clusters.add(Cluster(
                        id = "cluster-${index + 1}",
                        trackIds = memberTracks.map { it.songId }.sorted(),
                        reason = decideReason(memberTracks),
                        score = avgScore.coerceIn(0f, 1f)
                    ))
                    index++
                }
            }
        }

        return clusters.sortedBy { it.trackIds.firstOrNull() ?: -1L }
    }

    // ========================================================================
    // Internos: clave de bucket y scoring por pares
    // ========================================================================

    /** Clave de pre-agrupamiento: título base (sin sufijos de versión) + artista, en minúsculas. */
    private fun bucketKey(t: TrackVector): String {
        val title = versionBaseTitle(TitleCleaner.clean(t.title)).lowercase().trim()
        val artist = t.artist.lowercase().trim()
        return "$title||$artist"
    }

    /**
     * Elimina sufijos de versión conocidos del final del título para que "Tema (Live)",
     * "Tema (Acoustic)", "Tema (Remix)" y el "Tema" original caigan en el mismo bucket y
     * luego [decideReason] distinga el motivo mediante [DjIaEngine.detectVersion].
     */
    private fun versionBaseTitle(title: String): String {
        var t = title.lowercase().trim()
        val suffixes = listOf(
            " (live)", "- live", " (en vivo)", "(en vivo)", " (directo)",
            " (acoustic)", "- acoustic", " (unplugged)", "(unplugged)",
            " (remix)", "- remix", " (edit)", "- edit",
            " (version)", "(version)", " (versión)", "(versión)",
            " (instrumental)", "- instrumental", " (karaoke)", "(karaoke)"
        )
        var changed = true
        while (changed) {
            changed = false
            for (s in suffixes) {
                if (t.endsWith(s)) {
                    t = t.substring(0, t.length - s.length).trim()
                    changed = true
                    break
                }
            }
        }
        return t
    }

    /** Score de similitud entre dos pistas en 0f..1f, siempre finito, nunca NaN. */
    private fun pairScore(a: TrackVector, b: TrackVector): Float {
        val signals = mutableListOf<Float>(6)
        signals += bpmSignal(a.bpm, b.bpm)
        signals += energySignal(a.energy, b.energy)
        signals += loudnessSignal(a.loudness, b.loudness)
        signals += keySignal(a.key, b.key)
        signals += genreMoodSignal(a, b)
        signals += durationSignal(a.durationMs, b.durationMs)
        // Siempre 6 elementos: división por cero imposible, resultado siempre finito.
        return signals.average().toFloat().coerceIn(0f, 1f)
    }

    private fun bpmSignal(a: Int, b: Int): Float {
        if (a <= 0 || b <= 0) return 0.5f // desconocido -> neutral
        val max = max(a, b).toFloat()
        val relDiff = abs(a - b).toFloat() / max
        return if (relDiff <= BPM_TOLERANCE) 1f
            else (1f - (relDiff - BPM_TOLERANCE) / (1f - BPM_TOLERANCE)).coerceIn(0f, 1f)
    }

    private fun energySignal(a: Float, b: Float): Float {
        if (a == -1f || b == -1f || !a.isFinite() || !b.isFinite()) return 0.5f
        return (1f - abs(a - b)).coerceIn(0f, 1f)
    }

    private fun loudnessSignal(a: Float, b: Float): Float {
        if (a == -999f || b == -999f || !a.isFinite() || !b.isFinite()) return 0.5f
        return (1f - abs(a - b) / 60f).coerceIn(0f, 1f)
    }

    private fun keySignal(a: String, b: String): Float {
        if (a.isBlank() || b.isBlank()) return 0.5f
        return when {
            a.equals(b, ignoreCase = true) -> 1f
            sameRootKey(a, b) -> 0.6f // misma raíz (posible relativa)
            else -> 0f
        }
    }

    private fun sameRootKey(a: String, b: String): Boolean {
        return a.first().lowercaseChar() == b.first().lowercaseChar()
    }

    private fun genreMoodSignal(a: TrackVector, b: TrackVector): Float {
        var count = 0
        var sum = 0f
        if (a.genre.isNotBlank() || b.genre.isNotBlank()) {
            sum += genreSignal(a.genre, b.genre)
            count++
        }
        if (a.mood.isNotBlank() || b.mood.isNotBlank()) {
            sum += moodSignal(a.mood, b.mood)
            count++
        }
        return if (count == 0) 0.5f else sum / count
    }

    private fun genreSignal(a: String, b: String): Float =
        if (a.isBlank() || b.isBlank()) 0.5f else if (a.equals(b, ignoreCase = true)) 1f else 0f

    private fun moodSignal(a: String, b: String): Float =
        if (a.isBlank() || b.isBlank()) 0.5f else if (a.equals(b, ignoreCase = true)) 1f else 0f

    private fun durationSignal(da: Long, db: Long): Float {
        if (da <= 0 || db <= 0) return 0.5f
        val max = max(da, db).toFloat()
        val diff = abs(da - db).toFloat() / max
        return if (diff <= DURATION_TOLERANCE) 1f
            else (1f - (diff - DURATION_TOLERANCE) / (1f - DURATION_TOLERANCE)).coerceIn(0f, 1f)
    }

    /** Etiqueta de versión determinista (Live > Acústico > Remix > Instrumental > Original). */
    private fun versionLabel(title: String): String =
        DjIaEngine.detectVersion(title).label

    /** Decide el motivo del cluster a partir de sus miembros. */
    private fun decideReason(members: List<TrackVector>): Reason {
        val rep = members.first()
        val repLabel = versionLabel(rep.title)
        var allSameVersion = true
        var bitrateDiff = false
        for (t in members) {
            if (versionLabel(t.title) != repLabel) allSameVersion = false
            if (rep.bitrate > 0 && t.bitrate > 0 && rep.bitrate != t.bitrate) bitrateDiff = true
        }
        return when {
            !allSameVersion -> Reason.VERSION_VARIANT
            bitrateDiff -> Reason.DUPLICATE_BITRATE
            else -> Reason.AUDIO_SIMILAR
        }
    }
}
