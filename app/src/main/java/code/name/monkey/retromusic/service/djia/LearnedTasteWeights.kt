package code.name.monkey.retromusic.service.djia

import com.google.gson.JsonObject
import com.google.gson.JsonParser

/**
 * N8 / DJ-D1 — Pesos de gusto aprendidos persistentes.
 *
 * además del [TasteProfile] calculado desde `play_events`, estos pesos son ajustes
 * manuales/automáticos que el usuario (o el sistema por acción del usuario) aplica
 * sobre artistas/géneros para influir en futuras selecciones DJ.
 *
 * Diseño:
 *  - pure Kotlin, sin Android/Room: se serializa a/desde `Map<String, Float>`.
 *  - La persistencia real (SharedPreferences/Room) se hace en el caller.
 *  - Cada entrada tiene: clave normalizada, nombre visible, peso (-1..+1), timestamp.
 *  - `applyTo()` modifica un [DjIaEngine.MixRules] o un score base.
 *  - `reset()` limpia todos los pesos aprendidos.
 */
data class LearnedWeight(
    val key: String,
    val displayName: String,
    val weight: Float,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    init {
        require(weight in -1f..1f) { "weight must be in -1..1, got $weight" }
    }
}

object LearnedTasteWeights {

    private const val MAX_ENTRIES = 200

    /** Aplica un ajuste de peso a una clave (artista/género normalizado). */
    fun adjust(
        current: Map<String, LearnedWeight>,
        key: String,
        displayName: String,
        delta: Float,
        nowMs: Long = System.currentTimeMillis()
    ): Map<String, LearnedWeight> {
        if (key.isBlank()) return current
        val normalizedKey = key.lowercase().trim()
        val existing = current[normalizedKey]
        val newWeight = ((existing?.weight ?: 0f) + delta).coerceIn(-1f, 1f)
        val updated = LearnedWeight(normalizedKey, displayName, newWeight, nowMs)
        val result = current.toMutableMap()
        result[normalizedKey] = updated
        // Evansión LRU simple si se pasa del tope
        if (result.size > MAX_ENTRIES) {
            val oldest = result.values.minByOrNull { it.updatedAtMs }?.key
            if (oldest != null) result.remove(oldest)
        }
        return result
    }

    /** Elimina un peso aprendido. */
    fun remove(current: Map<String, LearnedWeight>, key: String): Map<String, LearnedWeight> {
        val normalizedKey = key.lowercase().trim()
        return current - normalizedKey
    }

    /** Reinicia todos los pesos aprendidos. */
    fun reset(): Map<String, LearnedWeight> = emptyMap()

    /**
     * Obtiene el multiplicador de score para una clave dada.
     * weight > 0 → bonus (hasta +100%), weight < 0 → penalización (hasta -100%).
     */
    fun multiplierFor(weights: Map<String, LearnedWeight>, key: String): Float {
        if (key.isBlank()) return 1f
        val normalizedKey = key.lowercase().trim()
        val w = weights[normalizedKey]?.weight ?: return 1f
        return (1f + w).coerceIn(0f, 2f)
    }

    /**
     * Aplica los pesos aprendidos a una lista de candidatos con score.
     * Cada candidato tiene una clave (artista o género) y un score base 0..1.
     * Devuelve los scores ajustados (clampeados a 0..1).
     */
    fun applyToScores(
        weights: Map<String, LearnedWeight>,
        candidates: List<Pair<String, Float>> // (clave, scoreBase)
    ): List<Pair<String, Float>> = candidates.map { (key, baseScore) ->
        val adjusted = (baseScore * multiplierFor(weights, key)).coerceIn(0f, 1f)
        key to adjusted
    }

    /** Serializa a Map<String, Float> para persistencia simple. */
    fun toMap(weights: Map<String, LearnedWeight>): Map<String, Float> =
        weights.mapValues { it.value.weight }

    /** Deserializa desde Map<String, Float> (displayName = key). */
    fun fromMap(map: Map<String, Float>, nowMs: Long = System.currentTimeMillis()): Map<String, LearnedWeight> =
        map.mapValues { (key, weight) ->
            LearnedWeight(key, key, weight.coerceIn(-1f, 1f), nowMs)
        }

    /** Normaliza una clave (minúsculas, sin espacios extra). */
    fun normalizeKey(key: String): String = key.lowercase().trim()

    fun genreKey(genre: String): String {
        val normalized = normalizeKey(genre)
        return if (normalized.isEmpty()) "" else "genre:$normalized"
    }

    /** Serializa a String JSON simple: {"key":weight,"key2":weight2} */
    fun toJson(weights: Map<String, LearnedWeight>): String {
        val json = JsonObject()
        weights.forEach { (key, weight) -> json.addProperty(key, weight.weight) }
        return json.toString()
    }

    /** Deserializa desde String JSON simple, ignorando entradas inválidas. */
    fun fromJson(json: String, nowMs: Long = System.currentTimeMillis()): Map<String, LearnedWeight> {
        if (json.isBlank()) return emptyMap()
        return try {
            val element = JsonParser.parseString(json)
            if (!element.isJsonObject) return emptyMap()
            val result = mutableMapOf<String, LearnedWeight>()
            for ((key, value) in element.asJsonObject.entrySet()) {
                val normalizedKey = normalizeKey(key)
                if (normalizedKey.isBlank()) continue
                val weight = runCatching { value.asFloat }.getOrNull()
                    ?.takeIf { it.isFinite() }
                    ?: continue
                result[normalizedKey] = LearnedWeight(
                    normalizedKey,
                    key,
                    weight.coerceIn(-1f, 1f),
                    nowMs
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
