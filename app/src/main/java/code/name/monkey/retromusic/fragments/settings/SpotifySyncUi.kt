/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.settings

import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.spotify.OkHttpSpotifyTransport
import code.name.monkey.retromusic.network.spotify.SpotifyApiClient
import code.name.monkey.retromusic.network.spotify.SpotifyApiException
import code.name.monkey.retromusic.network.spotify.SpotifyAuthException
import code.name.monkey.retromusic.network.spotify.SpotifyCancelledException
import code.name.monkey.retromusic.network.spotify.SpotifyLocalTrack
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthService
import code.name.monkey.retromusic.network.spotify.SpotifyPlaylistSyncService
import code.name.monkey.retromusic.network.spotify.SpotifySyncMode
import code.name.monkey.retromusic.network.spotify.SpotifySyncPlan
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UI del Plan A de Spotify: desde una playlist local (sin baúl) permite simular (dry-run),
 * crear o actualizar la playlist remota. El trabajo pesado corre en IO y se puede cancelar
 * con el botón Cancelar del diálogo de progreso (la cancelación se consulta antes de cada
 * request/escritura en [SpotifyApiClient] y [SpotifyPlaylistSyncService]).
 */
object SpotifySyncUi {

    private enum class Action(val mode: SpotifySyncMode, val dryRun: Boolean) {
        DRY_CREATE(SpotifySyncMode.CREATE_NEW, true),
        CREATE(SpotifySyncMode.CREATE_NEW, false),
        DRY_UPDATE(SpotifySyncMode.UPDATE_EXISTING, true),
        UPDATE(SpotifySyncMode.UPDATE_EXISTING, false)
    }

    fun sendPlaylist(fragment: Fragment, playlistName: String, songs: List<Song>) {
        val context = fragment.requireContext()
        val oauth = SpotifyOAuthService(context.applicationContext)
        if (!oauth.isConfigured || !oauth.isConnected) {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.spotify_sync_menu)
                .setMessage(R.string.spotify_sync_not_connected)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        if (songs.isEmpty()) {
            MaterialAlertDialogBuilder(context)
                .setTitle(R.string.spotify_sync_menu)
                .setMessage(R.string.spotify_sync_empty)
                .setPositiveButton(android.R.string.ok, null)
                .show()
            return
        }
        val actions = Action.entries.toTypedArray()
        val labels = actions.map { action ->
            context.getString(
                when (action) {
                    Action.DRY_CREATE -> R.string.spotify_sync_action_dry_create
                    Action.CREATE -> R.string.spotify_sync_action_create
                    Action.DRY_UPDATE -> R.string.spotify_sync_action_dry_update
                    Action.UPDATE -> R.string.spotify_sync_action_update
                }
            )
        }.toTypedArray()
        MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.spotify_sync_choose_title, playlistName))
            .setMessage(
                context.getString(
                    R.string.spotify_sync_choose_message,
                    songs.size
                )
            )
            .setItems(labels) { _, which ->
                runSync(fragment, playlistName, songs, actions[which], oauth)
            }
            .setNegativeButton(R.string.spotify_oauth_cancel, null)
            .show()
    }

    private fun runSync(
        fragment: Fragment,
        playlistName: String,
        songs: List<Song>,
        action: Action,
        oauth: SpotifyOAuthService
    ) {
        val context = fragment.requireContext()
        val cancelled = AtomicBoolean(false)
        val progress = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.spotify_sync_progress_title)
            .setMessage(R.string.spotify_sync_progress_message)
            .setCancelable(false)
            .setNegativeButton(R.string.spotify_oauth_cancel) { dialog, _ ->
                cancelled.set(true)
                dialog.dismiss()
            }
            .show()

        val localTracks = songs.map { song ->
            SpotifyLocalTrack(
                title = song.title,
                artist = song.artistName,
                album = song.albumName
            )
        }

        fragment.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val client = HttpClientProvider.forTimeouts(
                        connectTimeoutSec = 15,
                        readTimeoutSec = 30,
                        writeTimeoutSec = 30
                    ).newBuilder().build()
                    val api = SpotifyApiClient(
                        transport = OkHttpSpotifyTransport(client),
                        shouldCancel = { cancelled.get() }
                    )
                    val sync = SpotifyPlaylistSyncService(
                        api = api,
                        tokenProvider = { oauth.validAccessToken() },
                        shouldCancel = { cancelled.get() }
                    )
                    val plan = sync.buildPlan(
                        localTracks = localTracks,
                        name = playlistName,
                        mode = action.mode,
                        description = "Importada desde RetroMusicPlayer",
                        public = false,
                        existingPlaylistId = null
                    )
                    val outcome = sync.execute(plan, dryRun = action.dryRun)
                    Result.success(outcome to plan)
                } catch (e: SpotifyCancelledException) {
                    Result.failure(e)
                } catch (e: SpotifyAuthException) {
                    Result.failure(e)
                } catch (e: SpotifyApiException) {
                    Result.failure(e)
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (!fragment.isAdded) return@launch
            progress.dismiss()
            result.fold(
                onSuccess = { (outcome, plan) ->
                    val body = buildString {
                        if (action.dryRun) {
                            append(context.getString(R.string.spotify_sync_dry_run_banner))
                            append("\n\n")
                        }
                        append(outcome.plan.summary())
                        outcome.createdPlaylist?.let {
                            append("\nPlaylist creada: ").append(it.name).append(" (").append(it.id).append(")")
                        }
                        outcome.updatedPlaylistId?.let {
                            append("\nPlaylist actualizada: ").append(it)
                        }
                        if (!action.dryRun && outcome.tracksWritten > 0) {
                            append("\nPistas escritas: ").append(outcome.tracksWritten)
                        }
                        if (plan.mapping.unmatched.isNotEmpty()) {
                            append("\n\nSin coincidencia (no se agregaron):\n")
                            append(plan.mapping.unmatched.take(10).joinToString("\n") {
                                "• ${it.title} — ${it.artist}"
                            })
                        }
                    }
                    showResult(fragment, context.getString(R.string.spotify_sync_done_title), body)
                },
                onFailure = { error ->
                    val message = if (error is SpotifyCancelledException) {
                        context.getString(R.string.spotify_sync_cancelled)
                    } else {
                        context.getString(
                            R.string.spotify_sync_error,
                            error.message ?: error.javaClass.simpleName
                        )
                    }
                    showResult(fragment, context.getString(R.string.spotify_sync_done_title), message)
                }
            )
        }
    }

    private fun showResult(fragment: Fragment, title: String, message: String) {
        if (!fragment.isAdded) return
        MaterialAlertDialogBuilder(fragment.requireContext())
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.spotify_sync_close, null)
            .show()
    }
}
