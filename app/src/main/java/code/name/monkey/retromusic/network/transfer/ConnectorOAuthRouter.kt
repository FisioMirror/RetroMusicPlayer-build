/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.network.transfer

import android.content.Context
import android.net.Uri
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthService
import java.net.URI

/** Resuelve el callback `retromusic://oauth/callback` según el state pendiente de cada conector. */
object ConnectorOAuthRouter {
    fun handle(context: Context, uri: Uri): String {
        val parsed = URI.create(uri.toString())
        val query = ConnectorOAuthUtils.queryParameters(parsed.rawQuery)
        val fragment = ConnectorOAuthUtils.queryParameters(parsed.rawFragment)
        val state = query["state"] ?: fragment["state"]
            ?: throw ConnectorAuthException("El callback OAuth no incluyó state")

        val spotify = SpotifyOAuthService(context.applicationContext)
        if (spotify.pendingState() == state) {
            val account = spotify.handleCallback(uri)
            return "${account.displayName ?: account.id} conectado"
        }
        val drive = GoogleDriveOAuthService(context.applicationContext)
        if (drive.pendingState() == state) {
            drive.handleCallback(uri)
            return "Google Drive conectado"
        }
        val services: List<ConnectorAuthService> = listOf(
            GoogleOAuthService(context.applicationContext),
            TidalOAuthService(context.applicationContext),
            DeezerOAuthService(context.applicationContext)
        )
        for (service in services) {
            if (service.pendingState() == state) {
                val account = service.handleCallback(uri)
                return "${service.kind.displayName} conectado"
            }
        }
        throw ConnectorAuthException("No hay una autorización pendiente para este callback")
    }
}
