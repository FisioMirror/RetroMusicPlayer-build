package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song

/**
 * B5 — Proveedor de letras de canciones.
 *
 * Interfaz sellada para obtener letras (plana y sincronizada) de distintas fuentes.
 * LRCLIB es el primario; NetEase es un fallback opcional para traducciones.
 * Todo se inyecta: ninguna fuente se hardcodea, ninguna clave de API viaja en el APK.
 *
 * Regla de privacidad: solo se envía metadato de canción (artista/título/álbum/duración)
 * a los proveedores; nunca datos personales del usuario.
 */

/** Resultado unificado de letras. */
data class LyricsResult(
    /** Letra plana (sin timestamps). */
    val plain: String?,
    /** Letra sincronizada en formato LRC ([mm:ss.SSS]texto). */
    val synced: String?,
    /** Fuente que la proporcionó. */
    val source: LyricsSource
)

/** Fuente de letras. */
enum class LyricsSource {
    LRCLIB,      // https://lrclib.net (primario, sin API key)
    NETEASE,     // NetEase Music (fallback opt-in, traducción)
    NONE         // no se encontró
}

/** Interfaz de proveedor de letras. Implementaciones inyectables. */
interface LyricsProvider {

    /**
     * Obtiene letras para una canción.
     *
     * @param song canción actual (para metadatos).
     * @param artistName nombre del artista.
     * @param trackName título de la pista.
     * @param albumName nombre del álbum (opcional, desambiguador).
     * @param durationSec duración en segundos (opcional, desambiguador).
     * @return [LyricsResult] con la letra encontrada o [LyricsSource.NONE].
     */
    suspend fun fetch(
        song: Song,
        artistName: String,
        trackName: String,
        albumName: String?,
        durationSec: Int?
    ): LyricsResult
}
