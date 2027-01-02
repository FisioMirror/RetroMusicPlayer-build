package code.name.monkey.retromusic.service.staging

import code.name.monkey.retromusic.util.TitleCleaner
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser

enum class PlaylistDraftStatus {
    PENDING,
    MATCHED,
    NEEDS_REVIEW,
    UNMATCHED,
    EXCLUDED
}

data class PlaylistDraftTrack(
    val position: Int,
    val title: String,
    val artist: String = "",
    val album: String? = null,
    val durationSeconds: Int? = null,
    val status: PlaylistDraftStatus = PlaylistDraftStatus.PENDING,
    val score: Float = 0f,
    val matchedSongId: Long? = null,
    val provider: String? = null,
    val providerId: String? = null,
    val note: String? = null,
    val rawLine: String = ""
)

data class PlaylistDraftDiffEntry(
    val position: Int,
    val before: PlaylistDraftTrack?,
    val after: PlaylistDraftTrack?
)

data class PlaylistDraft(
    val name: String,
    val source: String = "text",
    val tracks: List<PlaylistDraftTrack> = emptyList(),
    val errors: List<String> = emptyList()
) {
    fun editTrack(
        position: Int,
        edit: (PlaylistDraftTrack) -> PlaylistDraftTrack
    ): PlaylistDraft {
        var found = false
        val updated = tracks.map { track ->
            if (track.position != position) {
                track
            } else {
                found = true
                edit(track).copy(
                    position = position,
                    status = PlaylistDraftStatus.PENDING,
                    score = 0f,
                    matchedSongId = null,
                    provider = null,
                    providerId = null,
                    note = null
                )
            }
        }
        return if (found) copy(tracks = updated) else this
    }

    fun removeTrack(position: Int): PlaylistDraft =
        copy(tracks = tracks.filterNot { it.position == position })

    fun setExcluded(position: Int, excluded: Boolean): PlaylistDraft = copy(
        tracks = tracks.map { track ->
            if (track.position != position) track else track.copy(
                status = if (excluded) PlaylistDraftStatus.EXCLUDED else PlaylistDraftStatus.PENDING,
                score = 0f,
                matchedSongId = null,
                provider = null,
                providerId = null,
                note = null
            )
        }
    )

    fun matchTrack(position: Int, songId: Long, score: Float): PlaylistDraft = copy(
        tracks = tracks.map { track ->
            if (track.position != position) track else track.copy(
                status = PlaylistDraftStatus.MATCHED,
                score = score.coerceIn(0f, 100f),
                matchedSongId = songId,
                provider = "library",
                providerId = null,
                note = null
            )
        }
    )

    fun addTrack(track: PlaylistDraftTrack): PlaylistDraft {
        val position = (tracks.maxOfOrNull { it.position } ?: 0) + 1
        return copy(
            tracks = tracks + track.copy(
                position = position,
                status = PlaylistDraftStatus.PENDING,
                score = 0f,
                matchedSongId = null,
                provider = null,
                providerId = null,
                note = null
            )
        )
    }

    fun diff(other: PlaylistDraft): List<PlaylistDraftDiffEntry> {
        val positions = (tracks.map { it.position } + other.tracks.map { it.position })
            .distinct()
            .sorted()
        return positions.mapNotNull { position ->
            val before = tracks.firstOrNull { it.position == position }
            val after = other.tracks.firstOrNull { it.position == position }
            if (before == after) null else PlaylistDraftDiffEntry(position, before, after)
        }
    }
}

object PlaylistDraftParser {
    private val listPrefix = Regex("^(?:\\d+\\s*[.)]\\s+|[-*•]\\s+)")
    private val artistTitleSeparator = Regex("\\s+(?:-|–|—|\\|)\\s+")

