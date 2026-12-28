/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */

package code.name.monkey.retromusic.service.djia

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.StatsRepository
import code.name.monkey.retromusic.service.tagflow.TagSnapshotStore
import code.name.monkey.retromusic.service.vault.VaultCryptoStore
import code.name.monkey.retromusic.service.vault.VaultSong
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.PreferenceUtil
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets

/**
 * DJ-D4 — Motor de exportación/importación del Modo Cápsula.
 *
 * Separa la lógica pura (codificación/decodificación JSON, sin Android) del I/O
 * de Android (URIs de SAF). Ninguna función lee ni escribe el baúl privado:
 * Regla 8. Las funciones de I/O están marcadas como suspensivas y no se
 * prueban en JVM (requieren Android).
 */

/* ============================ Resultado de decodificación ============================ */

sealed class CapsuleDecodeResult {
    data class Success(val model: CapsuleExport) : CapsuleDecodeResult()
    data class Invalid(val reason: CapsuleInvalidReason) : CapsuleDecodeResult()
}

/** Motivo por el que una cápsula no se pudo importar. */
enum class CapsuleInvalidReason {
    NOT_JSON,            // no se parseó o no es un objeto JSON
    WRONG_APP,           // app != "RetroMusicPlayer"
    UNSUPPORTED_SCHEMA,  // schema != 1 (0, negativo o versión futura no soportada)
    VAULT_FORBIDDEN,     // includesVault == true (Regla 8: el baúl nunca viaja en la cápsula)
    MISSING_FIELDS       // campo obligatorio ausente o de tipo inesperado
}

/* ============================ Codificador (puro, determinista) ============================ */

const val CAPSULE_FILE_NAME = "retromusic-capsula.json"
const val CAPSULE_MIME_TYPE = "application/json"

/** Codifica una [CapsuleExport] a JSON lindo y determinista, siempre con `includesVault: false`. */
fun encode(model: CapsuleExport): String {
    val root = JsonObject()
    root.addProperty("app", model.app)
    root.addProperty("schema", model.schema)
    root.addProperty("exportedAt", model.exportedAt)
    root.addProperty("includesVault", false)

    root.add("taste", tasteToJson(model.taste))
    root.add("rename", renameToJson(model.rename))
    root.add("playlists", playlistsToJson(model.playlists))
    root.add("beforeAfter", beforeAfterToJson(model.beforeAfter))

    return GsonBuilder().setPrettyPrinting().create().toJson(root)
}

private fun tasteToJson(t: CapsuleTaste): JsonObject {
    val o = JsonObject()
    o.addProperty("totalEvents", t.totalEvents)
    o.addProperty("completedEvents", t.completedEvents)
    o.addProperty("skippedEvents", t.skippedEvents)
    o.addProperty("quickSkippedEvents", t.quickSkippedEvents)
    o.add("topArtists", arrayOfJson(t.topArtists.map { weightToJson(it) }))
    o.add("topGenres", arrayOfJson(t.topGenres.map { weightToJson(it) }))
    val mainDayPart = t.mainDayPart
    if (mainDayPart != null) {
        o.addProperty("mainDayPart", mainDayPart)
    } else {
        o.add("mainDayPart", JsonNull.INSTANCE)
    }
    o.addProperty("activeDays", t.activeDays)
    o.addProperty("currentStreakDays", t.currentStreakDays)
    o.addProperty("longestStreakDays", t.longestStreakDays)
    return o
}

private fun weightToJson(w: CapsuleTasteWeight): JsonObject =
    JsonObject().apply {
        addProperty("name", w.name)
        addProperty("weight", w.weight)
    }

private fun renameToJson(r: CapsuleRename): JsonObject =
    JsonObject().apply {
        val lastPattern = r.lastPattern
        if (lastPattern != null) {
            addProperty("lastPattern", lastPattern)
        } else {
            add("lastPattern", JsonNull.INSTANCE)
        }
    }

private fun playlistsToJson(p: CapsulePlaylists): JsonObject =
    JsonObject().apply {
        add("items", arrayOfJson(p.items.map { JsonPrimitive(it) }))
    }

