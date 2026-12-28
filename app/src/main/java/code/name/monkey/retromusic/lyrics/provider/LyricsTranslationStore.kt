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
package code.name.monkey.retromusic.lyrics.provider

import android.content.Context
import code.name.monkey.retromusic.service.vault.VaultSong
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.jvm.JvmSynchronized

/** B6/G7 — Traducción persistida de una letra (clave: canción + idioma + hash de la letra). */
data class StoredLyricsTranslation(
    val songId: Long,
    val lang: String,
    val sourceHash: String,
    val text: String,
    val updatedAt: Long
)

/**
 * G7 — Caché persistente de traducciones de letras.
 *
 * Antes las traducciones sólo vivían en memoria ([LyricsTranslator]) y se perdían al cerrar la
 * app. Se guardan como JSON en SharedPreferences (tope de entradas) para que [LyricsFragment]
 * no vuelva a traducir lo mismo y para que entren/salgan del backup ampliado de [BackupHelper].
 *
 * Regla 8: se descartan entradas con IDs sintéticos del baúl privado (`>= VaultSong.VAULT_ID_BASE`).
 */
class LyricsTranslationStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @JvmSynchronized
    fun all(): List<StoredLyricsTranslation> = parse(prefs.getString(KEY_ENTRIES, null))

    @JvmSynchronized
    fun get(songId: Long, lang: String, source: String): String? {
        if (isVaultId(songId)) return null
        val hash = sourceHash(source)
        return all().firstOrNull {
            it.songId == songId && it.lang.equals(lang, ignoreCase = true) && it.sourceHash == hash
        }?.text
    }

    @JvmSynchronized
    fun put(songId: Long, lang: String, source: String, translated: String) {
        if (isVaultId(songId) || translated.isBlank()) return
        val hash = sourceHash(source)
        val entries = all()
            .filterNot { it.songId == songId && it.lang.equals(lang, ignoreCase = true) && it.sourceHash == hash }
            .toMutableList()
        entries.add(
            0,
            StoredLyricsTranslation(
                songId = songId,
                lang = lang.trim(),
                sourceHash = hash,
                text = translated.take(MAX_TEXT_CHARS),
                updatedAt = System.currentTimeMillis()
            )
        )
        write(entries.take(MAX_ENTRIES))
    }

    @JvmSynchronized
    fun replaceAll(entries: List<StoredLyricsTranslation>) {
        write(entries.filter { !isVaultId(it.songId) && it.text.isNotBlank() }.take(MAX_ENTRIES))
    }

    @JvmSynchronized
    fun clear() {
        prefs.edit().remove(KEY_ENTRIES).apply()
    }

    /** Serializa las traducciones (sin entradas del baúl) para el backup. */
    @JvmSynchronized
    fun exportJson(): String = serialize(all())

    /** Importa el JSON de [exportJson] reemplazando el contenido actual. Devuelve cuántas importó. */
    @JvmSynchronized
    fun importJson(raw: String?): Int {
        val entries = parse(raw)
        replaceAll(entries)
        return entries.size
    }

    private fun write(entries: List<StoredLyricsTranslation>) {
        prefs.edit().putString(KEY_ENTRIES, serialize(entries)).apply()
    }


    private fun serialize(entries: List<StoredLyricsTranslation>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            if (isVaultId(entry.songId)) return@forEach
            array.put(
                JSONObject().apply {
                    put("songId", entry.songId)
                    put("lang", entry.lang)
                    put("sourceHash", entry.sourceHash)
                    put("text", entry.text)
                    put("updatedAt", entry.updatedAt)
                }
            )
        }
        return array.toString()
    }

    private fun parse(raw: String?): List<StoredLyricsTranslation> {
        if (raw.isNullOrBlank()) return emptyList()
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val result = mutableListOf<StoredLyricsTranslation>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val text = obj.optString("text")
            if (text.isBlank()) continue
            val songId = obj.optLong("songId", -1L)
            if (songId < 0L || isVaultId(songId)) continue
            val lang = obj.optString("lang").trim()
            val hash = obj.optString("sourceHash").trim()
            if (lang.isEmpty() || hash.isEmpty()) continue
            result.add(
                StoredLyricsTranslation(
                    songId = songId,
                    lang = lang,
                    sourceHash = hash,
                    text = text.take(MAX_TEXT_CHARS),
                    updatedAt = obj.optLong("updatedAt", 0L)
                )
            )
            if (result.size >= MAX_ENTRIES) break
        }
        return result
    }

    companion object {
        private const val PREFS_NAME = "lyrics_translations"
        private const val KEY_ENTRIES = "entries_json"
        const val MAX_ENTRIES = 200
        private const val MAX_TEXT_CHARS = 200_000

        private fun isVaultId(songId: Long): Boolean = songId >= VaultSong.VAULT_ID_BASE

        fun sourceHash(source: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(source.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}
