/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.activities

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.lifecycle.lifecycleScope
import androidx.navigation.contains
import androidx.navigation.ui.setupWithNavController
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsCastActivity
import code.name.monkey.retromusic.extensions.*
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.helper.SearchQueryHelper.getSongs
import code.name.monkey.retromusic.interfaces.IScrollHelper
import code.name.monkey.retromusic.model.CategoryInfo
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.repository.PlaylistSongsLoader
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.djia.DjAction
import code.name.monkey.retromusic.service.djia.DjActionRequest
import code.name.monkey.retromusic.service.djia.DjAssistantContextStore
import code.name.monkey.retromusic.service.djia.DjAssistantPolicy
import code.name.monkey.retromusic.service.djia.DjAuthorization
import code.name.monkey.retromusic.service.djia.DjSurface
import code.name.monkey.retromusic.util.AppRater
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.logE
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get

class MainActivity : AbsCastActivity() {
    companion object {
        const val TAG = "MainActivity"
        const val EXPAND_PANEL = "expand_panel"
        const val OPEN_VAULT = "open_vault"
        const val OPEN_TAG_TOOLS = "open_tag_tools"
        const val OPEN_SECTION = "open_section"

        /** Secciones originales de Retro Music accesibles desde el asistente DJ. */
        val sectionDestinations = mapOf(
            "search" to R.id.action_search,
            "playlists" to R.id.action_playlist,
            "artists" to R.id.action_artist,
            "albums" to R.id.action_album,
            "genres" to R.id.action_genre,
            "songs" to R.id.action_song,
            "folders" to R.id.action_folder
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTaskDescriptionColorAuto()
        hideStatusBar()
        updateTabs()
        AppRater.appLaunched(this)

        setupNavigationController()

        if (intent?.getBooleanExtra(OPEN_VAULT, false) == true) {
            intent?.removeExtra(OPEN_VAULT)
            requestOpenVault()
        }
        if (intent?.getBooleanExtra(OPEN_TAG_TOOLS, false) == true) {
            intent?.removeExtra(OPEN_TAG_TOOLS)
            requestOpenTagTools()
        }
        intent?.getStringExtra(OPEN_SECTION)?.let { section ->
            intent?.removeExtra(OPEN_SECTION)
            sectionDestinations[section]?.let { destinationId ->
                findNavController(R.id.fragment_container).navigate(destinationId)
            }
        }

        WhatsNewFragment.showChangeLog(this)
    }

    override fun onResume() {
        super.onResume()
        val destinationId = findNavController(R.id.fragment_container).currentDestination?.id
        DjAssistantContextStore.update {
            it.copy(
                surface = djSurfaceForDestination(destinationId),
                vaultUnlocked = false,
                audioUploadAuthorized = false,
                networkMetadataAuthorized = PreferenceUtil.networkMetadataEnabled
            )
        }
    }

    private fun djSurfaceForDestination(destinationId: Int?): DjSurface = when (destinationId) {
        R.id.stats_fragment -> DjSurface.STATS
        R.id.lyrics_fragment, R.id.playing_queue_fragment -> DjSurface.PLAYER
        R.id.vault_picker_fragment -> DjSurface.VAULT
        else -> DjSurface.HOME
    }

    private fun setupNavigationController() {
        val navController = findNavController(R.id.fragment_container)
        val navInflater = navController.navInflater
        val navGraph = navInflater.inflate(R.navigation.main_graph)

        val categoryInfo: CategoryInfo = PreferenceUtil.libraryCategory.first { it.visible }
        if (categoryInfo.visible) {
            if (!navGraph.contains(PreferenceUtil.lastTab)) PreferenceUtil.lastTab =
                categoryInfo.category.id
            navGraph.setStartDestination(
                if (PreferenceUtil.rememberLastTab) {
                    PreferenceUtil.lastTab.let {
                        if (it == 0) {
                            categoryInfo.category.id
                        } else {
                            it
                        }
                    }
                } else categoryInfo.category.id
            )
        }
        navController.graph = navGraph
        navigationView.setupWithNavController(navController)
        // Scroll Fragment to top
        navigationView.setOnItemReselectedListener {
            currentFragment(R.id.fragment_container).apply {
                if (this is IScrollHelper) {
                    scrollToTop()
                }
            }
        }
        navController.addOnDestinationChangedListener { _, destination, _ ->
            DjAssistantContextStore.update {
                it.copy(surface = djSurfaceForDestination(destination.id))
            }
            if (destination.id == navGraph.startDestinationId) {
                currentFragment(R.id.fragment_container)?.enterTransition = null
            }
            when (destination.id) {
                R.id.action_home, R.id.action_song, R.id.action_album, R.id.action_artist, R.id.action_folder, R.id.action_playlist, R.id.action_genre, R.id.action_search -> {
                    // Save the last tab
                    if (PreferenceUtil.rememberLastTab) {
                        saveTab(destination.id)
                    }
                    // Show Bottom Navigation Bar
                    setBottomNavVisibility(visible = true, animate = true)
                }
                R.id.playing_queue_fragment -> {
                    setBottomNavVisibility(visible = false, hideBottomSheet = true)
                }
                else -> setBottomNavVisibility(
                    visible = false,
                    animate = true
                ) // Hide Bottom Navigation Bar
            }
        }
    }

    /** Autoriza toda apertura del baúl, incluido el comando de voz y intents externos. */
    internal fun requestOpenVault() {
        val authorization = DjAssistantPolicy.authorize(
            DjActionRequest(DjAction.OPEN_VAULT),
            DjAssistantContextStore.snapshot()
        )
        when (authorization) {
            DjAuthorization.DENIED -> showToast(R.string.dj_vault_open_denied)
            DjAuthorization.CONFIRMATION_REQUIRED -> {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.vault_lock_title)
                    .setMessage(R.string.dj_vault_open_confirm)
                    .setNegativeButton(android.R.string.cancel, null)
                    .setPositiveButton(R.string.dj_vault_open_continue) { _, _ ->
                        openVaultPicker()
                    }
                    .show()
                    .colorButtons()
            }
            DjAuthorization.ALLOWED -> openVaultPicker()
        }
    }