private fun beforeAfterToJson(b: CapsuleBeforeAfter): JsonObject =
    JsonObject().apply {
        add("entries", arrayOfJson(b.entries.map { entryToJson(it) }))
    }

private fun entryToJson(e: CapsuleBeforeAfterEntry): JsonObject =
    JsonObject().apply {
        addProperty("songId", e.songId)
        addProperty("field", e.field)
        addProperty("before", e.before)
        addProperty("after", e.after)
    }

private fun arrayOfJson(elements: List<JsonElement>): JsonArray =
    JsonArray().apply { elements.forEach { add(it) } }

/* ============================ Decodificador (puro, estricto, sin excepciones hacia afuera) ============================ */

const val MAX_PATTERN_CHARS = 120

/**
 * Decodifica un texto JSON en una [CapsuleExport] validando estrictamente.
 * Nunca lanza excepción hacia afuera: cualquier problema se reporta como
 * [CapsuleDecodeResult.Invalid].
 */
fun decode(text: String): CapsuleDecodeResult {
    return try {
        val element = JsonParser.parseString(text)
        if (!element.isJsonObject) {
            CapsuleDecodeResult.Invalid(CapsuleInvalidReason.NOT_JSON)
        } else {
            decodeObject(element.asJsonObject)
        }
    } catch (e: Exception) {
        CapsuleDecodeResult.Invalid(CapsuleInvalidReason.NOT_JSON)
    }
}

private fun decodeObject(obj: JsonObject): CapsuleDecodeResult {
    // app (obligatorio, string exacto)
    val app = requireString(obj, "app") ?: return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.MISSING_FIELDS)
    if (app != CapsuleModel.APP) {
        return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.WRONG_APP)
    }

    // schema (obligatorio, entero == 1)
    val schema = requireInt(obj, "schema") ?: return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.MISSING_FIELDS)
    if (schema != CapsuleModel.SCHEMA) {
        return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.UNSUPPORTED_SCHEMA)
    }

    // includesVault (obligatorio, debe ser false)
    val includesVault = requireBoolean(obj, "includesVault") ?: return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.MISSING_FIELDS)
    if (includesVault) {
        return CapsuleDecodeResult.Invalid(CapsuleInvalidReason.VAULT_FORBIDDEN)
    }

    // Secciones opcionales: tolerantes a futuro, faltantes usan defaults.
    val taste = decodeTaste(obj.get("taste"))
    val rename = decodeRename(obj.get("rename"))
    val playlists = decodePlaylists(obj.get("playlists"))
    val beforeAfter = decodeBeforeAfter(obj.get("beforeAfter"))

    val exportedAt = requireLong(obj, "exportedAt") ?: System.currentTimeMillis()

    return CapsuleDecodeResult.Success(
        CapsuleExport(
            app = app,
            schema = schema,
            exportedAt = exportedAt,
            includesVault = includesVault,
            taste = taste,
            rename = rename,
            playlists = playlists,
            beforeAfter = beforeAfter
        )
    )
}

/** String obligatorio: nulo si falta o no es string primitivo. */
private fun requireString(obj: JsonObject, name: String): String? {
    val elem = obj.get(name) ?: return null
    return if (elem.isJsonPrimitive && elem.asJsonPrimitive.isString) elem.asString else null
}

/** Entero obligatorio: nulo si falta, no es número, o no es entero exacto. */
private fun requireInt(obj: JsonObject, name: String): Int? {
    val elem = obj.get(name) ?: return null
    if (!(elem.isJsonPrimitive && elem.asJsonPrimitive.isNumber)) return null
    val d = elem.asDouble
    if (!d.isFinite() || d < Int.MIN_VALUE.toDouble() || d > Int.MAX_VALUE.toDouble()) return null
    val asInt = d.toInt()
    return if (d == asInt.toDouble()) asInt else null
}

/** Long opcional: nulo si falta o no es número. */
private fun requireLong(obj: JsonObject, name: String): Long? {
    val elem = obj.get(name) ?: return null
    return if (elem.isJsonPrimitive && elem.asJsonPrimitive.isNumber) elem.asLong else null
}

