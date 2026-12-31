/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.fragments.settings

import android.content.Intent
import android.net.Uri
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.network.HttpClientProvider
import code.name.monkey.retromusic.network.transfer.ConnectorAuthException
import code.name.monkey.retromusic.network.transfer.ConnectorAuthServices
import code.name.monkey.retromusic.network.transfer.ConnectorKind
import code.name.monkey.retromusic.network.transfer.ConnectorLocalTrack
import code.name.monkey.retromusic.network.transfer.ConnectorSyncService
import code.name.monkey.retromusic.network.transfer.DeezerApiClient
import code.name.monkey.retromusic.network.transfer.OkHttpTransferTransport
import code.name.monkey.retromusic.network.transfer.PlaylistTransferProtocol
import code.name.monkey.retromusic.network.transfer.RemotePlaylistConnector
import code.name.monkey.retromusic.network.transfer.TidalApiClient
import code.name.monkey.retromusic.network.transfer.TransferApiException
import code.name.monkey.retromusic.network.transfer.TransferAuthException
import code.name.monkey.retromusic.network.transfer.TransferCancelledException
import code.name.monkey.retromusic.network.transfer.TransferForbiddenException
import code.name.monkey.retromusic.network.transfer.TransferHttpClient
import code.name.monkey.retromusic.network.transfer.TransferMode
import code.name.monkey.retromusic.network.transfer.YouTubeDataClient
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * UI de conectores oficiales (YouTube Music vía YouTube Data API, Deezer y TIDAL).
 * Solo recibe canciones públicas: el llamador filtra el baúl antes de invocar.
 */
object PlaylistConnectorUi {

    private enum class Action(val mode: TransferMode, val dryRun: Boolean) {
        DRY_CREATE(TransferMode.CREATE_NEW, true),
        CREATE(TransferMode.CREATE_NEW, false),
        DRY_UPDATE(TransferMode.UPDATE_EXISTING, true),
        UPDATE(TransferMode.UPDATE_EXISTING, false)
    }

    fun sendPlaylist(fragment: Fragment, playlistName: String, songs: List<Song>) {
        val context = fragment.requireContext()
        if (songs.isEmpty()) {
            TransferDialogs.showMessage(
                context = context,
                title = context.getString(R.string.connector_sync_menu),
                message = context.getString(R.string.connector_sync_empty),
                iconRes = R.drawable.ic_playlist_play
            )
            return
        }
        val kinds = ConnectorAuthServices.connectableKinds
        val options = kinds.map { kind ->
            val auth = ConnectorAuthServices.forKind(context, kind)
            TransferDialogs.Option(
                title = kind.displayName,
                subtitle = auth?.statusLabel().orEmpty(),
                iconRes = TransferDialogs.connectorIcon(kind)
            )
        }
        TransferDialogs.showOptions(
            context = context,
            title = context.getString(R.string.connector_choose_title),
            iconRes = R.drawable.ic_playlist_play,
            options = options
        ) { which ->
            chooseConnector(fragment, playlistName, songs, kinds[which])
        }
    }

    private fun chooseConnector(
        fragment: Fragment,
        playlistName: String,
        songs: List<Song>,
        kind: ConnectorKind
    ) {
        val context = fragment.requireContext()
        val auth = ConnectorAuthServices.forKind(context, kind) ?: return
        if (!auth.isConfigured) {
            TransferDialogs.showMessage(
                context = context,
                title = context.getString(R.string.connector_not_configured_title, kind.displayName),
                message = context.getString(
                    R.string.connector_not_configured_message,
                    kind.displayName,
                    ConnectorAuthServices.configHint(kind)
                ),
                iconRes = R.drawable.ic_info_outline
            )
            return
        }
        if (!auth.isConnected) {
            TransferDialogs.showMessage(
                context = context,
                title = kind.displayName,
                message = context.getString(R.string.connector_connect_message, kind.displayName),
                iconRes = TransferDialogs.connectorIcon(kind),
                positiveLabel = R.string.connector_connect,
                negativeLabel = R.string.spotify_oauth_cancel,
                onPositive = { ConnectorAuthUi.startAuthorization(fragment, kind) }
            )
            return
        }
        val actions = Action.entries.toTypedArray()
        val options = actions.map { action ->
            TransferDialogs.Option(
                title = context.getString(
                    when (action) {
                        Action.DRY_CREATE -> R.string.connector_sync_action_dry_create
                        Action.CREATE -> R.string.connector_sync_action_create
                        Action.DRY_UPDATE -> R.string.connector_sync_action_dry_update
                        Action.UPDATE -> R.string.connector_sync_action_update
                    }
                ),
                iconRes = when (action) {
                    Action.DRY_CREATE, Action.DRY_UPDATE -> R.drawable.ic_search
                    Action.CREATE -> R.drawable.ic_playlist_add
                    Action.UPDATE -> R.drawable.ic_refresh
                }
            )
        }
        TransferDialogs.showOptions(
            context = context,
            title = context.getString(R.string.connector_sync_choose_title, playlistName, kind.displayName),
            message = context.getString(R.string.connector_sync_choose_message, songs.size),
            iconRes = TransferDialogs.connectorIcon(kind),
            options = options
        ) { which ->
            runSync(fragment, playlistName, songs, kind, actions[which])
        }
    }

