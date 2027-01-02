/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

/**
 * Contrato mínimo de un conector oficial de playlists. Cada implementación concreta habla con
 * la API oficial del servicio (YouTube Data API, Deezer API, TIDAL API v2) y nunca descarga
 * audio ni modifica la biblioteca local.
 */
interface RemotePlaylistConnector {
    val kind: ConnectorKind

    /** Busca candidatos remotos para una pista local. */
    fun searchTracks(accessToken: String, query: String): List<ConnectorRemoteTrack>

    /** Lista las playlists propias del usuario autenticado. */
    fun myPlaylists(accessToken: String): List<ConnectorPlaylistRef>

    /** Devuelve los ítems actuales de una playlist (id de ítem + id de pista). */
    fun existingItems(accessToken: String, playlistId: String): List<RemotePlaylistItem>

    fun createPlaylist(
        accessToken: String,
        name: String,
        description: String,
        public: Boolean
    ): ConnectorPlaylistRef

    /** Agrega [trackIds] a la playlist y devuelve cuántas pistas se agregaron. */
    fun addTracks(accessToken: String, playlistId: String, trackIds: List<String>): Int

    /** Quita ítems existentes y devuelve cuántos se quitaron. */
    fun removeItems(
        accessToken: String,
        playlistId: String,
        items: List<RemotePlaylistItem>
    ): Int
}

/**
 * Orquestador genérico (fase de lectura + escritura) para conectores oficiales.
 *  - [buildPlan] nunca escribe: busca coincidencias y devuelve el plan/dry-run.
 *  - [execute] con `dryRun=true` no toca la red de escritura; con `dryRun=false` crea o
 *    actualiza la playlist y devuelve el resultado con los IDs remotos.
 */
class ConnectorSyncService(
    private val connector: RemotePlaylistConnector,
    private val tokenProvider: () -> String?,
    private val shouldCancel: () -> Boolean = { false }
) {
    fun buildPlan(
        localTracks: List<ConnectorLocalTrack>,
        name: String,
        mode: TransferMode,
        description: String = "",
        public: Boolean = false,
        existingPlaylistId: String? = null,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): ConnectorPlan {
        val token = requireToken()
        checkCancelled()
        val candidates = ArrayList<List<ConnectorRemoteTrack>>(localTracks.size)
        localTracks.forEachIndexed { index, local ->
            checkCancelled()
            val query = listOf(local.title.trim(), local.artist.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            val results = if (query.isBlank()) emptyList() else connector.searchTracks(token, query)
            candidates += results
            progress(index + 1, localTracks.size)
        }
        val mapping = PlaylistTransferProtocol.matchSearches(localTracks, candidates)
        if (mode == TransferMode.CREATE_NEW) {
            return PlaylistTransferProtocol.planCreate(
                kind = connector.kind,
                name = name,
                mapping = mapping,
                description = description,
                public = public
            )
        }
        val playlists = connector.myPlaylists(token)
        val existing = if (!existingPlaylistId.isNullOrBlank()) {
            playlists.firstOrNull { it.id == existingPlaylistId }
                ?: ConnectorPlaylistRef(existingPlaylistId, name)
        } else {
            PlaylistTransferProtocol.findPlaylistByName(playlists, name)
        }
        if (existing == null) {
            // Si no existe una playlist con ese nombre, actualizar se degrada a crear.
            return PlaylistTransferProtocol.planCreate(
                kind = connector.kind,
                name = name,
                mapping = mapping,
                description = description,
                public = public
            )
        }
        val existingItems = connector.existingItems(token, existing.id)
        return PlaylistTransferProtocol.planUpdate(
            kind = connector.kind,
            playlist = existing,
            mapping = mapping,
            existingItems = existingItems
        )
    }

    fun execute(plan: ConnectorPlan, dryRun: Boolean): ConnectorSyncOutcome {
        val token = requireToken()
        checkCancelled()
        if (dryRun) return ConnectorSyncOutcome(plan = plan, dryRun = true)
        var createdId: String? = null
        var updatedId: String? = null
        var added = 0
        var removed = 0
        for (operation in plan.operations) {
            checkCancelled()
            when (operation) {
                is ConnectorOperation.CreatePlaylist -> {
                    val playlist = connector.createPlaylist(
                        accessToken = token,
                        name = operation.name,
                        description = operation.descriptionText,
                        public = operation.public
                    )
                    createdId = playlist.id
                    added += connector.addTracks(token, playlist.id, operation.trackIds)
                }
                is ConnectorOperation.UpdatePlaylist -> {
                    checkCancelled()
                    removed += connector.removeItems(token, operation.playlistId, operation.itemsToRemove)
                    checkCancelled()
                    added += connector.addTracks(token, operation.playlistId, operation.trackIdsToAdd)
                    updatedId = operation.playlistId
                }
            }
        }
        return ConnectorSyncOutcome(
            plan = plan,
            dryRun = false,
            createdPlaylistId = createdId,
            updatedPlaylistId = updatedId,
            tracksAdded = added,
            itemsRemoved = removed
        )
    }

    private fun requireToken(): String =
        tokenProvider() ?: throw TransferAuthException("Conectá tu cuenta primero")

    private fun checkCancelled() {
        if (shouldCancel()) throw TransferCancelledException()
    }
}
