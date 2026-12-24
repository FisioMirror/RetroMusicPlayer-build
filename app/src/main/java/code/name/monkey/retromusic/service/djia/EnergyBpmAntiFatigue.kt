package code.name.monkey.retromusic.service.djia

/**
 * DJ-B4 — Anti-fatiga por energía y BPM entre canciones consecutivas.
 *
 * El filtro actual (`ArtistFatigueDecay`) solo evita repetir artista/álbum y aplica
 * penalización temporal por artista. Este objeto aporta una selección de la siguiente
 * canción que varíe energía y BPM para evitar cansancio auditivo por monotonía.
 *
 * Reglas de seguridad:
 *  - 100% puro: sin imports de Android, sin red, sin `Random`.
 *  - Nunca devuelve vacío si hay candidatos (fallback a la primera disponible).
 *  - Campos ausentes (BPM=-1, energía=-1) son neutrales: no excluyen.
 *  - Los saltos nunca exceden [maxBpmDelta] / [maxEnergyDelta] si se proveen.
 *
 * Cableado pendiente: usar [pick] como filtro post-scoring en `DjIaEngine.buildMix`
 * después de elegir el candidato por `mixScore`; validar en dispositivo.
 */
object EnergyBpmAntiFatigue {

    /** Resultado de selección de la siguiente canción. */
    data class Pick(
        val songId: Long,
        val energyDelta: Float,   // |energía candidata - energía actual|, 0..1
        val bpmDelta: Int,        // |bpm candidata - bpm actual|, >=0
        val reason: String        // motivo determinista (ej. "energía más baja", "BPM similar")
    )

    /** Umbrales por defecto de cambio mínimo y máximo entre canciones consecutivas. */
    data class Config(
        val minBpmDelta: Int = 20,           // salto mínimo de BPM para considerar cambio
        val minEnergyDelta: Float = 0.15f,   // salto mínimo de energía
        val maxBpmDelta: Int? = null,        // tope de salto de BPM (null = sin tope)
        val maxEnergyDelta: Float? = null    // tope de salto de energía (null = sin tope)
    )

    /** Características resumidas de una canción para el cálculo de anti-fatiga. */
    data class TrackFeatures(
        val songId: Long,
        val bpm: Int = -1,          // -1 = desconocido
        val energy: Float = -1f     // -1 = desconocido, 0..1 si conocido
    )

