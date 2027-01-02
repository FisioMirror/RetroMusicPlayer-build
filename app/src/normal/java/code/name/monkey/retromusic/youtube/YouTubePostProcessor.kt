package code.name.monkey.retromusic.youtube

import android.content.Context
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.lyrics.provider.LyricsOrchestrator
import code.name.monkey.retromusic.model.AudioTagInfo
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.DownloadedImage
import code.name.monkey.retromusic.repository.CoverDiskCache
import code.name.monkey.retromusic.repository.MetadataDiskCache
import code.name.monkey.retromusic.repository.TrackMetadata
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * B6 — Post-procesa un archivo de audio descargado de YouTube aplicando metadatos,
 * portada y letra usando la infraestructura existente de RetroMusicPlayer.
 *
 * Reusa:
 * - [TagWriter] para escribir metadatos (título, artista, álbum, año, género) y portada
 * - [CoverArtService] para obtener y descargar portadas
 * - [LyricsOrchestrator] para obtener letra sincronizada/plana
 * - [MetadataDiskCache] (I5) para cachear metadatos y letra
 *
 * Nota: LyricsDao (Room) no está disponible en RetroDatabase actual, por lo que la letra
 * se guarda en MetadataDiskCache hasta que se integre la persistencia en Room.
 */
object YouTubePostProcessor {

    private suspend fun writeTags(
        context: Context,
        file: File,
        fields: Map<FieldKey, String>,
        image: DownloadedImage?
    ): Boolean {
        if (image == null) return TagWriter.writeTagFields(context, file, fields)
        return TagWriter.writeTagsToFiles(
            context,
            AudioTagInfo(
                filePaths = listOf(file.absolutePath),
                fieldKeyValueMap = fields,
                artworkInfo = null,
                artworkBytes = listOf(image.bytes),
                artworkMimeTypes = listOf(image.mimeType),
                artworkReplace = true
            )
        )
    }

    /**
     * Procesa un archivo de audio descargado.
     *
     * @param file archivo MP3/M4A/WAV/FLAC descargado
     * @param context contexto de Android
     * @param title título de la canción (para buscar portada y letra)
     * @param artist artista (para buscar portada y letra)
     * @param album álbum (opcional)
     * @param year año (opcional)
     * @param genre género (opcional)
     * @param thumbnailUrl miniatura de YouTube como fallback de portada
     */
    suspend fun process(
        file: File,
        context: Context,
        title: String,
        artist: String,
        album: String? = null,
        year: Int? = null,
        genre: String? = null,
        thumbnailUrl: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var success = true

        val fields = mutableMapOf<FieldKey, String>()
        fields[FieldKey.TITLE] = title
        fields[FieldKey.ARTIST] = artist
        if (album?.isNotBlank() == true) fields[FieldKey.ALBUM] = album
        if (year != null) fields[FieldKey.YEAR] = year.toString()
        if (genre?.isNotBlank() == true) fields[FieldKey.GENRE] = genre

        val coverArt = CoverArtService(CoverDiskCache(context))
        val coverUrls = try {
            coverArt.findCoverCandidates(
                title = title,
                artist = artist
            ).map { it.url }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val candidates = YouTubeCoverCandidates.select(coverUrls, thumbnailUrl)

        var tagOk = false
        var embeddedCoverUrl: String? = null
        for (url in candidates) {
            val image = try {
                coverArt.downloadImage(url)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: continue
            val written = writeTags(context, file, fields, image)
            if (written) {
                tagOk = true
                embeddedCoverUrl = url
                break
            }
        }
        if (!tagOk) {
            tagOk = writeTags(context, file, fields, null)
        }
        if (!tagOk) success = false

        val lyricsText = try {
            LyricsOrchestrator(
                remoteEnabled = PreferenceUtil.lyricsRemoteEnabled,
                neteaseFallback = PreferenceUtil.lyricsNetEaseFallback,
                networkEnabled = PreferenceUtil.networkMetadataEnabled
            ).fetchLyrics(
                song = code.name.monkey.retromusic.model.Song(
                    id = -1,
                    title = title,
                    trackNumber = 0,
                    year = 0,
                    duration = 0,
                    data = file.absolutePath,
                    dateModified = 0,
                    albumId = -1,
                    albumName = album ?: "",
                    artistId = -1,
                    artistName = artist,
                    composer = null,
                    albumArtist = null
                ),
                artistName = artist,
                trackName = title,
                albumName = album,
                durationSec = null
            )?.first
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }

        val syncedLyrics = lyricsText?.takeIf { it.contains("[") }
        val plainLyrics = lyricsText?.takeIf { !it.contains("[") }

        try {
            val cache = MetadataDiskCache(context)
            cache.putMetadata(
                key = file.absolutePath,
                value = TrackMetadata(
                    title = title,
                    artist = artist,
                    album = album,
                    year = year,
                    genre = genre,
                    mbid = null,
                    coverUrl = embeddedCoverUrl,
                    lyrics = plainLyrics,
                    syncedLyrics = syncedLyrics,
                    wordSynced = syncedLyrics != null,
                    source = "youtube"
                )
            )
            if (plainLyrics != null) {
                cache.putLyrics(
                    key = file.absolutePath,
                    text = plainLyrics,
                    wordSynced = syncedLyrics != null
                )
            }
        } catch (e: Exception) {
            // No fallar si el caché no está disponible
        }

        success
    }
}