    private fun openVaultPicker() {
        runCatching {
            findNavController(R.id.fragment_container).navigate(R.id.vault_picker_fragment)
        }
    }

    private fun requestOpenTagTools() {
        runCatching {
            findNavController(R.id.fragment_container).navigate(R.id.tag_tools_fragment)
        }
    }

    private fun saveTab(id: Int) {
        if (PreferenceUtil.libraryCategory.firstOrNull { it.category.id == id }?.visible == true) {
            PreferenceUtil.lastTab = id
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        if (intent?.getBooleanExtra(OPEN_VAULT, false) == true) {
            intent?.removeExtra(OPEN_VAULT)
            requestOpenVault()
        }
        if (intent?.getBooleanExtra(OPEN_TAG_TOOLS, false) == true) {
            intent?.removeExtra(OPEN_TAG_TOOLS)
            requestOpenTagTools()
        }
        val expand = intent?.extra<Boolean>(EXPAND_PANEL)?.value ?: false
        if (expand && PreferenceUtil.isExpandPanel) {
            fromNotification = true
            slidingPanel.bringToFront()
            expandPanel()
            intent?.removeExtra(EXPAND_PANEL)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        intent ?: return
        handlePlaybackIntent(intent)
    }

    @Suppress("deprecation")
    private fun handlePlaybackIntent(intent: Intent) {
        lifecycleScope.launch(IO) {
            val uri: Uri? = intent.data
            val mimeType: String? = intent.type
            var handled = false
            if (intent.action != null &&
                intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
            ) {
                val songs: List<Song> = getSongs(intent.extras!!)
                if (MusicPlayerRemote.shuffleMode == MusicService.SHUFFLE_MODE_SHUFFLE) {
                    MusicPlayerRemote.openAndShuffleQueue(songs, true)
                } else {
                    MusicPlayerRemote.openQueue(songs, 0, true)
                }
                handled = true
            }
            if (uri != null && uri.toString().isNotEmpty()) {
                MusicPlayerRemote.playFromUri(this@MainActivity, uri)
                handled = true
            } else if (MediaStore.Audio.Playlists.CONTENT_TYPE == mimeType) {
                val id = parseLongFromIntent(intent, "playlistId", "playlist")
                if (id >= 0L) {
                    val position: Int = intent.getIntExtra("position", 0)
                    val songs: List<Song> = PlaylistSongsLoader.getPlaylistSongList(get(), id)
                    MusicPlayerRemote.openQueue(songs, position, true)
                    handled = true
                }
            } else if (MediaStore.Audio.Albums.CONTENT_TYPE == mimeType) {
                val id = parseLongFromIntent(intent, "albumId", "album")
                if (id >= 0L) {
                    val position: Int = intent.getIntExtra("position", 0)
                    val songs = libraryViewModel.albumById(id).songs
                    MusicPlayerRemote.openQueue(
                        songs,
                        position,
                        true
                    )
                    handled = true
                }
            } else if (MediaStore.Audio.Artists.CONTENT_TYPE == mimeType) {
                val id = parseLongFromIntent(intent, "artistId", "artist")
                if (id >= 0L) {
                    val position: Int = intent.getIntExtra("position", 0)
                    val songs: List<Song> = libraryViewModel.artistById(id).songs
                    MusicPlayerRemote.openQueue(
                        songs,
                        position,
                        true
                    )
                    handled = true
                }
            }
            if (handled) {
                setIntent(Intent())
            }
        }
    }

    private fun parseLongFromIntent(
        intent: Intent,
        longKey: String,
        stringKey: String,
    ): Long {
        var id = intent.getLongExtra(longKey, -1)
        if (id < 0) {
            val idString = intent.getStringExtra(stringKey)
            if (idString != null) {
                try {
                    id = idString.toLong()
                } catch (e: NumberFormatException) {
                    logE(e)
                }
            }
        }
        return id
    }
}
