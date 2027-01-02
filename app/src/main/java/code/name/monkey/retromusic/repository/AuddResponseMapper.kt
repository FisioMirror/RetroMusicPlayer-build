package code.name.monkey.retromusic.repository

import code.name.monkey.retromusic.network.AuddResponse
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject

internal object AuddResponseMapper {
    fun toTrack(response: AuddResponse, durationSeconds: Int = 0): IdentifiedTrack? {
        val root = response.result.asObjectOrNull() ?: return null
        val apple = root.getObject("apple_music")
        val musicBrainz = root.getObject("musicbrainz")
        val title = root.string("title", "name")
            ?: apple.string("name", "title")
            ?: musicBrainz.string("title", "name")
        val artist = root.string("artist", "artist_name")
            ?: apple.string("artistName", "artist")
            ?: musicBrainz.string("artist", "artistName")
            ?: musicBrainz.artistCredit()
        if (title.isNullOrBlank() && artist.isNullOrBlank()) return null
        val album = root.string("album", "album_name")
            ?: apple.string("albumName", "album")
            ?: musicBrainz.string("album", "release")
        val releaseDate = root.string("release_date", "releaseDate")
            ?: apple.string("releaseDate", "year")
            ?: musicBrainz.string("first_release_date", "release_date")
        val mbid = root.string("musicbrainz_id", "mbid", "recording_id")
            ?: musicBrainz.string("id", "recording_id")
        val duration = durationSeconds.takeIf { it > 0 }
            ?: apple.long("durationInMillis", "duration_in_millis")?.div(1000L)?.toInt()
            ?: root.long("duration", "duration_seconds")?.toInt()
        val score = root.double("confidence", "score")?.let { value ->
            if (value in 0.0..1.0) (value * 100.0).toFloat() else value.toFloat()
        }?.coerceIn(0f, 100f) ?: 100f
        return IdentifiedTrack(
            acoustId = null,
            mbid = mbid,
            title = title,
            artist = artist,
            album = album,
            genre = apple.string("primaryGenreName", "genre", "genreName")
                ?: musicBrainz.genre(),
            year = releaseDate?.year(),
            score = score,
            durationSeconds = duration ?: 0,
            coverUrl = apple.string("artworkUrl100", "artworkUrl60", "artworkUrl")
                ?: apple.getObject("artwork")?.string("url"),
            source = "AudD",
            previewUrl = apple.string("previewUrl", "preview")
        )
    }

    fun errorMessage(response: AuddResponse): String? {
        if (response.status.equals("success", ignoreCase = true)) return null
        val error = response.error
        val message = when {
            error == null || error.isJsonNull -> null
            error.isJsonPrimitive -> error.asString
            error.isJsonObject -> error.asJsonObject.string("message", "error", "detail")
            else -> null
        }
        return message?.takeIf(String::isNotBlank) ?: "AudD returned an error"
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? =
        this?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject?.getObject(key: String): JsonObject? =
        this?.get(key).asObjectOrNull()

    private fun JsonObject?.string(vararg keys: String): String? {
        if (this == null) return null
        for (key in keys) {
            val value = get(key) ?: continue
            if (value.isJsonPrimitive) {
                val text = value.asString.trim()
                if (text.isNotBlank()) return text
            }
            if (value.isJsonObject) {
                val nested = value.asJsonObject.string("name", "title")
                if (!nested.isNullOrBlank()) return nested
            }
        }
        return null
    }

    private fun JsonObject?.long(vararg keys: String): Long? {
        if (this == null) return null
        for (key in keys) {
            val value = get(key) ?: continue
            if (value.isJsonPrimitive) {
                val number = value.asString.toLongOrNull() ?: value.asJsonPrimitive.asDoubleOrNull()?.toLong()
                if (number != null) return number
            }
        }
        return null
    }

    private fun JsonObject?.double(vararg keys: String): Double? {
        if (this == null) return null
        for (key in keys) {
            val value = get(key) ?: continue
            if (value.isJsonPrimitive) {
                val number = value.asString.toDoubleOrNull() ?: value.asJsonPrimitive.asDoubleOrNull()
                if (number != null) return number
            }
        }
        return null
    }

    private fun com.google.gson.JsonPrimitive.asDoubleOrNull(): Double? = try {
        asDouble
    } catch (_: Exception) {
        null
    }

    private fun String.year(): Int? = take(4).toIntOrNull()

    private fun JsonObject?.artistCredit(): String? {
        val array = this?.get("artist_credit") as? JsonArray ?: return null
        return array.mapNotNull { element ->
            when {
                element.isJsonPrimitive -> element.asString.trim().takeIf(String::isNotBlank)
                element.isJsonObject -> element.asJsonObject.string("name", "title")
                    ?: element.asJsonObject.getObject("artist")?.string("name")
                else -> null
            }
        }.joinToString(", ").takeIf(String::isNotBlank)
    }

    private fun JsonObject?.genre(): String? {
        val array = this?.get("genres") as? JsonArray ?: return null
        return array.mapNotNull { element ->
            if (element.isJsonObject) element.asJsonObject.string("name")
            else if (element.isJsonPrimitive) element.asString.trim().takeIf(String::isNotBlank)
            else null
        }.firstOrNull()
    }
}
