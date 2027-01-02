package code.name.monkey.retromusic.service.tagflow

import code.name.monkey.retromusic.repository.IdentifiedTrack
import code.name.monkey.retromusic.service.djia.AiMetadataSuggestion
import org.jaudiotagger.tag.FieldKey

enum class TagAutomationMode {
    AUTOMATIC,
    SEMI_AUTOMATIC
}

data class TagAutomationProposal(
    val songId: Long,
    val path: String,
    val songTitle: String,
    val songArtist: String,
    val track: IdentifiedTrack,
    val fields: Map<FieldKey, String>
)

object TagAutomationPlanner {
    const val DEFAULT_THRESHOLD = 85f

    fun bestCandidate(
        candidates: List<IdentifiedTrack>,
        threshold: Float
    ): IdentifiedTrack? = candidates
        .filter { it.score >= threshold }
        .sortedWith(
            compareByDescending<IdentifiedTrack> { it.score }
                .thenBy { it.title.orEmpty() }
                .thenBy { it.artist.orEmpty() }
                .thenBy { it.mbid.orEmpty() }
        )
        .firstOrNull()

    fun proposal(
        songId: Long,
        path: String,
        songTitle: String,
        songArtist: String,
        currentFields: Map<FieldKey, String>,
        candidates: List<IdentifiedTrack>,
        threshold: Float
    ): TagAutomationProposal? {
        val track = bestCandidate(candidates, threshold) ?: return null
        val changedFields = fieldsFor(track).filter { (field, value) ->
            currentFields[field].orEmpty() != value
        }
        if (changedFields.isEmpty()) return null
        return TagAutomationProposal(
            songId = songId,
            path = path,
            songTitle = songTitle,
            songArtist = songArtist,
            track = track,
            fields = changedFields
        )
    }

    fun aiProposal(
        songId: Long,
        path: String,
        songTitle: String,
        songArtist: String,
        currentFields: Map<FieldKey, String>,
        suggestion: AiMetadataSuggestion,
        source: String = "NVIDIA AI"
    ): TagAutomationProposal? {
        val track = IdentifiedTrack(
            acoustId = null,
            mbid = null,
            title = suggestion.title,
            artist = suggestion.artist,
            album = suggestion.album,
            genre = suggestion.genre,
            year = suggestion.year,
            score = 100f,
            durationSeconds = 0,
            source = source
        )
        return proposal(
            songId = songId,
            path = path,
            songTitle = songTitle,
            songArtist = songArtist,
            currentFields = currentFields,
            candidates = listOf(track),
            threshold = 0f
        )
    }

    fun fieldsFor(track: IdentifiedTrack): Map<FieldKey, String> = buildMap {
        track.title?.takeIf(String::isNotBlank)?.let { put(FieldKey.TITLE, it) }
        track.artist?.takeIf(String::isNotBlank)?.let { put(FieldKey.ARTIST, it) }
        track.album?.takeIf(String::isNotBlank)?.let { put(FieldKey.ALBUM, it) }
        track.genre?.takeIf(String::isNotBlank)?.let { put(FieldKey.GENRE, it) }
        track.year?.takeIf { it > 0 }?.let { put(FieldKey.YEAR, it.toString()) }
    }
}
