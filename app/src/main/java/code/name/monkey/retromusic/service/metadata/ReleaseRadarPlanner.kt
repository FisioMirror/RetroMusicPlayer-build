package code.name.monkey.retromusic.service.metadata

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class ReleaseRadarRelease(
    val id: String?,
    val title: String,
    val artist: String,
    val date: String?,
    val type: String?,
    val releaseGroupId: String? = null
)

data class ReleaseRadarResult(
    val releases: List<ReleaseRadarRelease>,
    val consultedArtists: Int,
    val failedArtists: Int
)

object ReleaseRadarPlanner {
    const val DEFAULT_WINDOW_DAYS = 30L
    const val MAX_ARTISTS = 10
    const val MAX_RELEASES = 50
    private const val DAY_MILLIS = 24L * 60L * 60L * 1000L
    private val blockedArtists = setOf(
        "unknown artist",
        "various artists",
        "unknown",
        "varios artistas",
        "artista desconocido"
    ).map { normalize(it) }.toSet()

    fun publicArtistNames(names: List<String>): List<String> {
        val seen = mutableSetOf<String>()
        val unique = names.map { it.trim() to normalize(it) }
            .filter { (name, key) -> name.isNotEmpty() && key.isNotEmpty() && key !in blockedArtists }
            .filter { (_, key) -> seen.add(key) }
            .map { (name, _) -> name }
        return unique.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it })
    }

    fun artistQuery(name: String): String =
        "artist:\"${name.trim().replace("\\", "\\\\").replace("\"", "\\\"")}\""

    fun artistNamesEqual(first: String?, second: String): Boolean {
        if (first == null) return false
        val firstKey = normalize(first)
        val secondKey = normalize(second)
        return firstKey.isNotEmpty() && firstKey == secondKey
    }

    fun plan(
        artist: String,
        releases: List<ReleaseRadarRelease>,
        nowMillis: Long = System.currentTimeMillis(),
        windowDays: Long = DEFAULT_WINDOW_DAYS
    ): List<ReleaseRadarRelease> {
        require(windowDays > 0L)
        val today = startOfDay(nowMillis)
        val startMillis = today - (windowDays - 1L) * DAY_MILLIS
        val endMillis = today + DAY_MILLIS - 1L
        val seen = mutableSetOf<String>()
        return releases.mapNotNull { release ->
            val title = release.title.trim()
            if (title.isEmpty()) return@mapNotNull null
            val rawDate = release.date?.trim()
            if (rawDate?.length != 10) return@mapNotNull null
            val date = parseDate(rawDate) ?: return@mapNotNull null
            if (date.time < startMillis || date.time > endMillis) return@mapNotNull null
            val key = release.id?.takeIf { it.isNotBlank() }?.let { "id:$it" }
                ?: "title:${normalize(title)}|date:${release.date}"
            if (!seen.add(key)) return@mapNotNull null
            release.copy(title = title, artist = artist.trim())
        }.sortedWith(
            compareByDescending<ReleaseRadarRelease> { parseDate(it.date)?.time ?: 0L }
                .thenBy(String.CASE_INSENSITIVE_ORDER) { it.title }
        ).take(MAX_RELEASES)
    }

    fun parseDate(value: String?): Date? {
        if (value.isNullOrBlank()) return null
        val pattern = when (value.trim().length) {
            4 -> "yyyy"
            7 -> "yyyy-MM"
            10 -> "yyyy-MM-dd"
            else -> return null
        }
        val format = SimpleDateFormat(pattern, Locale.ROOT).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val position = ParsePosition(0)
        val date = format.parse(value.trim(), position)
        return date?.takeIf { position.index == value.trim().length }
    }

    fun startOfDay(millis: Long): Long {
        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = millis }
        calendar.set(Calendar.HOUR_OF_DAY, 0)
        calendar.set(Calendar.MINUTE, 0)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    private fun normalize(value: String): String {
        val decomposed = java.text.Normalizer.normalize(value.lowercase(Locale.ROOT), java.text.Normalizer.Form.NFD)
        return decomposed.replace(Regex("\\p{M}"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
    }
}
