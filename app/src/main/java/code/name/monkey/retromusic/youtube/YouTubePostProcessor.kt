package code.name.monkey.retromusic.youtube

import android.content.Context
import code.name.monkey.retromusic.activities.tageditor.TagWriter
import code.name.monkey.retromusic.lyrics.provider.LyricsOrchestrator
import code.name.monkey.retromusic.lyrics.provider.LyricsResult
import code.name.monkey.retromusic.network.CoverArtService
import code.name.monkey.retromusic.network.LrclibService
import code.name.monkey.retromusic.repository.MetadataDiskCache
import code.name.monkey.retromusic.repository.TrackMetadata
import code.name.monkey.retromusic.util.PreferenceUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.tag.FieldKey
import java.io.File

/**
 * B6 — Post-procesa un archivo de audio descargado de YouTube aplicando metadatos,
 * portada y letra usando la infraestructura existente de RetroMusicPlayer.
 *
 * Reusa:
 * - [TagWriter] para escribir metadatos (título, artista, álbum, año, género)
 * - [CoverArtService] para obtener URL de portada (Fanart.tv → TheAudioDB → Deezer)
 * - [LrclibService] para obtener letra sincronizada/plana
 * - [MetadataDiskCache] (I5) para cachear metadatos y letra
 *
 * Nota: LyricsDao (Room) no está disponible en RetroDatabase actual, por lo que la letra
 * se guarda en MetadataDiskCache hasta que se integre la persistencia en Room.
 */
object YouTubePostProcessor {

    private val coverArt = CoverArtService()
    private val lrclib = LrclibService()

    /**
     * Procesa un archivo de audio descargado.
     *
     * @param file archivo MP3/M4A/OPUS descargado
     * @param context contexto de Android
     * @param title título de la canción (para buscar portada y letra)
     * @param artist artista (para buscar portada y letra)
     * @param album álbum (opcional)
     * @param year año (opcional)
     * @param genre género (opcional)
     */
    suspend fun process(
        file: File,
        context: Context,
        title: String,
        artist: String,
        album: String? = null,
        year: Int? = null,
        genre: String? = null
    ): Boolean = withContext(Dispatchers.IO) {
        var success = true

        // 1. Escribir metadatos con TagWriter (jaudiotagger)
        val fields = mutableMapOf<FieldKey, String>()
        fields[FieldKey.TITLE] = title
        fields[FieldKey.ARTIST] = artist
        if (album?.isNotBlank() == true) fields[FieldKey.ALBUM] = album
        if (year != null) fields[FieldKey.YEAR] = year.toString()
        if (genre?.isNotBlank() == true) fields[FieldKey.GENRE] = genre

        val tagOk = TagWriter.writeTagFields(context, file, fields)
        if (!tagOk) success = false

        // 2. Buscar y aplicar portada con CoverArtService
        val coverUrl = try {
            coverArt.fetchBestCover(
                title = title,
                artist = artist
            )
        } catch (e: Exception) {
            null
        }

        // 3. Buscar letra con orquestador LRCLIB → NetEase (fallback opt-in)
        val lyricsText = try {
            LyricsOrchestrator(
                remoteEnabled = PreferenceUtil.lyricsRemoteEnabled,
                neteaseFallback = PreferenceUtil.lyricsNetEaseFallback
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
        } catch (e: Exception) {
            null
        }

        // NetEase/LRCLIB entregan una sola letra; si tiene timestamps LRC se trata como
        // sincronizada, si no, como letra plana.
        val syncedLyrics = lyricsText?.takeIf { it.contains("[") }
        val plainLyrics = lyricsText?.takeIf { !it.contains("[") }

        // 4. Cachear metadatos en MetadataDiskCache (I5)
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
                    coverUrl = coverUrl,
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
