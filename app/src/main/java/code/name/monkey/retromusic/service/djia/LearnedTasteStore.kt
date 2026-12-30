/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

import android.content.Context
import code.name.monkey.retromusic.db.PlayEventEntity

/**
 * Persistencia de los pesos aprendidos (N8) en las mismas SharedPreferences que usa la sesión DJ
 * (`dj_learned_weights`, clave `weights`), para que el editor manual y el aprendizaje automático
 * trabajen sobre el mismo mapa.
 *
 * La escritura se hace con `apply()` (asíncrona, en memoria + disco) y las operaciones se
 * serializan con un [lock] privado (no `@Synchronized`, que no aplica a `suspend fun`). Cada
 * llamada relee el mapa persistido para no pisar cambios manuales hechos desde
 * [DjSessionActivity].
 */
class LearnedTasteStore(context: Context) : TasteLearningSink {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val lock = Any()

    fun load(): Map<String, LearnedWeight> = synchronized(lock) {
        val json = prefs.getString(KEY_WEIGHTS, "{}") ?: "{}"
        LearnedTasteWeights.fromJson(json)
    }

    fun save(weights: Map<String, LearnedWeight>) = synchronized(lock) {
        prefs.edit().putString(KEY_WEIGHTS, LearnedTasteWeights.toJson(weights)).apply()
    }

    fun reset() = synchronized(lock) {
        prefs.edit().remove(KEY_WEIGHTS).apply()
    }

    override suspend fun onPlaybackClosed(event: PlayEventEntity, repeated: Boolean) = synchronized(lock) {
        if (event.inVault) return@synchronized
        val current = load()
        val updated = LearnedTastePolicy.apply(
            current = current,
            event = event,
            repeated = repeated
        )
        if (updated !== current) {
            // apply() deja el estado disponible en memoria al instante y escribe a disco async.
            prefs.edit().putString(KEY_WEIGHTS, LearnedTasteWeights.toJson(updated)).apply()
        }
    }

    companion object {
        const val PREFS = "dj_learned_weights"
        const val KEY_WEIGHTS = "weights"
    }
}
