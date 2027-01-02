/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

/** Servicios externos soportados por los conectores de playlists (siempre APIs oficiales). */
enum class ConnectorKind(val displayName: String) {
    SPOTIFY("Spotify"),
    YOUTUBE_MUSIC("YouTube Music (YouTube Data API)"),
    DEEZER("Deezer"),
    TIDAL("TIDAL")
}

data class ConnectorLocalTrack(
    val title: String,
    val artist: String,
    val album: String = ""
)

data class ConnectorRemoteTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val uri: String = ""
)

data class ConnectorPlaylistRef(
    val id: String,
    val name: String,
    val trackCount: Int = 0
)

data class RemotePlaylistItem(
    val itemId: String,
    val trackId: String,
    val title: String = "",
    val artist: String = ""
)

data class ConnectorTrackMatch(
    val localIndex: Int,
    val local: ConnectorLocalTrack,
    val remote: ConnectorRemoteTrack,
    val score: Float
)

data class ConnectorTrackMapping(
    val matches: List<ConnectorTrackMatch>,
    val unmatched: List<ConnectorLocalTrack>
) {
    val matchedTrackIds: List<String>
        get() = matches.map { it.remote.id }
}

enum class TransferMode {
    CREATE_NEW,
    UPDATE_EXISTING
}

sealed class ConnectorOperation {
    abstract val description: String

    data class CreatePlaylist(
        val name: String,
        val descriptionText: String,
        val public: Boolean,
        val trackIds: List<String>
    ) : ConnectorOperation() {
        override val description: String
            get() = "Crear playlist \"$name\" (${trackIds.size} pistas)"
    }

    data class UpdatePlaylist(
        val playlistId: String,
        val playlistName: String,
        val itemsToRemove: List<RemotePlaylistItem>,
        val trackIdsToAdd: List<String>
    ) : ConnectorOperation() {
        override val description: String
            get() = "Actualizar \"$playlistName\" (${itemsToRemove.size} a quitar, ${trackIdsToAdd.size} a agregar)"
    }
}

/**
 * Plan de sincronización producido por la fase de lectura (dry-run) de cualquier conector.
 * Nunca contiene tokens ni datos del baúl: el llamador solo pasa pistas públicas.
 */
data class ConnectorPlan(
    val kind: ConnectorKind,
    val mode: TransferMode,
    val targetName: String,
    val operations: List<ConnectorOperation>,
    val mapping: ConnectorTrackMapping,
    val existingPlaylistId: String? = null
) {
    val isNoOp: Boolean get() = operations.isEmpty()
    val hasWrites: Boolean get() = operations.isNotEmpty()

    fun summary(): String = buildString {
        append("Servicio: ").append(kind.displayName)
        append(" · Modo: ")
        append(if (mode == TransferMode.CREATE_NEW) "crear nueva" else "actualizar existente")
        append(" · Playlist: ").append(targetName)
        append(" · Coincidencias: ").append(mapping.matches.size)
        append(" · Sin coincidencia: ").append(mapping.unmatched.size)
        if (isNoOp) {
            append("\nSin cambios: no hay operaciones para ejecutar.")
        } else {
            operations.forEach { append("\n• ").append(it.description) }
        }
    }
}

data class ConnectorSyncOutcome(
    val plan: ConnectorPlan,
    val dryRun: Boolean,
    val createdPlaylistId: String? = null,
    val updatedPlaylistId: String? = null,
    val tracksAdded: Int = 0,
    val itemsRemoved: Int = 0
)
