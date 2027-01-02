package code.name.monkey.retromusic.network.transfer

import android.content.Context
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.network.spotify.SpotifyOAuthException
import java.io.IOException

object ConnectorOAuthErrorMessages {
    fun describe(context: Context, error: Throwable): String = when (error) {
        is SpotifyOAuthException -> error.message
            ?: context.getString(R.string.spotify_oauth_unknown_error)
        is ConnectorAuthException -> error.message
            ?: context.getString(R.string.connector_oauth_unknown_error)
        is IOException -> context.getString(
            R.string.connector_oauth_network_error,
            error.javaClass.simpleName
        )
        else -> context.getString(
            R.string.connector_oauth_local_error,
            error.javaClass.simpleName
        )
    }
}
