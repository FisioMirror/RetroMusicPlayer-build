/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import android.content.Context

/** Fábrica de servicios OAuth de los conectores externos. */
object ConnectorAuthServices {
    val connectableKinds: List<ConnectorKind> = listOf(
        ConnectorKind.YOUTUBE_MUSIC,
        ConnectorKind.DEEZER,
        ConnectorKind.TIDAL
    )

    fun forKind(context: Context, kind: ConnectorKind): ConnectorAuthService? = when (kind) {
        ConnectorKind.YOUTUBE_MUSIC -> GoogleOAuthService(context.applicationContext)
        ConnectorKind.DEEZER -> DeezerOAuthService(context.applicationContext)
        ConnectorKind.TIDAL -> TidalOAuthService(context.applicationContext)
        ConnectorKind.SPOTIFY -> null
    }

    fun configHint(kind: ConnectorKind): String = when (kind) {
        ConnectorKind.YOUTUBE_MUSIC -> "RETRO_GOOGLE_CLIENT_ID (proyecto Google Cloud con YouTube Data API v3 habilitada y redirect retromusic://oauth/callback)"
        ConnectorKind.DEEZER -> "RETRO_DEEZER_APP_ID (app Deezer con redirect retromusic://oauth/callback)"
        ConnectorKind.TIDAL -> "RETRO_TIDAL_CLIENT_ID (app TIDAL Developer con scopes search.read playlists.read playlists.write y redirect retromusic://oauth/callback)"
        ConnectorKind.SPOTIFY -> "RETRO_SPOTIFY_CLIENT_ID"
    }
}
