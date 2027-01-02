package code.name.monkey.retromusic.service.djia

import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.SongEntity
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.model.Song
import java.util.Calendar

/**
 * DJ-B1/B2 — Constructor de playlist desde un Smart Mix de la sesión DJ.
 *
 * Convierte un [DjIaEngine.MixResult] en los entidades Room necesarios para guardar la
 * mezcla como playlist persistente. Lógica 100 % pura (sin Android/Room en runtime):
 * los entities se construyen pero la inserción se hace en el caller.
 *
 * Reglas:
 *  - El nombre de playlist se genera de forma determinista a partir del título del mix
 *    y la fecha; si el usuario provee un nombre, se usa ese.
 *  - Solo se incluyen canciones válidas (id > 0, no emptySong).
 *  - El orden de la playlist respeta el orden de las canciones del mix.
 *  - No se modifica ni borra nada de la biblioteca original.
 */
object SmartMixPlaylistBuilder {

    /**
     * Construye el nombre de playlist por defecto a partir del mix.
     *
     * @param mixResult Resultado del mix DJ.
     * @param nowMs Timestamp de referencia (inyectable en tests).
     * @return Nombre legible, ej: "DJ Mix · 28 dic 2026 · 45 min · 12 temas".
     */
    fun defaultPlaylistName(mixResult: DjIaEngine.MixResult, nowMs: Long = System.currentTimeMillis()): String {
        val calendar = Calendar.getInstance()
        calendar.timeInMillis = nowMs
        val day = calendar.get(Calendar.DAY_OF_MONTH)
        val monthNames = listOf(
            "ene", "feb", "mar", "abr", "may", "jun",
            "jul", "ago", "sep", "oct", "nov", "dic"
        )
        val month = monthNames[calendar.get(Calendar.MONTH)]
        val year = calendar.get(Calendar.YEAR)
        val minutes = mixResult.totalMinutes
        val songCount = mixResult.songs.size
        return "DJ Mix · $day $month $year · $minutes min · $songCount temas"
    }

    /**
     * Construye los [SongEntity] para una playlist a partir de las canciones del mix.
     * Reutiliza la extensión existente [Song.toSongEntity].
     *
     * @param songs Canciones en orden de reproducción.
     * @param playlistId ID de la playlist (se asigna tras crearla en Room).
     * @return Lista de [SongEntity] en el mismo orden.
     */
    fun buildSongEntities(songs: List<Song>, playlistId: Long): List<SongEntity> =
        songs
            .filter { it.id > 0L && it != Song.emptySong }
            .distinctBy { it.id }
            .map { it.toSongEntity(playlistId) }

    /**
     * Construye el [PlaylistEntity] para el mix.
     *
     * @param name Nombre de la playlist (si blank, se genera automáticamente).
     * @param mixResult Resultado del mix.
     * @param nowMs Timestamp de referencia.
     * @return [PlaylistEntity] con playListId = 0 (auto-generado por Room).
     */
    fun buildPlaylistEntity(
        name: String,
        mixResult: DjIaEngine.MixResult,
        nowMs: Long = System.currentTimeMillis()
    ): PlaylistEntity {
        val finalName = if (name.isBlank()) defaultPlaylistName(mixResult, nowMs) else name.trim()
        return PlaylistEntity(playlistName = finalName)
    }

    /**
     * Valida que un mix puede guardarse como playlist.
     *
     * @return null si es válido, o un mensaje de error si no.
     */
    fun validateMixForPlaylist(mixResult: DjIaEngine.MixResult?): String? = when {
        mixResult == null -> "No hay mezcla para guardar"
        mixResult.songs.isEmpty() -> "La mezcla está vacía"
        mixResult.songs.all { it.id <= 0L || it == Song.emptySong } -> "No hay canciones válidas"
        else -> null
    }
}
