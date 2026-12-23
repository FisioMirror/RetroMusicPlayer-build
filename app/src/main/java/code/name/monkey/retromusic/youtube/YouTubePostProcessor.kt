package code.name.monkey.retromusic.youtube

import android.content.Context
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.util.PreferenceUtil
import java.io.File

/**
 * Procesa un archivo descargado de YouTube aplicando metadatos, portada y letra.
 *
 * Reusa la infraestructura existente de RetroMusicPlayer:
 * - [TagWriter] para corregir metadatos (título, artista, álbum, año, etc.)
 * - [CoverArtService] para descargar y aplicar portada (Fanart.tv → TheAudioDB → Deezer)
 * - [LrclibService] para obtener letra sincronizada/plana
 * - [LyricsDao] para persistir letra en Room
 * - [MetadataDiskCache] para cachear metadatos (I5)
 *
 * TODO: implementar el cableado real con cada servicio existente.
 */
object YouTubePostProcessor {

    /**
     * Procesa un archivo de audio descargado.
     *
     * @param file archivo MP3/M4A/OPUS descargado
     * @param context contexto de Android
     */
    fun process(file: File, context: Context) {
        // TODO: 1. Leer metadatos existentes del archivo (jaudiotagger)
        // TODO: 2. Buscar portada con CoverArtService (Fanart.tv → TheAudioDB → Deezer)
        // TODO: 3. Buscar letra con LrclibService (primario) + NetEase (fallback B5)
        // TODO: 4. Escribir metadatos + portada + letra al archivo (TagWriter)
        // TODO: 5. Guardar letra en LyricsDao (Room)
        // TODO: 6. Cachear metadatos en MetadataDiskCache (I5)
        // TODO: 7. Notificar a la biblioteca que hay una nueva canción disponible
    }
}
