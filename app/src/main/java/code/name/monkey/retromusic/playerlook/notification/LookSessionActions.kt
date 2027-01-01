/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.notification

import android.content.Context
import android.support.v4.media.session.PlaybackStateCompat
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.playerlook.NotificationSlotAction
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.service.MusicService

/**
 * Botones extra que la sesión multimedia publica. Android 13+ los dibuja en el reproductor
 * del sistema (panel de notificaciones y pantalla de bloqueo), así que es la vía que sí
 * personaliza la notificación en teléfonos modernos. Por defecto: repetir + aleatorio,
 * igual que el comportamiento original de Retro Music.
 */
object LookSessionActions {

    const val ACTION_REWIND_10 = "${MusicService.RETRO_MUSIC_PACKAGE_NAME}.look.rewind10"
    const val ACTION_FORWARD_10 = "${MusicService.RETRO_MUSIC_PACKAGE_NAME}.look.forward10"
    const val ACTION_CLOSE = "${MusicService.RETRO_MUSIC_PACKAGE_NAME}.look.close"

    data class State(
        val repeatMode: Int,
        val shuffleOn: Boolean,
        val favorite: Boolean
    )

    fun usesFavorite(context: Context): Boolean =
        PlayerLookPrefs.notificationSlot(context, 1) == NotificationSlotAction.FAVORITE ||
            PlayerLookPrefs.notificationSlot(context, 2) == NotificationSlotAction.FAVORITE

    fun addTo(context: Context, builder: PlaybackStateCompat.Builder, state: State) {
        val used = HashSet<NotificationSlotAction>()
        for (slot in 1..2) {
            val action = PlayerLookPrefs.notificationSlot(context, slot)
            if (action == NotificationSlotAction.NONE || !used.add(action)) continue
            build(context, action, state)?.let { builder.addCustomAction(it) }
        }
    }

    private fun build(
        context: Context,
        action: NotificationSlotAction,
        state: State
    ): PlaybackStateCompat.CustomAction? = when (action) {
        NotificationSlotAction.REPEAT -> {
            val icon = when (state.repeatMode) {
                MusicService.REPEAT_MODE_THIS -> R.drawable.ic_repeat_one
                MusicService.REPEAT_MODE_ALL -> R.drawable.ic_repeat_white_circle
                else -> R.drawable.ic_repeat
            }
            custom(MusicService.CYCLE_REPEAT, context.getString(R.string.action_cycle_repeat), icon)
        }
        NotificationSlotAction.SHUFFLE -> custom(
            MusicService.TOGGLE_SHUFFLE,
            context.getString(R.string.action_toggle_shuffle),
            if (state.shuffleOn) R.drawable.ic_shuffle_on_circled else R.drawable.ic_shuffle_off_circled
        )
        NotificationSlotAction.FAVORITE -> custom(
            MusicService.TOGGLE_FAVORITE,
            context.getString(R.string.action_toggle_favorite),
            if (state.favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        )
        NotificationSlotAction.REWIND_10 -> custom(
            ACTION_REWIND_10, context.getString(R.string.look_action_rewind_10), R.drawable.ic_look_replay_10
        )
        NotificationSlotAction.FORWARD_10 -> custom(
            ACTION_FORWARD_10, context.getString(R.string.look_action_forward_10), R.drawable.ic_look_forward_10
        )
        NotificationSlotAction.CLOSE -> custom(
            ACTION_CLOSE, context.getString(R.string.action_cancel), R.drawable.ic_close
        )
        NotificationSlotAction.NONE -> null
    }

    private fun custom(action: String, name: String, icon: Int) =
        PlaybackStateCompat.CustomAction.Builder(action, name, icon).build()

    /** Maneja las acciones nuevas; devuelve `true` si la consumió. */
    fun handle(service: MusicService, action: String): Boolean {
        when (action) {
            ACTION_REWIND_10 -> service.seek((service.songProgressMillis - 10_000).coerceAtLeast(0))
            ACTION_FORWARD_10 -> {
                val duration = service.songDurationMillis
                val target = service.songProgressMillis + 10_000
                if (duration > 0 && target < duration) service.seek(target) else service.playNextSong(true)
            }
            ACTION_CLOSE -> service.quit()
            else -> return false
        }
        return true
    }
}
