package code.name.monkey.retromusic.lyrics.provider

import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.isPublicSongPath
import code.name.monkey.retromusic.util.PreferenceUtil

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
    val source: LyricsSource,
    /** B5 — Traducción LRC entregada por la fuente (NetEase `tlyric`), si existe. */
    val translation: String? = null,
    /** N5 — Romanización LRC entregada por la fuente (NetEase `romalrc`), si existe. */
    val romanized: String? = null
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

/**
 * B5 — Orquestador de letras: LRCLIB (primario) → NetEase (fallback opt-in).
 *
 * Flujo:
 * 1. Si [PreferenceUtil.lyricsRemoteEnabled] está OFF → [LyricsSource.NONE] (no se toca la red).
 * 2. Consulta LRCLIB. Si devuelve letra (plana o sincronizada) → devuelve ese resultado.
 * 3. Si LRCLIB no encontró nada y [PreferenceUtil.lyricsNetEaseFallback] está ON → consulta NetEase.
 * 4. Si nada devuelve letra → [LyricsSource.NONE].
 *
 * Nunca lanza: errores de red se tragan y devuelven [LyricsSource.NONE].
 *
 * @return [Pair] con (letra, wordSynced) o `null` si no hay letra disponible.
 */
class LyricsOrchestrator(
    private val primary: LyricsProvider = LrclibLyricsProvider(),
    private val fallback: LyricsProvider = NetEaseLyricsProvider(),
    // Flags de opt-in. Valores por defecto falsos (off) para no depender de
    // PreferenceUtil (que requiere Contexto de Android) en la firma del constructor;
    // se pasan explícitamente desde MetadataRepository y desde los tests.
    private val remoteEnabled: Boolean = false,
    private val neteaseFallback: Boolean = false,
    private val networkEnabled: Boolean = true,
    private val context: android.content.Context? = null
) {

    /**
     * Ejecuta la cadena LRCLIB → NetEase respetando los flags de opt-in del usuario.
     *
     * @return `Pair(letra, wordSynced)` donde `wordSynced` indica si la letra tiene
     *         timing palabra por palabra, o `null` si no se encontró letra.
     */
    suspend fun fetchLyrics(
        song: Song,
        artistName: String,
        trackName: String,
        albumName: String?,
        durationSec: Int?
    ): Pair<String, Boolean>? {
        if (song.isVaultContent() || !remoteEnabled || !networkEnabled) {
            return null
        }
        if (context != null && !isPublicSongPath(context, song.data)) return null
        if (context == null && song.data.isBlank()) return null

        // 1. Primario: LRCLIB.
        val lrclib = try {
            primary.fetch(song, artistName, trackName, albumName, durationSec)
        } catch (e: Exception) {
            LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
        }

        if (lrclib.source == LyricsSource.LRCLIB && (lrclib.plain?.isNotBlank() == true || lrclib.synced?.isNotBlank() == true)) {
            return (lrclib.plain ?: lrclib.synced)?.let { it to false }
        }

        // 2. Fallback opt-in: NetEase (solo si LRCLIB falló y el usuario lo autorizó).
        if (neteaseFallback) {
            val netease = try {
                fallback.fetch(song, artistName, trackName, albumName, durationSec)
            } catch (e: Exception) {
                LyricsResult(plain = null, synced = null, source = LyricsSource.NONE)
            }

            if (netease.source == LyricsSource.NETEASE && (netease.plain?.isNotBlank() == true || netease.synced?.isNotBlank() == true)) {
                // NetEase entrega LRC (sincronizado por líneas) como letra principal;
                // no tenemos señal de word-sync a nivel de palabra, así que false.
                return (netease.plain ?: netease.synced)?.let { it to false }
            }
        }

        return null
    }
}