/** Booleano obligatorio: nulo si falta o no es booleano primitivo. */
private fun requireBoolean(obj: JsonObject, name: String): Boolean? {
    val elem = obj.get(name) ?: return null
    return if (elem.isJsonPrimitive && elem.asJsonPrimitive.isBoolean) elem.asBoolean else null
}

private fun requireFloat(obj: JsonObject, name: String): Float? {
    val elem = obj.get(name) ?: return null
    return if (elem.isJsonPrimitive && elem.asJsonPrimitive.isNumber) elem.asFloat else null
}

private fun decodeTaste(elem: JsonElement?): CapsuleTaste {
    val e = elem ?: return CapsuleTaste() // faltante → default (tolerante)
    if (!e.isJsonObject) return CapsuleTaste() // tipo raro → default
    val obj = e.asJsonObject
    return CapsuleTaste(
        totalEvents = requireInt(obj, "totalEvents") ?: 0,
        completedEvents = requireInt(obj, "completedEvents") ?: 0,
        skippedEvents = requireInt(obj, "skippedEvents") ?: 0,
        quickSkippedEvents = requireInt(obj, "quickSkippedEvents") ?: 0,
        topArtists = decodeWeights(obj.get("topArtists")),
        topGenres = decodeWeights(obj.get("topGenres")),
        mainDayPart = requireString(obj, "mainDayPart"),
        activeDays = requireInt(obj, "activeDays") ?: 0,
        currentStreakDays = requireInt(obj, "currentStreakDays") ?: 0,
        longestStreakDays = requireInt(obj, "longestStreakDays") ?: 0
    )
}

private fun decodeWeights(elem: JsonElement?): List<CapsuleTasteWeight> {
    val e = elem ?: return emptyList() // faltante → sin datos
    if (!e.isJsonArray) return emptyList() // tipo raro → ignora la sección
    val arr = e.asJsonArray
    val list = mutableListOf<CapsuleTasteWeight>()
    for (i in 0 until arr.size()) {
        val item = arr.get(i)
        if (!item.isJsonObject) continue
        val o = item.asJsonObject
        val name = requireString(o, "name") ?: continue
        val weight = requireFloat(o, "weight") ?: 0f
        list += CapsuleTasteWeight(name, weight)
    }
    return list
}

private fun decodeRename(elem: JsonElement?): CapsuleRename {
    val e = elem ?: return CapsuleRename() // faltante → default
    if (!e.isJsonObject) return CapsuleRename() // tipo raro → default
    val obj = e.asJsonObject
    val lastPattern = requireString(obj, "lastPattern")
    return CapsuleRename(sanitizeLastPattern(lastPattern))
}

private fun decodePlaylists(elem: JsonElement?): CapsulePlaylists {
    if (elem == null || !elem.isJsonObject) return CapsulePlaylists()
    val items = elem.asJsonObject.get("items") ?: return CapsulePlaylists()
    if (!items.isJsonArray) return CapsulePlaylists()
    val names = mutableListOf<String>()
    for (item in items.asJsonArray) {
        if (!item.isJsonPrimitive || !item.asJsonPrimitive.isString) continue
        val name = item.asString.trim()
        if (name.isNotEmpty() && name !in names) names += name
    }
    return CapsulePlaylists(names)
}

private fun decodeBeforeAfter(elem: JsonElement?): CapsuleBeforeAfter {
    if (elem == null || !elem.isJsonObject) return CapsuleBeforeAfter()
    val entries = elem.asJsonObject.get("entries") ?: return CapsuleBeforeAfter()
    if (!entries.isJsonArray) return CapsuleBeforeAfter()
    val result = mutableListOf<CapsuleBeforeAfterEntry>()
    for (item in entries.asJsonArray) {
        if (!item.isJsonObject || result.size >= 1_000) continue
        val obj = item.asJsonObject
        val songId = requireLong(obj, "songId") ?: continue
        val field = requireString(obj, "field") ?: continue
        val before = requireString(obj, "before") ?: continue
        val after = requireString(obj, "after") ?: continue
        result += CapsuleBeforeAfterEntry(songId, field, before, after)
    }
    return CapsuleBeforeAfter(result)
}

