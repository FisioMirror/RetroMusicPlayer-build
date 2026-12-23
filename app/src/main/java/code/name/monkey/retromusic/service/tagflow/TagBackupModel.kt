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

package code.name.monkey.retromusic.service.tagflow

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

const val TAG_BACKUP_APP = "RetroMusicPlayer"
const val TAG_BACKUP_SCHEMA = 1
const val TAG_BACKUP_MAX_SONGS = 20_000

/**
 * Canción de un backup de solo etiquetas.
 *
 * @param path ruta absoluta del archivo de audio (siempre absoluta; relativas se rechazan en [sanitizeSong]).
 * @param title, artist, album, albumArtist, composer, genre valores de etiqueta; vacío = desconocido.
 * @param year año; <= 0 = desconocido (se normaliza a 0 en [sanitizeSong]).
 * @param trackNumber número de pista; <= 0 = desconocido (se normaliza a 0 en [sanitizeSong]).
 */
data class TagBackupSong(
    val path: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val composer: String,
    val year: Int,
    val genre: String,
    val trackNumber: Int
)

/**
 * Backup versionado de solo etiquetas.
 *
 * @param app siempre "RetroMusicPlayer".
 * @param schema versión del esquema (1 en esta versión).
 * @param includesVault siempre `false` (Regla 8: el baúl privado nunca viaja en el backup).
 * @param exportedAt marca de tiempo de exportación (ms epoch).
 * @param count cantidad de canciones (siempre igual a [songs].size).
 * @param songs canciones del backup.
 */
data class TagBackup(
    val app: String = TAG_BACKUP_APP,
    val schema: Int = TAG_BACKUP_SCHEMA,
    val includesVault: Boolean = false,
    val exportedAt: Long = System.currentTimeMillis(),
    val count: Int,
    val songs: List<TagBackupSong>
)

/** Resultado de decodificación de un backup de etiquetas. */
sealed class TagBackupDecodeResult {
    data class Success(val backup: TagBackup) : TagBackupDecodeResult()
    data class Invalid(val reason: TagBackupInvalidReason) : TagBackupDecodeResult()
}

/** Motivo por el que un backup de etiquetas no se pudo importar. */
enum class TagBackupInvalidReason {
    NOT_JSON,            // no se parseó o no es un objeto JSON
    WRONG_APP,           // app != "RetroMusicPlayer"
    UNSUPPORTED_SCHEMA,  // schema != 1
    VAULT_FORBIDDEN,     // includesVault == true (Regla 8)
    MISSING_FIELDS,      // campo obligatorio ausente o de tipo inesperado
    EMPTY                // texto vacío o en blanco
}

/* ============================ Codificador (puro, determinista, sin Android) ============================ */

/**
 * Codifica un [TagBackup] a JSON con Gson. El orden de los campos es siempre el mismo
 * (JsonObject conserva el orden de inserción) y `includesVault` va siempre en `false`.
 */
fun encode(backup: TagBackup): String {
    val root = JsonObject()
    root.addProperty("app", backup.app)
    root.addProperty("schema", backup.schema)
    root.addProperty("includesVault", backup.includesVault)
    root.addProperty("exportedAt", backup.exportedAt)
    root.addProperty("count", backup.count)
    root.add("songs", songsToJson(backup.songs))
    return GsonBuilder().setPrettyPrinting().create().toJson(root)
}

private fun songsToJson(songs: List<TagBackupSong>): JsonArray =
    JsonArray().apply { songs.forEach { add(songToJson(it)) } }

private fun songToJson(s: TagBackupSong): JsonObject =
    JsonObject().apply {
        addProperty("path", s.path)
        addProperty("title", s.title)
        addProperty("artist", s.artist)
        addProperty("album", s.album)
        addProperty("albumArtist", s.albumArtist)
        addProperty("composer", s.composer)
        addProperty("year", s.year)
        addProperty("genre", s.genre)
        addProperty("trackNumber", s.trackNumber)
    }

/* ============================ Decodificador (puro, estricto, sin excepciones hacia afuera) ============================ */

/**
 * Decodifica un texto JSON en un [TagBackup] validando estrictamente.
 * Nunca lanza excepción hacia afuera: cualquier problema se reporta como
 * [TagBackupDecodeResult.Invalid].
 *
 * Es tolerante a campos faltantes dentro de las canciones (valores por defecto razonables),
 * pero rechaza `app`/`schema` incorrectos, `includesVault == true` y estructura de canción inválida.
 * Las rutas relativas, con `..` o con caracteres de control no se rechazan acá (falta el Context
 * para chequear el baúl): se dejan pasar y [sanitizeSong] las descarta al usarlas.
 */
