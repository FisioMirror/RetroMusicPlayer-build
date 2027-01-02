/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

import android.content.Context
import androidx.annotation.StringRes
import code.name.monkey.retromusic.R

/** Traduce un [YouTubeFailure] a un mensaje claro para el usuario (N4). */
object YouTubeErrorMessages {

    @StringRes
    fun stringRes(kind: YouTubeFailureKind, httpCode: Int? = null): Int = when (kind) {
        YouTubeFailureKind.NETWORK -> R.string.yt_error_network
        YouTubeFailureKind.RATE_LIMITED -> R.string.yt_error_rate_limited
        YouTubeFailureKind.SERVER_ERROR -> R.string.yt_error_server
        YouTubeFailureKind.FORBIDDEN -> R.string.yt_error_forbidden
        YouTubeFailureKind.EXTRACTION -> R.string.yt_error_extraction
        YouTubeFailureKind.NO_STREAM -> R.string.yt_error_no_stream
        YouTubeFailureKind.UNSUPPORTED_FORMAT -> R.string.yt_error_unsupported_format
        YouTubeFailureKind.INVALID_URL -> R.string.yt_error_invalid_url
        YouTubeFailureKind.DISABLED -> R.string.yt_error_network_disabled
        YouTubeFailureKind.STORAGE -> R.string.yt_error_storage
        YouTubeFailureKind.UNKNOWN ->
            if (httpCode != null) R.string.yt_error_http else R.string.yt_error_download_failed
    }

    fun message(context: Context, failure: YouTubeFailure): String {
        val res = stringRes(failure.kind, failure.httpCode)
        val code = failure.httpCode
        return if (failure.kind == YouTubeFailureKind.UNKNOWN && code != null) {
            context.getString(res, code)
        } else {
            context.getString(res)
        }
    }
}