    private fun runSync(
        fragment: Fragment,
        playlistName: String,
        songs: List<Song>,
        kind: ConnectorKind,
        action: Action
    ) {
        val context = fragment.requireContext()
        val cancelled = AtomicBoolean(false)
        val progress = TransferDialogs.showProgress(
            context = context,
            title = context.getString(R.string.connector_sync_progress_title, kind.displayName),
            message = context.getString(R.string.connector_sync_progress_message),
            onCancel = { cancelled.set(true) }
        )

        val localTracks = songs.map { song ->
            ConnectorLocalTrack(title = song.title, artist = song.artistName, album = song.albumName)
        }

        fragment.lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val auth = ConnectorAuthServices.forKind(context.applicationContext, kind)
                        ?: throw ConnectorAuthException("Servicio no soportado")
                    val client = HttpClientProvider.forTimeouts(
                        connectTimeoutSec = 15,
                        readTimeoutSec = 30,
                        writeTimeoutSec = 30
                    ).newBuilder().build()
                    val http = TransferHttpClient(
                        transport = OkHttpTransferTransport(client),
                        shouldCancel = { cancelled.get() }
                    )
                    val connector: RemotePlaylistConnector = when (kind) {
                        ConnectorKind.YOUTUBE_MUSIC -> YouTubeDataClient(http)
                        ConnectorKind.DEEZER -> DeezerApiClient(http)
                        ConnectorKind.TIDAL -> TidalApiClient(
                            http,
                            countryCode = Locale.getDefault().country.ifBlank { "US" }
                        )
                        ConnectorKind.SPOTIFY -> throw ConnectorAuthException("Usá el flujo de Spotify")
                    }
                    val sync = ConnectorSyncService(
                        connector = connector,
                        tokenProvider = { auth.validAccessToken() },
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
                    Result.success(outcome)
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            if (!fragment.isAdded) return@launch
            progress.dismiss()
            result.fold(
                onSuccess = { outcome ->
                    val body = buildString {
                        if (action.dryRun) {
                            append(context.getString(R.string.connector_sync_dry_run_banner))
                            append("\n\n")
                        }
                        append(outcome.plan.summary())
                        outcome.createdPlaylistId?.let {
                            append("\n").append(context.getString(R.string.connector_sync_created, it))
                        }
                        outcome.updatedPlaylistId?.let {
                            append("\n").append(context.getString(R.string.connector_sync_updated, it))
                        }
                        if (outcome.tracksAdded > 0) {
                            append("\n").append(context.getString(R.string.connector_sync_added, outcome.tracksAdded))
                        }
                        if (outcome.itemsRemoved > 0) {
                            append("\n").append(context.getString(R.string.connector_sync_removed, outcome.itemsRemoved))
                        }
                        val unmatched = outcome.plan.mapping.unmatched
                        if (unmatched.isNotEmpty()) {
                            append("\n\n").append(context.getString(R.string.connector_sync_unmatched)).append("\n")
                            append(unmatched.take(10).joinToString("\n") { "• ${it.title} — ${it.artist}" })
                        }
                    }
                    showResult(
                        fragment,
                        context.getString(R.string.connector_sync_done_title),
                        body,
                        success = true
                    )
                },
                onFailure = { error ->
                    val message = when (error) {
                        is TransferCancelledException -> context.getString(R.string.connector_sync_cancelled)
                        is TransferAuthException, is TransferForbiddenException,
                        is TransferApiException, is ConnectorAuthException ->
                            context.getString(
                                R.string.connector_sync_error,
                                error.message ?: error.javaClass.simpleName
                            )
                        else -> context.getString(
                            R.string.connector_sync_error,
                            error.message ?: error.javaClass.simpleName
                        )
                    }
                    showResult(
                        fragment,
                        context.getString(R.string.connector_sync_done_title),
                        message,
                        success = false
                    )
                }
            )
        }
    }