fun decode(text: String): TagBackupDecodeResult {
    if (text.isNullOrBlank()) {
        return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.EMPTY)
    }
    return try {
        val element = JsonParser.parseString(text)
        if (!element.isJsonObject) {
            TagBackupDecodeResult.Invalid(TagBackupInvalidReason.NOT_JSON)
        } else {
            decodeObject(element.asJsonObject)
        }
    } catch (e: Exception) {
        TagBackupDecodeResult.Invalid(TagBackupInvalidReason.NOT_JSON)
    }
}

private fun decodeObject(obj: JsonObject): TagBackupDecodeResult {
    // app (obligatorio, string exacto)
    val app = requireString(obj, "app") ?: return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.MISSING_FIELDS)
    if (app != TAG_BACKUP_APP) {
        return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.WRONG_APP)
    }

    // schema (obligatorio, entero == 1)
    val schema = requireInt(obj, "schema") ?: return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.MISSING_FIELDS)
    if (schema != TAG_BACKUP_SCHEMA) {
        return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.UNSUPPORTED_SCHEMA)
    }

    // includesVault (obligatorio, debe ser false)
    val includesVault = requireBoolean(obj, "includesVault") ?: return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.MISSING_FIELDS)
    if (includesVault) {
        return TagBackupDecodeResult.Invalid(TagBackupInvalidReason.VAULT_FORBIDDEN)
    }

    val songs = decodeSongs(obj.get("songs"))
    val exportedAt = requireLong(obj, "exportedAt") ?: System.currentTimeMillis()
    // `count` es opcional/metadato: se prefiere songs.size como fuente de verdad.

    return TagBackupDecodeResult.Success(
        TagBackup(
            app = app,
            schema = schema,
            includesVault = includesVault,
            exportedAt = exportedAt,
            count = songs.size,
            songs = songs
        )
    )
}

private fun decodeSongs(elem: JsonElement?): List<TagBackupSong> {
    val e = elem ?: return emptyList() // faltante → sin canciones
    if (!e.isJsonArray) return emptyList() // tipo raro → ignora la sección (tolerante)
    val arr = e.asJsonArray
    val list = mutableListOf<TagBackupSong>()
    for (i in 0 until arr.size()) {
        val item = arr.get(i)
        if (!item.isJsonObject) continue
        val o = item.asJsonObject
        val path = requireString(o, "path") ?: continue // canción sin ruta no se puede restaurar: se salta
        list += TagBackupSong(
            path = path,
            title = requireString(o, "title") ?: "",
            artist = requireString(o, "artist") ?: "",
            album = requireString(o, "album") ?: "",
            albumArtist = requireString(o, "albumArtist") ?: "",
            composer = requireString(o, "composer") ?: "",
            year = requireInt(o, "year") ?: 0,
            genre = requireString(o, "genre") ?: "",
            trackNumber = requireInt(o, "trackNumber") ?: 0
        )
    }
    return list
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

/* ============================ Validación de rutas y saneado (puro, sin Android) ============================ */

/**
 * Heurística ligera sin [Context]: detecta rutas que probablemente apunten al baúl privado
 * (segmento `/vault/` o nombres típicos `.vault*` como carpeta/archivo).
 *
 * La validación real contra el baúl la hace
 * `code.name.monkey.retromusic.service.vault.VaultCryptoStore.isVaultFile(context, File)` en
 * el repositorio, que sí tiene [Context]. Esta función solo avisa de candidatos obvios.
 */
fun suspiciousVaultPath(path: String): Boolean {
    if (path.isNullOrBlank()) return false
    val lower = path.lowercase()
    return lower.contains("/vault/") ||
        lower.endsWith("/vault") ||
        lower.contains("/.vault") ||
        java.io.File(path).name.lowercase().startsWith(".vault")
}

/**
 * Valida la estructura de una ruta sin Android: debe ser absoluta, sin componentes `..` y
 * sin caracteres de control.
 */
private fun isValidPath(path: String): Boolean {
    if (path.isBlank()) return false
    if (!path.startsWith(java.io.File.separator)) return false // absoluta
    if (path.split("/").toSet().contains("..")) return false // sin traversal
    return !path.any { it <= '\u001F' || it == '\u007F' } // sin caracteres de control
}

/**
 * Sanea una [TagBackupSong] leída de un backup.
 *
 * Devuelve `null` si la ruta es inválida (relativa, con `..` o con caracteres de control),
 * para que esa canción se descarte y nunca se escriba en un lugar inesperado.
 * Aplica `trim` a todos los strings; año y número de pista negativos se normalizan a 0.
 */
fun sanitizeSong(s: TagBackupSong): TagBackupSong? {
    val path = s.path.trim()
    if (!isValidPath(path)) return null
    return TagBackupSong(
        path = path,
        title = s.title.trim(),
        artist = s.artist.trim(),
        album = s.album.trim(),
        albumArtist = s.albumArtist.trim(),
        composer = s.composer.trim(),
        year = s.year.coerceAtLeast(0),
        genre = s.genre.trim(),
        trackNumber = s.trackNumber.coerceAtLeast(0)
    )
}
