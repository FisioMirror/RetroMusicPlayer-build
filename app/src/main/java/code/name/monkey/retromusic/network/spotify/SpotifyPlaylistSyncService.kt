/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.spotify

data class SpotifySyncOutcome(
    val plan: SpotifySyncPlan,
    val dryRun: Boolean,
    val createdPlaylist: SpotifyPlaylistRef? = null,
    val updatedPlaylistId: String? = null,
    val tracksWritten: Int = 0
)

/**
 * Orquestador del Plan A de Spotify.
 *
 * Separación en dos fases:
 *  1. [buildPlan]: fase de lectura (perfil, búsquedas, playlists existentes). Genera un
 *     [SpotifySyncPlan] con el mapeo de IDs y las operaciones que se harían. No escribe nada.
 *  2. [execute]: si `dryRun` es true no ejecuta ninguna escritura y devuelve el plan como
 *     simulación; si es false crea/actualiza la playlist y devuelve el resultado.
 *
 * La cancelación cooperativa se evalúa en el cliente HTTP entre cada request y antes de cada
 * escritura; [buildPlan]/[execute] también consultan [shouldCancel] entre pistas.
 */
class SpotifyPlaylistSyncService(
    private val api: SpotifyApiClient,
    private val tokenProvider: () -> String?,
    private val shouldCancel: () -> Boolean = { false }
) {
    fun buildPlan(
        localTracks: List<SpotifyLocalTrack>,
        name: String,
        mode: SpotifySyncMode,
        description: String = "",
        public: Boolean = false,
        existingPlaylistId: String? = null,
        progress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): SpotifySyncPlan {
        val token = requireToken()
        checkCancelled()
        val user = api.currentUser(token)
        val candidates = ArrayList<List<SpotifyRemoteTrack>>(localTracks.size)
        localTracks.forEachIndexed { index, local ->
            checkCancelled()
            val query = listOf(local.title.trim(), local.artist.trim())
                .filter { it.isNotEmpty() }
                .joinToString(" ")
            val results = if (query.isBlank()) emptyList() else api.searchTracks(token, query)
            candidates += results
            progress(index + 1, localTracks.size)
        }
        checkCancelled()
        val mapping = SpotifyPlaylistProtocol.matchSearches(localTracks, candidates)

        if (mode == SpotifySyncMode.CREATE_NEW) {
            return SpotifyPlaylistProtocol.planCreate(
                userId = user.id,
                name = name,
                mapping = mapping,
                description = description,
                public = public
            )
        }

        val playlists = api.currentUserPlaylists(token)
        val existing = if (!existingPlaylistId.isNullOrBlank()) {
            playlists.firstOrNull { it.id == existingPlaylistId }
                ?: SpotifyPlaylistRef(existingPlaylistId, name, user.id)
        } else {
            SpotifyPlaylistProtocol.findPlaylistByName(playlists, name)
        }
        if (existing == null) {
            // No existe una playlist con ese nombre: actualizar se degrada a crear una nueva.
            return SpotifyPlaylistProtocol.planCreate(
                userId = user.id,
                name = name,
                mapping = mapping,
                description = description,
                public = public
            )
        }
        val currentUris = api.playlistTrackUris(token, existing.id)
        return SpotifyPlaylistProtocol.planUpdate(
            playlist = existing,
            mapping = mapping,
            existingTrackUris = currentUris
        )
    }

    fun execute(
        plan: SpotifySyncPlan,
        dryRun: Boolean
    ): SpotifySyncOutcome {
        val token = requireToken()
        checkCancelled()
        if (dryRun) {
            return SpotifySyncOutcome(plan = plan, dryRun = true)
        }
        var created: SpotifyPlaylistRef? = null
        var updatedId: String? = null
        var written = 0
        for (operation in plan.operations) {
            checkCancelled()
            when (operation) {
                is SpotifySyncOperation.CreatePlaylist -> {
                    val playlist = api.createPlaylist(
                        accessToken = token,
                        userId = operation.userId,
                        name = operation.name,
                        description = operation.descriptionText,
                        public = operation.public
                    )
                    created = playlist
                    written += api.addPlaylistItems(token, playlist.id, operation.uris)
                }
                is SpotifySyncOperation.ReplaceItems -> {
                    written += api.setPlaylistItems(token, operation.playlistId, operation.uris)
                    updatedId = operation.playlistId
                }
            }
        }
        return SpotifySyncOutcome(
            plan = plan,
            dryRun = false,
            createdPlaylist = created,
            updatedPlaylistId = updatedId,
            tracksWritten = written
        )
    }

    private fun requireToken(): String =
        tokenProvider() ?: throw SpotifyAuthException("Conectá tu cuenta de Spotify primero")

    private fun checkCancelled() {
        if (shouldCancel()) throw SpotifyCancelledException()
    }
}
