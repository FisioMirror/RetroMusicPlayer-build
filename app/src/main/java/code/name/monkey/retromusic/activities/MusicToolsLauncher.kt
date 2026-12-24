/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.activities

import android.content.Context
import android.content.Intent
import code.name.monkey.retromusic.activities.djia.DjSessionActivity
import code.name.monkey.retromusic.activities.djia.RecommendationsActivity
import code.name.monkey.retromusic.activities.identify.AudioIdentifyActivity
import code.name.monkey.retromusic.youtube.YouTubeDownloadActivity

object MusicToolsLauncher {
    enum class Tool {
        DUPLICATES,
        IDENTIFY,
        DJ_SESSIONS,
        RECOMMENDATIONS,
        ACTIVITY,
        YOUTUBE_DOWNLOAD
    }

    fun launch(context: Context, tool: Tool) {
        val intent = when (tool) {
            Tool.DUPLICATES -> DuplicateScanActivity.newIntent(context)
            Tool.IDENTIFY -> Intent(context, AudioIdentifyActivity::class.java)
            Tool.DJ_SESSIONS -> Intent(context, DjSessionActivity::class.java)
            Tool.RECOMMENDATIONS -> Intent(context, RecommendationsActivity::class.java)
            Tool.ACTIVITY -> AppActivityActivity.newIntent(context)
            Tool.YOUTUBE_DOWNLOAD -> Intent(context, YouTubeDownloadActivity::class.java)
        }
        context.startActivity(intent)
    }
}