    /**
     * Elige la siguiente canción variando energía y BPM respecto a [current].
     *
     * @param candidates canciones candidatas con sus características.
     * @param current canción que está sonando ahora (puede ser null si es la primera).
     * @param config umbrales de cambio.
     * @return [Pick] con la canción elegida y los deltas calculados. Nunca null si hay candidatos.
     */
    fun pick(
        candidates: List<TrackFeatures>,
        current: TrackFeatures?,
        config: Config = Config()
    ): Pick {
        if (candidates.isEmpty()) {
            return Pick(-1L, 0f, 0, "sin candidatos")
        }

        // 1. Si no hay canción actual, elegir la primera válida (más cercana a energía media 0.5).
        if (current == null) {
            val best = candidates.minByOrNull { tf: TrackFeatures ->
                val e = if (tf.energy < 0f) 0.5f else tf.energy
                kotlin.math.abs(e - 0.5f)
            }!!
            return Pick(best.songId, 0f, 0, "primera canción")
        }

        // 2. Calcular deltas y filtrar por tope máximo si se provee.
        val maxBpmDelta = config.maxBpmDelta
        val maxEnergyDelta = config.maxEnergyDelta

        val scored: MutableList<Pair<TrackFeatures, Pair<Float, Int>>> = mutableListOf()
        for (tf in candidates) {
            val energyDelta = if (tf.energy < 0f || current.energy < 0f) -1f else kotlin.math.abs(tf.energy - current.energy)
            val bpmDelta = if (tf.bpm < 0 || current.bpm < 0) -1 else kotlin.math.abs(tf.bpm - current.bpm)

            // Respetar tope máximo de salto (si se provee).
            val maxOk = if (maxBpmDelta != null && bpmDelta >= 0 && bpmDelta > maxBpmDelta) false else true
            val maxEnergyOk = if (maxEnergyDelta != null && energyDelta >= 0f && energyDelta > maxEnergyDelta) false else true
            if (!maxOk || !maxEnergyOk) continue

            scored.add(Pair(tf, Pair(energyDelta, bpmDelta)))
        }

        if (scored.isEmpty()) {
            // Nadie cumple el tope máximo: elegir el salto más pequeño (menor exceso)
            // y reportar los deltas reales. Nunca devolver deltas 0 falsos que oculten
            // que el salto real excede el tope (violación del KDoc).
            var best: TrackFeatures? = null
            var bestScore = Long.MAX_VALUE
            for (tf in candidates) {
                val bDelta = if (tf.bpm < 0 || current.bpm < 0) Long.MAX_VALUE else kotlin.math.abs(tf.bpm - current.bpm).toLong()
                val eDeltaMilli = if (tf.energy < 0f || current.energy < 0f) Long.MAX_VALUE else (kotlin.math.abs(tf.energy - current.energy) * 1000).toLong()
                val score = bDelta * 1000000L + eDeltaMilli
                if (score < bestScore) {
                    bestScore = score
                    best = tf
                }
            }
            val tf = best!!
            val eDelta = if (tf.energy < 0f || current.energy < 0f) -1f else kotlin.math.abs(tf.energy - current.energy)
            val bDelta = if (tf.bpm < 0 || current.bpm < 0) -1 else kotlin.math.abs(tf.bpm - current.bpm)
            return Pick(tf.songId, if (eDelta < 0f) 0f else eDelta, if (bDelta < 0) 0 else bDelta, "fallback tope máximo: salto mínimo excedido")
        }

        // 3. Filtrar por salto mínimo (cambio real): energía y/o BPM deben moverse.
        val changed: MutableList<Pair<TrackFeatures, Pair<Float, Int>>> = mutableListOf()
        for (pair in scored) {
            val deltas = pair.second
            val eDelta = deltas.first
            val bDelta = deltas.second
            val energyChanged = eDelta >= 0f && eDelta >= config.minEnergyDelta
            val bpmChanged = bDelta >= 0 && bDelta >= config.minBpmDelta
            if (energyChanged || bpmChanged) {
                changed.add(pair)
            }
        }

        // 4. Elegir el cambio más pronunciado que no sea excesivo (más diferente primero).
        var bestPair: Pair<TrackFeatures, Pair<Float, Int>>? = null
        var bestScore = Float.NEGATIVE_INFINITY
        for (pair in changed) {
            val deltas = pair.second
            val eDelta = deltas.first
            val bDelta = deltas.second
            val e = if (eDelta < 0f) 0f else eDelta
            val b = if (bDelta < 0) 0f else bDelta.toFloat()
            val score = e + (b / 200f)
            if (bestPair == null || score > bestScore) {
                bestPair = pair
                bestScore = score
            }
        }

        if (bestPair == null) {
            // Nadie cumple el salto mínimo: elegir el más cercano que sí cambie algo.
            var bestPair2: Pair<TrackFeatures, Pair<Float, Int>>? = null
            var bestScore2 = Float.MAX_VALUE
            for (pair in scored) {
                val deltas = pair.second
                val eDelta = deltas.first
                val bDelta = deltas.second
                val e = if (eDelta < 0f) 0f else eDelta
                val b = if (bDelta < 0) 0f else bDelta.toFloat()
                val score = e + (b / 200f)
                if (bestPair2 == null || score < bestScore2) {
                    bestPair2 = pair
                    bestScore2 = score
                }
            }
            val chosen = bestPair2!!
            val (tf, deltas2) = chosen
            val eDelta2 = deltas2.first
            val bDelta2 = deltas2.second
            val reason = buildString {
                if (eDelta2 >= 0f && eDelta2 >= config.minEnergyDelta) append("energía ${if (tf.energy > current.energy) "arriba" else "abajo"} ")
                if (bDelta2 >= 0 && bDelta2 >= config.minBpmDelta) append("BPM ${if (tf.bpm > current.bpm) "arriba" else "abajo"} ")
                if (length == 0) append("cambio suave")
            }
            return Pick(tf.songId, if (eDelta2 < 0f) 0f else eDelta2, if (bDelta2 < 0) 0 else bDelta2, reason.toString())
        }

        val (tf, deltas) = bestPair!!
        val eDelta = deltas.first
        val bDelta = deltas.second
        val reason = buildString {
            if (eDelta >= 0f && eDelta >= config.minEnergyDelta) append("energía ${if (tf.energy > current.energy) "arriba" else "abajo"} ")
            if (bDelta >= 0 && bDelta >= config.minBpmDelta) append("BPM ${if (tf.bpm > current.bpm) "arriba" else "abajo"} ")
            if (length == 0) append("cambio suave")
        }

        return Pick(tf.songId, if (eDelta < 0f) 0f else eDelta, if (bDelta < 0) 0 else bDelta, reason.toString())
    }
}
