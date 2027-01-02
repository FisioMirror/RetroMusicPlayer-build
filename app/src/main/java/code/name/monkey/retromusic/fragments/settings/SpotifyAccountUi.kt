/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.settings

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.db.PlaylistEntity
import code.name.monkey.retromusic.db.toSongEntity
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.spotify.OkHttpSpotifyTransport
import code.name.monkey.retromusic.network.spotify.SpotifyApiClient
import code.name.monkey.retromusic.network.spotify.SpotifyImportProtocol
import code.name.monkey.retromusic.network.spotify.SpotifyLibraryCandidate
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthService
import code.name.monkey.retromusic.repository.Repository
import code.name.monkey.retromusic.repository.SongRepository
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * UI post-OAuth de Spotify: perfil de la cuenta, listado de playlists remotas e
 * importación a la biblioteca local (dirección inversa del Plan A de envío).
 *
 * La importación matchea cada track remoto contra la biblioteca local con
 * [SpotifyImportProtocol] y solo crea la playlist local con las coincidencias;
 * nunca modifica ni borra canciones existentes y nunca toca el baúl.
 */
object SpotifyAccountUi {

    fun showConnectedMenu(
        fragment: Fragment,
        repository: Repository,
        songRepository: SongRepository,
        onDisconnect: () -> Unit
    ) {
        val context = fragment.requireContext()
        val oauth = SpotifyOAuthService(context.applicationContext)
        val token = oauth.validAccessToken()
        if (token == null) {
            TransferDialogs.showMessage(
                context = context,
                title = context.getString(R.string.spotify_import_menu_title),
                message = context.getString(R.string.spotify_sync_not_connected),
                iconRes = R.drawable.ic_library_music
            )
            return
        }
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.spotify_import_menu_title)
            .setMessage(R.string.spotify_import_profile_loading)
            .setNegativeButton(R.string.spotify_oauth_cancel, null)
            .setPositiveButton(R.string.spotify_oauth_disconnect) { _, _ ->
                oauth.logout()
                onDisconnect()
            }
            .setNeutralButton(R.string.spotify_import_view_playlists) { _, _ ->
                showRemotePlaylists(fragment, repository, songRepository)
            }
            .create()
        dialog.show()

        fragment.lifecycleScope.launch {
            val profile = withContext(Dispatchers.IO) {
                runCatching { apiClient(context).currentUser(token) }
                    .getOrNull()
            }
            if (!fragment.isAdded) return@launch
            val name = profile?.displayName?.takeIf { it.isNotBlank() } ?: profile?.id.orEmpty()
            dialog.setMessage(
                if (name.isNotBlank()) context.getString(R.string.spotify_import_profile, name)
                else context.getString(R.string.spotify_import_profile_loading)
            )
        }
    }

    private fun showRemotePlaylists(
        fragment: Fragment,
        repository: Repository,
        songRepository: SongRepository
    ) {
        val context = fragment.requireContext()
        val oauth = SpotifyOAuthService(context.applicationContext)
        val token = oauth.validAccessToken()
        if (token == null) return
        fragment.lifecycleScope.launch {
            val playlists = withContext(Dispatchers.IO) {
                runCatching { apiClient(context).currentUserPlaylists(token) }
                    .getOrElse { emptyList() }
            }
            if (!fragment.isAdded) return@launch
            if (playlists.isEmpty()) {
                TransferDialogs.showMessage(
                    context = context,
                    title = context.getString(R.string.spotify_import_remote_playlists_title),
                    message = context.getString(R.string.spotify_import_no_remote_playlists),
                    iconRes = R.drawable.ic_library_music
                )
                return@launch
            }
            val names = playlists.map { "${it.name} (${it.trackCount})" }.toTypedArray()
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.spotify_import_remote_playlists_title)
                .setItems(names) { _, which ->
                    importPlaylist(fragment, repository, songRepository, playlists[which])
                }
                .setNegativeButton(R.string.spotify_oauth_cancel, null)
                .show()
        }
    }

    private fun importPlaylist(
        fragment: Fragment,
        repository: Repository,
        songRepository: SongRepository,
        playlist: code.name.monkey.retromusic.network.spotify.SpotifyPlaylistRef
    ) {
        val context = fragment.requireContext()
        val oauth = SpotifyOAuthService(context.applicationContext)
        val token = oauth.validAccessToken()
        if (token == null) return
        fragment.lifecycleScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val api = apiClient(context)
                    val remoteTracks = api.playlistTracks(token, playlist.id)
                    val library = songRepository.songs()
                        .filterNot { it.id <= 0L }
                        .mapIndexed { index, song ->
                            SpotifyLibraryCandidate(
                                index = index,
                                title = song.title,
                                artist = song.artistName,
                                album = song.albumName
                            )
                        }
                    val mapping = SpotifyImportProtocol.matchRemoteToLibrary(remoteTracks, library)
                    val allSongs = songRepository.songs()
                    val matchedSongs = mapping.matches.map { allSongs[it.localIndex] }
                    Triple(playlist, mapping, matchedSongs)
                }
            }.getOrElse { null }
            if (!fragment.isAdded || outcome == null) {
                if (fragment.isAdded) {
                    TransferDialogs.showMessage(
                        context = context,
                        title = context.getString(R.string.spotify_import_remote_playlists_title),
                        message = context.getString(R.string.spotify_import_error, "error"),
                        iconRes = R.drawable.ic_library_music
                    )
                }
                return@launch
            }
            val (ref, mapping, matchedSongs) = outcome
            if (matchedSongs.isEmpty()) {
                TransferDialogs.showMessage(
                    context = context,
                    title = ref.name,
                    message = context.getString(R.string.spotify_import_no_matches, ref.name),
                    iconRes = R.drawable.ic_library_music
                )
                return@launch
            }
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.spotify_import_confirm_title)
                .setMessage(
                    context.getString(
                        R.string.spotify_import_confirm_message,
                        ref.name,
                        matchedSongs.size
                    )
                )
                .setPositiveButton(R.string.spotify_import_create) { _, _ ->
                    fragment.lifecycleScope.launch {
                        val playlistId = withContext(Dispatchers.IO) {
                            repository.createPlaylist(PlaylistEntity(playlistName = ref.name))
                        }
                        withContext(Dispatchers.IO) {
                            repository.insertSongs(matchedSongs.map { it.toSongEntity(playlistId) })
                        }
                        if (!fragment.isAdded) return@launch
                        TransferDialogs.showResult(
                            context = context,
                            title = ref.name,
                            message = context.getString(
                                R.string.spotify_import_result,
                                ref.name,
                                matchedSongs.size,
                                mapping.matches.size + mapping.unmatchedRemote.size
                            ),
                            success = true
                        )
                    }
                }
                .setNegativeButton(R.string.spotify_oauth_cancel, null)
                .show()
        }
    }

    private fun apiClient(context: android.content.Context): SpotifyApiClient {
        val client = HttpClientProvider.forTimeouts(
            connectTimeoutSec = 15,
            readTimeoutSec = 30,
            writeTimeoutSec = 30
        ).newBuilder().build()
        return SpotifyApiClient(transport = OkHttpSpotifyTransport(client))
    }
}
