package code.name.monkey.retromusic.service.djia

/**
 * Parses embedded audio-analysis tags without relying on format-specific UI or network data.
 * ReplayGain and R128 values are expressed in dB; absent/invalid values remain unavailable.
 */
internal object AudioTagFeatureParser {

    data class Features(
        val bpm: Int,
        val key: String,
        val loudness: Float,
        val genre: String,
        val energy: Float,
        val mood: String
    )

    fun parse(
        bpmValue: String?,
        keyValue: String?,
        trackGain: String?,
        r128TrackGain: String?,
        genreValue: String?,
        title: String,
        lyricsValue: String? = null
    ): Features {
        val bpm = bpmValue?.trim()?.toDoubleOrNull()
            ?.takeIf { it in 30.0..300.0 }
            ?.toInt() ?: -1
        val key = keyValue?.trim()?.takeIf { it.matches(Regex("[A-Ga-g][#b]?(m)?")) }.orEmpty()
        val genre = genreValue?.trim()?.takeIf(String::isNotEmpty).orEmpty()
        val replayGain = parseGain(trackGain)
        val loudness = replayGain ?: r128TrackGain?.trim()?.toIntOrNull()
            ?.let { it / 256f }
            ?: -999f
        val titleEnergy = when {
            title.contains("remix", true) || title.contains("edit", true) -> 0.8f
            title.contains("acoustic", true) || title.contains("unplugged", true) -> 0.25f
            title.contains("live", true) -> 0.7f
            else -> 0.5f
        }
        val energy = if (bpm > 0) {
            (bpm - 60f).div(120f).coerceIn(0.1f, 0.95f) * 0.7f + titleEnergy * 0.3f
        } else {
            titleEnergy
        }
        val moodText = if (lyricsValue.isNullOrBlank()) {
            "$title $genre"
        } else {
            "$title $genre ${lyricsValue.take(4_000)}"
        }
        val mood = DjIaEngine.analyzeLyrics(moodText).mood.name.lowercase()

        return Features(bpm, key, loudness, genre, energy.coerceIn(0f, 1f), mood)
    }

    private fun parseGain(value: String?): Float? {
        if (value.isNullOrBlank()) return null
        val numeric = Regex("""[-+]?\d+(?:[.,]\d+)?""")
            .find(value)
            ?.value
            ?.replace(',', '.')
            ?.toFloatOrNull() ?: return null
        return numeric.takeIf { it in -60f..20f }
    }
}
