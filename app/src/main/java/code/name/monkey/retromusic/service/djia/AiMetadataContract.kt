package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.model.Song
import org.json.JSONException
import org.json.JSONObject

class AiProviderException(
    message: String,
    val provider: AiProviderId? = null,
    cause: Throwable? = null,
    val httpCode: Int? = null
) : Exception(message, cause)

internal object AiMetadataContract {
    const val MAX_FIELD_LENGTH = 200
    const val MIN_YEAR = 1880
    const val MAX_YEAR = 2100

    fun currentTags(song: Song, currentGenre: String?): JSONObject = JSONObject().apply {
        putIfPresent("title", song.title)
        putIfPresent("artist", song.artistName)
        putIfPresent("album", song.albumName)
        if (song.year > 0) put("year", song.year)
        putIfPresent("genre", currentGenre)
    }

    fun userPrompt(song: Song, currentGenre: String?): String = JSONObject()
        .put("current_tags", currentTags(song, currentGenre))
        .toString()

    fun systemPrompt(): String =
        "Proponé metadata musical solo si los datos de entrada la respaldan. " +
            "No inventes campos inciertos. Respondé únicamente JSON con title, artist, " +
            "album, year y genre; usá null para campos inciertos."

    fun parseSuggestion(content: String, provider: AiProviderId): AiMetadataSuggestion {
        val start = content.indexOf('{')
        val end = content.lastIndexOf('}')
        if (start < 0 || end <= start) {
            throw AiProviderException("El proveedor no devolvió un objeto JSON.", provider)
        }
        val json = try {
            JSONObject(content.substring(start, end + 1))
        } catch (e: JSONException) {
            throw AiProviderException("El proveedor devolvió metadata inválida.", provider, e)
        }
        val suggestion = AiMetadataSuggestion(
            title = json.safeString("title"),
            artist = json.safeString("artist"),
            album = json.safeString("album"),
            year = json.optInt("year", -1).takeIf { it in MIN_YEAR..MAX_YEAR },
            genre = json.safeString("genre")
        )
        if (suggestion.title == null && suggestion.artist == null && suggestion.album == null &&
            suggestion.year == null && suggestion.genre == null
        ) {
            throw AiProviderException("El proveedor no devolvió campos utilizables.", provider)
        }
        return suggestion
    }

    private fun JSONObject.putIfPresent(key: String, value: String?) {
        value?.trim()?.takeIf(String::isNotEmpty)?.let { put(key, it.take(MAX_FIELD_LENGTH)) }
    }

    private fun JSONObject.safeString(key: String): String? =
        optString(key)
            .trim()
            .takeIf { it.isNotEmpty() && it != "null" }
            ?.take(MAX_FIELD_LENGTH)
}
