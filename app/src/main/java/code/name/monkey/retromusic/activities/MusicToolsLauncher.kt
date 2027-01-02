/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.content.Context
import android.content.Intent
import code.name.monkey.retromusic.activities.djia.DjAssistantActivity
import code.name.monkey.retromusic.activities.djia.DjSessionActivity
import code.name.monkey.retromusic.activities.djia.RecommendationsActivity
import code.name.monkey.retromusic.activities.identify.AudioIdentifyActivity
import code.name.monkey.retromusic.extensions.isYouTubeDownloadAvailable
import code.name.monkey.retromusic.extensions.launchYouTubeDownload
import code.name.monkey.retromusic.service.djia.DjUnifiedTool

object MusicToolsLauncher {
    enum class Tool {
        DUPLICATES,
        IDENTIFY,
        DJ_SESSIONS,
        RECOMMENDATIONS,
        ACTIVITY,
        TAG_TOOLS,
        AUDIO_EFFECTS,
        AUDIO_OUTPUT,
        ASSISTANT,
        DRIVE_CLOUD,
        JAM,
        VAULT,
        YOUTUBE_DOWNLOAD,
        SEARCH,
        PLAYLISTS,
        ARTISTS,
        ALBUMS,
        GENRES,
        RELEASE_RADAR
    }

    /** true si la herramienta existe en este flavor (N4: YouTube sólo en `normal`). */
    fun isAvailable(context: Context, tool: Tool): Boolean = when (tool) {
        Tool.YOUTUBE_DOWNLOAD -> context.isYouTubeDownloadAvailable()
        else -> true
    }

    /** Lanza la herramienta. Devuelve false si no está disponible en este flavor. */
    fun launch(context: Context, tool: Tool): Boolean {
        if (tool == Tool.YOUTUBE_DOWNLOAD) {
            return context.launchYouTubeDownload()
        }
        val intent = when (tool) {
            Tool.DUPLICATES -> DuplicateScanActivity.newIntent(context)
            Tool.IDENTIFY -> Intent(context, AudioIdentifyActivity::class.java)
            Tool.DJ_SESSIONS -> Intent(context, DjSessionActivity::class.java)
            Tool.RECOMMENDATIONS -> Intent(context, RecommendationsActivity::class.java)
            Tool.ACTIVITY -> AppActivityActivity.newIntent(context)
            Tool.TAG_TOOLS -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_TAG_TOOLS, true)
            Tool.AUDIO_EFFECTS -> Intent(context, InternalAudioEffectsActivity::class.java)
            Tool.AUDIO_OUTPUT -> Intent(context, AudioOutputActivity::class.java)
            Tool.ASSISTANT -> Intent(context, DjAssistantActivity::class.java)
            Tool.DRIVE_CLOUD -> Intent(context, DriveCloudActivity::class.java)
            Tool.JAM -> Intent(context, JamActivity::class.java)
            Tool.VAULT -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_VAULT, true)
            Tool.SEARCH -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_SECTION, "search")
            Tool.PLAYLISTS -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_SECTION, "playlists")
            Tool.ARTISTS -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_SECTION, "artists")
            Tool.ALBUMS -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_SECTION, "albums")
            Tool.GENRES -> Intent(context, MainActivity::class.java)
                .putExtra(MainActivity.OPEN_SECTION, "genres")
            Tool.RELEASE_RADAR -> Intent(context, ReleaseRadarActivity::class.java)
            Tool.YOUTUBE_DOWNLOAD -> return context.launchYouTubeDownload()
        }
        context.startActivity(intent)
        return true
    }

    fun launch(context: Context, tool: DjUnifiedTool): Boolean {
        val destination = when (tool) {
            DjUnifiedTool.TAG_TOOLS -> Tool.TAG_TOOLS
            DjUnifiedTool.IDENTIFY -> Tool.IDENTIFY
            DjUnifiedTool.DUPLICATES -> Tool.DUPLICATES
            DjUnifiedTool.DJ_SESSIONS -> Tool.DJ_SESSIONS
            DjUnifiedTool.RECOMMENDATIONS -> Tool.RECOMMENDATIONS
            DjUnifiedTool.ACTIVITY -> Tool.ACTIVITY
            DjUnifiedTool.AUDIO_EFFECTS -> Tool.AUDIO_EFFECTS
            DjUnifiedTool.ASSISTANT -> Tool.ASSISTANT
            DjUnifiedTool.DRIVE_CLOUD -> Tool.DRIVE_CLOUD
            DjUnifiedTool.JAM -> Tool.JAM
            DjUnifiedTool.VAULT -> Tool.VAULT
            DjUnifiedTool.SEARCH -> Tool.SEARCH
            DjUnifiedTool.PLAYLISTS -> Tool.PLAYLISTS
            DjUnifiedTool.ARTISTS -> Tool.ARTISTS
            DjUnifiedTool.ALBUMS -> Tool.ALBUMS
            DjUnifiedTool.GENRES -> Tool.GENRES
            DjUnifiedTool.RELEASE_RADAR -> Tool.RELEASE_RADAR
        }
        return launch(context, destination)
    }
}