    fun parse(text: String, name: String = "Importada"): PlaylistDraft {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return PlaylistDraft(name = name)
        return if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            parseJson(trimmed, name)
        } else {
            parseLines(text, name)
        }
    }

    private fun parseLines(text: String, name: String): PlaylistDraft {
        val errors = mutableListOf<String>()
        val tracks = mutableListOf<PlaylistDraftTrack>()
        var schema: CsvSchema? = null
        text.lineSequence().forEachIndexed { index, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            val content = line.replace(listPrefix, "").trim()
            if (content.isEmpty()) return@forEachIndexed
            if (schema == null && tracks.isEmpty()) {
                val header = csvHeader(content)
                if (header != null) {
                    schema = header
                    return@forEachIndexed
                }
            }
            val currentSchema = schema
            val parsed = when {
                currentSchema != null -> parseCsv(content, currentSchema)
                content.contains('\t') -> parseCsv(content, CsvSchema('\t', emptyList()))
                content.contains(';') && !artistTitleSeparator.containsMatchIn(content) ->
                    parseCsv(content, CsvSchema(';', emptyList()))
                else -> parseSeparated(content)
            }
            if (parsed == null) {
                errors += "Línea ${index + 1}: no se pudo interpretar"
            } else {
                tracks += parsed.copy(position = tracks.size + 1, rawLine = raw)
            }
        }
        return PlaylistDraft(name = name, source = "text", tracks = tracks, errors = errors)
    }

    private fun parseJson(text: String, fallbackName: String): PlaylistDraft {
        return try {
            val root = JsonParser.parseString(text)
            val obj = root.takeIf { it.isJsonObject }?.asJsonObject
            val array = root.takeIf { it.isJsonArray }?.asJsonArray
                ?: obj?.get("tracks")?.takeIf { it.isJsonArray }?.asJsonArray
                ?: return PlaylistDraft(
                    name = fallbackName,
                    source = "json",
                    errors = listOf("JSON: se esperaba un arreglo o un objeto con tracks")
                )
            val errors = mutableListOf<String>()
            val tracks = array.mapIndexedNotNull { index, element ->
                val track = jsonTrack(element)
                if (track == null) {
                    errors += "Elemento ${index + 1}: no se pudo interpretar"
                }
                track
            }.mapIndexed { index, track -> track.copy(position = index + 1) }
            val name = obj?.string("name")?.takeIf(String::isNotBlank) ?: fallbackName
            PlaylistDraft(name = name, source = "json", tracks = tracks, errors = errors)
        } catch (_: Exception) {
            PlaylistDraft(
                name = fallbackName,
                source = "json",
                errors = listOf("JSON inválido o estructura no reconocida")
            )
        }
    }

    private fun jsonTrack(element: JsonElement): PlaylistDraftTrack? {
        if (element.isJsonPrimitive && element.asJsonPrimitive.isString) {
            return parseSeparated(element.asString)?.copy(rawLine = element.asString)
        }
        if (!element.isJsonObject) return null
        val obj = element.asJsonObject
        val rawTitle = obj.string("title", "name", "track") ?: return null
        if (rawTitle.isBlank()) return null
        val duration = obj.string("durationSeconds", "duration", "length")
            ?.let(::parseDuration)
        return PlaylistDraftTrack(
            position = 0,
            title = cleanTitle(rawTitle),
            artist = obj.string("artist", "artistName")?.trim().orEmpty(),
            album = obj.string("album", "albumName")?.trim(),
            durationSeconds = duration,
            provider = obj.string("provider", "source"),
            providerId = obj.string("id", "providerId"),
            rawLine = element.toString()
        )
    }

    private fun parseSeparated(line: String): PlaylistDraftTrack? {
        val separator = artistTitleSeparator.find(line)
        val artist = separator?.let { line.substring(0, it.range.first).trim() }.orEmpty()
        val rawTitle = separator?.let { line.substring(it.range.last + 1).trim() } ?: line.trim()
        if (rawTitle.isBlank()) return null
        return PlaylistDraftTrack(
            position = 0,
            title = cleanTitle(rawTitle),
            artist = artist
        )
    }

    private data class CsvSchema(val delimiter: Char, val columns: List<String>)

    private fun csvHeader(line: String): CsvSchema? {
        val delimiter = when {
            line.contains('\t') -> '\t'
            line.contains(';') -> ';'
            line.contains(',') -> ','
            else -> return null
        }
        val columns = splitDelimited(line, delimiter)
        val normalized = columns.map(::normalizeHeader)
        if ("artist" !in normalized && "artistname" !in normalized) return null
        if ("title" !in normalized && "track" !in normalized && "name" !in normalized) return null
        return CsvSchema(delimiter, columns)
    }

    private fun parseCsv(line: String, schema: CsvSchema): PlaylistDraftTrack? {
        val values = splitDelimited(line, schema.delimiter)
        if (values.size < 2) return null
        fun column(vararg names: String): String? {
            val normalizedNames = names.map(::normalizeHeader)
            val index = schema.columns.indexOfFirst { normalizeHeader(it) in normalizedNames }
            return if (index >= 0) values.getOrNull(index)?.trim() else null
        }
        val rawTitle = column("title", "track", "name")
            ?: if (schema.columns.isEmpty()) values.getOrNull(1)?.trim() else null
        if (rawTitle.isNullOrBlank()) return null
        val artist = column("artist", "artist_name")
            ?: if (schema.columns.isEmpty()) values.getOrNull(0)?.trim().orEmpty() else ""
        val album = column("album", "album_name")
            ?: if (schema.columns.isEmpty()) values.getOrNull(2)?.trim() else null
        val rawDuration = column("duration", "durationseconds", "length")
            ?: if (schema.columns.isEmpty()) values.getOrNull(3)?.trim() else null
        return PlaylistDraftTrack(
            position = 0,
            title = cleanTitle(rawTitle),
            artist = artist.trim(),
            album = album?.takeIf(String::isNotBlank),
            durationSeconds = parseDuration(rawDuration)
        )
    }

    private fun splitDelimited(line: String, delimiter: Char): List<String> {
        val values = mutableListOf<String>()
        val current = StringBuilder()
        var quoted = false
        var index = 0
        while (index < line.length) {
            val char = line[index]
            when {
                char == '"' && quoted && index + 1 < line.length && line[index + 1] == '"' -> {
                    current.append('"')
                    index++
                }
                char == '"' -> quoted = !quoted
                char == delimiter && !quoted -> {
                    values += current.toString().trim()
                    current.clear()
                }
                else -> current.append(char)
            }
            index++
        }
        values += current.toString().trim()
        return values
    }

    private fun normalizeHeader(value: String): String = value.trim()
        .lowercase()
        .replace("_", "")
        .replace(" ", "")

    private fun cleanTitle(value: String): String = TitleCleaner.clean(value).trim()

    private fun parseDuration(value: String?): Int? {
        val normalized = value?.trim()?.takeIf(String::isNotBlank) ?: return null
        normalized.toIntOrNull()?.let {
            if (it >= 0) return it
        }
        val parts = normalized.split(":")
        if (parts.size !in 2..3) return null
        val numbers = mutableListOf<Int>()
        for (part in parts) {
            val number = part.toIntOrNull() ?: return null
            if (number < 0) return null
            numbers += number
        }
        return numbers.fold(0) { total, number -> total * 60 + number }
    }

    private fun JsonObject.string(vararg names: String): String? {
        for (name in names) {
            val element = get(name) ?: continue
            if (element.isJsonPrimitive) {
                val value = element.asString.trim()
                if (value.isNotEmpty()) return value
            }
        }
        return null
    }
}
