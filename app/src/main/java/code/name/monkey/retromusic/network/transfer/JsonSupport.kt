/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

internal fun parseJsonObject(body: String): JsonObject {
    val root = JsonParser.parseString(body)
    if (!root.isJsonObject) throw TransferApiException(0, "El servicio devolvió una respuesta inválida")
    return root.asJsonObject
}

internal fun JsonObject.stringOrNull(key: String): String? {
    val value = get(key) ?: return null
    if (value.isJsonNull || !value.isJsonPrimitive) return null
    return runCatching { value.asString }.getOrNull()?.takeIf { it.isNotBlank() }
}

internal fun JsonObject.intOrNull(key: String): Int? {
    val value = get(key) ?: return null
    if (value.isJsonNull || !value.isJsonPrimitive) return null
    return runCatching { value.asInt }.getOrNull()
}

internal fun JsonObject.boolOrNull(key: String): Boolean? {
    val value = get(key) ?: return null
    if (value.isJsonNull || !value.isJsonPrimitive) return null
    return runCatching { value.asBoolean }.getOrNull()
}

internal fun JsonObject.obj(key: String): JsonObject? {
    val value = get(key) ?: return null
    return value.takeIf(JsonElement::isJsonObject)?.asJsonObject
}

internal fun JsonObject.array(key: String): JsonArray? {
    val value = get(key) ?: return null
    return value.takeIf(JsonElement::isJsonArray)?.asJsonArray
}

internal fun JsonElement.asObjectOrNull(): JsonObject? =
    takeIf(JsonElement::isJsonObject)?.asJsonObject

internal fun encodeQuery(value: String): String = java.net.URLEncoder
    .encode(value, Charsets.UTF_8.name())
    .replace("+", "%20")
