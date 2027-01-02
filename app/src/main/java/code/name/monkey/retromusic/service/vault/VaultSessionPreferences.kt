/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.vault

import android.content.Context
import code.name.monkey.retromusic.util.VaultNotificationMode

data class VaultSessionOptions(
    val showInLibrary: Boolean = true,
    val showInNotifications: Boolean = true,
    val showTitle: Boolean = false,
    val showArtist: Boolean = false,
    val showAlbum: Boolean = false,
    val showArtwork: Boolean = false,
    val publicNotification: Boolean = false,
    val allowFavorites: Boolean = true
)

class VaultSessionPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "vault_session_options",
        Context.MODE_PRIVATE
    )
    private val applicationContext = context.applicationContext

    var options: VaultSessionOptions
        get() {
            if (!prefs.getBoolean(KEY_INITIALIZED, false)) {
                val legacyMode = VaultNotificationMode.from(
                    applicationContext.getSharedPreferences("retro_scrobble_keys", Context.MODE_PRIVATE)
                        .getString("vault_notification_mode", null)
                )
                return optionsForMode(legacyMode)
            }
            return VaultSessionOptions(
                showInLibrary = prefs.getBoolean(KEY_SHOW_IN_LIBRARY, true),
                showInNotifications = prefs.getBoolean(KEY_SHOW_IN_NOTIFICATIONS, true),
                showTitle = prefs.getBoolean(KEY_SHOW_TITLE, false),
                showArtist = prefs.getBoolean(KEY_SHOW_ARTIST, false),
                showAlbum = prefs.getBoolean(KEY_SHOW_ALBUM, false),
                showArtwork = prefs.getBoolean(KEY_SHOW_ARTWORK, false),
                publicNotification = prefs.getBoolean(KEY_PUBLIC_NOTIFICATION, false),
                allowFavorites = prefs.getBoolean(KEY_ALLOW_FAVORITES, true)
            )
        }
        set(value) {
            prefs.edit()
                .putBoolean(KEY_INITIALIZED, true)
                .putBoolean(KEY_SHOW_IN_LIBRARY, value.showInLibrary)
                .putBoolean(KEY_SHOW_IN_NOTIFICATIONS, value.showInNotifications)
                .putBoolean(KEY_SHOW_TITLE, value.showTitle)
                .putBoolean(KEY_SHOW_ARTIST, value.showArtist)
                .putBoolean(KEY_SHOW_ALBUM, value.showAlbum)
                .putBoolean(KEY_SHOW_ARTWORK, value.showArtwork)
                .putBoolean(KEY_PUBLIC_NOTIFICATION, value.publicNotification)
                .putBoolean(KEY_ALLOW_FAVORITES, value.allowFavorites)
                .apply()
        }

    fun resetNotificationOptions() {
        options = options.copy(
            showInNotifications = true,
            showTitle = false,
            showArtist = false,
            showAlbum = false,
            showArtwork = false,
            publicNotification = false
        )
    }

    companion object {
        fun optionsForMode(mode: VaultNotificationMode): VaultSessionOptions = when (mode) {
            VaultNotificationMode.DISCREET -> VaultSessionOptions()
            VaultNotificationMode.BALANCED -> VaultSessionOptions(
                showTitle = true,
                showArtist = true,
                showAlbum = true,
                publicNotification = true
            )
            VaultNotificationMode.COMPLETE -> VaultSessionOptions(
                showTitle = true,
                showArtist = true,
                showAlbum = true,
                showArtwork = true,
                publicNotification = true
            )
        }
        const val KEY_INITIALIZED = "initialized"
        const val KEY_SHOW_IN_LIBRARY = "show_in_library"
        const val KEY_SHOW_IN_NOTIFICATIONS = "show_in_notifications"
        const val KEY_SHOW_TITLE = "show_title"
        const val KEY_SHOW_ARTIST = "show_artist"
        const val KEY_SHOW_ALBUM = "show_album"
        const val KEY_SHOW_ARTWORK = "show_artwork"
        const val KEY_PUBLIC_NOTIFICATION = "public_notification"
        const val KEY_ALLOW_FAVORITES = "allow_favorites"
    }
}