    private fun showResult(fragment: Fragment, title: String, message: String, success: Boolean) {
        if (!fragment.isAdded) return
        TransferDialogs.showResult(
            context = fragment.requireContext(),
            title = title,
            message = message,
            success = success
        )
    }
}

/** Ajustes y conexión OAuth de los conectores externos. */
object ConnectorAuthUi {
    fun show(fragment: Fragment) {
        val context = fragment.requireContext()
        val kinds = ConnectorAuthServices.connectableKinds
        val options = kinds.map { kind ->
            val auth = ConnectorAuthServices.forKind(context, kind)
            TransferDialogs.Option(
                title = kind.displayName,
                subtitle = auth?.statusLabel().orEmpty(),
                iconRes = TransferDialogs.connectorIcon(kind)
            )
        }
        TransferDialogs.showOptions(
            context = context,
            title = context.getString(R.string.connector_pref_title),
            message = context.getString(R.string.connector_pref_summary),
            iconRes = R.drawable.ic_playlist_play,
            options = options,
            negativeLabel = R.string.spotify_sync_close
        ) { which ->
            handleConnectorClick(fragment, kinds[which])
        }
    }

    private fun handleConnectorClick(fragment: Fragment, kind: ConnectorKind) {
        val context = fragment.requireContext()
        val auth = ConnectorAuthServices.forKind(context, kind) ?: return
        if (!auth.isConfigured) {
            TransferDialogs.showMessage(
                context = context,
                title = context.getString(R.string.connector_not_configured_title, kind.displayName),
                message = context.getString(
                    R.string.connector_not_configured_message,
                    kind.displayName,
                    ConnectorAuthServices.configHint(kind)
                ),
                iconRes = R.drawable.ic_info_outline
            )
            return
        }
        if (auth.isConnected) {
            TransferDialogs.showMessage(
                context = context,
                title = context.getString(R.string.connector_disconnect_title, kind.displayName),
                message = context.getString(R.string.connector_disconnect_message, kind.displayName),
                iconRes = TransferDialogs.connectorIcon(kind),
                positiveLabel = R.string.connector_disconnect,
                negativeLabel = R.string.spotify_oauth_cancel,
                onPositive = {
                    runCatching { auth.logout() }
                    fragment.view?.let {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.connector_disconnected, kind.displayName),
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                    refreshSettingsSummary(fragment)
                }
            )
            return
        }
        startAuthorization(fragment, kind)
    }

    fun startAuthorization(fragment: Fragment, kind: ConnectorKind) {
        val context = fragment.requireContext()
        val auth = ConnectorAuthServices.forKind(context, kind) ?: return
        try {
            val url = auth.createAuthorizationUrl()
            fragment.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            android.widget.Toast.makeText(
                context,
                context.getString(R.string.connector_connect_opened, kind.displayName),
                android.widget.Toast.LENGTH_LONG
            ).show()
        } catch (e: Exception) {
            android.widget.Toast.makeText(
                context,
                context.getString(
                    R.string.connector_connect_error,
                    kind.displayName,
                    e.message ?: e.javaClass.simpleName
                ),
                android.widget.Toast.LENGTH_LONG
            ).show()
        }
    }

    fun summary(context: android.content.Context): String {
        val connected = ConnectorAuthServices.connectableKinds.mapNotNull { kind ->
            val auth = ConnectorAuthServices.forKind(context, kind)
            if (auth?.isConfigured == true && auth.isConnected) kind.displayName else null
        }
        return if (connected.isEmpty()) {
            context.getString(R.string.connector_summary_none)
        } else {
            context.getString(R.string.connector_summary_connected, connected.joinToString(", "))
        }
    }

    private fun refreshSettingsSummary(fragment: Fragment) {
        (fragment as? androidx.preference.PreferenceFragmentCompat)
            ?.findPreference<androidx.preference.Preference>("playlist_connectors")
            ?.summary = summary(fragment.requireContext())
    }
}