/**
 * Devuelve [imported] si no es nulo (ya viene saneado del decodificador), si no
 * [current]. Usado al importar para conservar o reemplazar el patrón guardado.
 */
fun mergeLastPattern(current: String?, imported: String?): String? =
    imported ?: current

/* ============================ I/O Android (SAF, requiere Android, no testeado en JVM) ============================ */

/** Exporta la cápsula al URI de SAF dado y devuelve el JSON escrito. */
suspend fun exportCapsuleToUri(
    context: Context,
    statsRepository: StatsRepository,
    uri: Uri,
    nowMs: Long = System.currentTimeMillis(),
    repository: Repository? = null
): String {
    val events = withContext(Dispatchers.IO) {
        val now = nowMs
        val from = now - 90L * 24 * 60 * 60 * 1000
        statsRepository.getEvents(from, now, includeVault = false)
    }
    val profile = TasteProfile.fromEvents(events, nowMs = nowMs)
    val (playlistItems, beforeAfterEntries) = if (repository == null) {
        emptyList<String>() to emptyList<CapsuleBeforeAfterEntry>()
    } else {
        withContext(Dispatchers.IO) {
            fun isPublic(id: Long, path: String): Boolean =
                !VaultSong.isVaultId(id) && runCatching {
                    !VaultCryptoStore.isVaultPath(context, path)
                }.getOrDefault(false)

            val playlists = repository.fetchPlaylistWithSongs()
                .filter { playlist ->
                    playlist.songs.isNotEmpty() && playlist.songs.all { song ->
                        isPublic(song.id, song.data)
                    }
                }
                .map { it.playlistEntity.playlistName }
                .filter { it.isNotBlank() }
                .distinct()
                .sorted()

            val snapshots = TagSnapshotStore(context).latest()
            val songsByPath = if (snapshots.isEmpty()) emptyMap() else repository.allSongs()
                .filterNot { it.isVaultContent(context) }
                .associateBy { File(it.data).absolutePath }
            val entries = mutableListOf<CapsuleBeforeAfterEntry>()
            for (snapshot in snapshots) {
                if (VaultCryptoStore.isVaultPath(context, snapshot.path)) continue
                val file = File(snapshot.path)
                val song = songsByPath[file.absolutePath] ?: continue
                if (!file.isFile || !file.canRead()) continue
                val tag = runCatching { AudioFileIO.read(file).tag }.getOrNull() ?: continue
                for (field in snapshot.fields) {
                    val key = runCatching { FieldKey.valueOf(field.key) }.getOrNull() ?: continue
                    val after = runCatching { tag.getFirst(key) }.getOrNull().orEmpty()
                    if (after != field.value) {
                        entries += CapsuleBeforeAfterEntry(
                            songId = song.id,
                            field = field.key,
                            before = field.value,
                            after = after
                        )
                    }
                }
            }
            playlists to entries.take(1_000)
        }
    }
    val model = buildCapsule(profile, PreferenceUtil.renameLastPattern, nowMs).copy(
        playlists = CapsulePlaylists(playlistItems),
        beforeAfter = CapsuleBeforeAfter(beforeAfterEntries)
    )
    val json = encode(model)
    writeTextToUri(context, uri, json)
    return json
}

/** Importa la cápsula desde el URI de SAF dado. Devuelve el resultado de decodificación. */
suspend fun importCapsuleFromUri(context: Context, uri: Uri): CapsuleDecodeResult {
    val text = withContext(Dispatchers.IO) { readTextFromUri(context, uri) }
    return decode(text)
}

/** Escribe texto UTF-8 en un URI de SAF sin dejar archivo parcial. */
private suspend fun writeTextToUri(context: Context, uri: Uri, text: String) {
    withContext(Dispatchers.IO) {
        val out = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("No se pudo abrir el URI para escritura")
        OutputStreamWriter(out, StandardCharsets.UTF_8).use { writer ->
            writer.write(text)
            writer.flush()
        }
    }
}

/** Lee texto UTF-8 desde un URI de SAF. */
private suspend fun readTextFromUri(context: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("No se pudo abrir el URI para lectura")
        input.bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
    }
