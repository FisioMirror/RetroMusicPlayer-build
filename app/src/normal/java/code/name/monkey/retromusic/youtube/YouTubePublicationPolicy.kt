/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.youtube

/** Decide si una descarga terminada quedó realmente guardada en un destino accesible. */
object YouTubePublicationPolicy {
    private const val ANDROID_Q = 29

    data class Outcome(
        val completed: Boolean,
        val savedToLibrary: Boolean
    )

    fun keepOriginal(sdkInt: Int, hasCustomFolder: Boolean): Boolean =
        hasCustomFolder || sdkInt < ANDROID_Q

    fun evaluate(sdkInt: Int, hasCustomFolder: Boolean, indexed: Boolean): Outcome {
        val keepOriginal = keepOriginal(sdkInt, hasCustomFolder)
        if (!keepOriginal && !indexed) return Outcome(completed = false, savedToLibrary = false)
        return Outcome(
            completed = true,
            savedToLibrary = indexed && !keepOriginal
        )
    }
}
