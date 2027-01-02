package code.name.monkey.retromusic.model

import org.jaudiotagger.tag.FieldKey
import android.net.Uri

class AudioTagInfo(
    val filePaths: List<String>?,
    val fieldKeyValueMap: Map<FieldKey, String>?,
    val artworkInfo: ArtworkInfo?,
    val fileUris: List<Uri>? = null,
    val replayGainExtraValues: Map<String, String>? = null,
    val replayGainDeleteMissing: Boolean = false,
    val extraFieldValues: Map<String, String>? = null,
    val extraFieldDeleteMissing: Boolean = false,
    val artworkBytes: List<ByteArray>? = null,
    val artworkMimeTypes: List<String> = emptyList(),
    val artworkReplace: Boolean = false
)
