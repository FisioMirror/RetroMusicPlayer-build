/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.repository

import android.content.Context
import code.name.monkey.retromusic.model.ruleplaylist.RulePlaylist
import kotlin.jvm.JvmSynchronized

/**
 * G4 — Persistencia en SharedPreferences (JSON) de las listas por reglas.
 *
 * Se eligió SharedPreferences en vez de una tabla Room nueva para no exigir migración de
 * esquema: las reglas son pocas y se leen sólo al mostrar la pantalla de playlists.
 * Los IDs nuevos son negativos (-1000, -1001, ...) para no chocar nunca con los de Room.
 */
class RulePlaylistStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @JvmSynchronized
    fun all(): List<RulePlaylist> =
        RulePlaylist.listFromJson(prefs.getString(KEY_RULES, null))

    @JvmSynchronized
    fun get(id: Long): RulePlaylist? = all().firstOrNull { it.id == id }

    /**
     * Guarda una regla nueva (id >= 0: se asigna el próximo negativo) o actualiza una
     * existente (id negativo). Devuelve la regla tal como quedó persistida.
     */
    @JvmSynchronized
    fun save(rule: RulePlaylist): RulePlaylist {
        val list = all().toMutableList()
        val stored = if (rule.id >= 0L) {
            rule.copy(id = allocateIdLocked(list.map { it.id }.toSet()))
        } else {
            rule
        }
        val index = list.indexOfFirst { it.id == stored.id }
        if (index >= 0) list[index] = stored else list.add(stored)
        writeLocked(list)
        return stored
    }

    @JvmSynchronized
    fun delete(id: Long): Boolean {
        val list = all()
        val remaining = list.filterNot { it.id == id }
        if (remaining.size == list.size) return false
        writeLocked(remaining)
        return true
    }

    /**
     * Reemplaza todas las reglas (usado por backup/restore).
     * Normaliza IDs inválidos (positivos o duplicados) a IDs negativos nuevos para que una
     * regla importada nunca choque con una playlist de Room ni con otra regla.
     */
    @JvmSynchronized
    fun replaceAll(rules: List<RulePlaylist>) {
        val used = mutableSetOf<Long>()
        val normalized = rules.map { rule ->
            if (rule.id >= 0L || !used.add(rule.id)) {
                val id = allocateIdLocked(used)
                used.add(id)
                rule.copy(id = id)
            } else {
                rule
            }
        }
        writeLocked(normalized)
    }

    /** Devuelve el próximo ID negativo libre y lo persiste como siguiente. */
    private fun allocateIdLocked(used: Set<Long>): Long {
        var candidate = prefs.getLong(KEY_NEXT_ID, FIRST_ID)
        if (candidate >= 0L) candidate = FIRST_ID
        while (candidate in used) candidate -= 1L
        prefs.edit().putLong(KEY_NEXT_ID, candidate - 1L).apply()
        return candidate
    }

    private fun writeLocked(rules: List<RulePlaylist>) {
        prefs.edit().putString(KEY_RULES, RulePlaylist.listToJson(rules)).apply()
    }

    companion object {
        private const val PREFS_NAME = "rule_playlists"
        private const val KEY_RULES = "rules_json"
        private const val KEY_NEXT_ID = "next_id"
        private const val FIRST_ID = -1000L
    }
}
