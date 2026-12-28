/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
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
 * You should have received a copy of the GNU General Public License along with this program.
 * If not, see <https://www.gnu.org/licenses/>.
 */
package code.name.monkey.retromusic.service.scrobble

import android.content.ComponentName
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import code.name.monkey.retromusic.repository.ScrobbleDispatcher
import code.name.monkey.retromusic.repository.ScrobbleQueueItem
import code.name.monkey.retromusic.repository.ScrobbleQueueRepository
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * E1 — Scrobble de reproducciones de OTRAS apps (Spotify, YouTube Music, etc.).
 *
 * Cómo funciona:
 * 1. Es un `NotificationListenerService`: el usuario concede «Acceso a notificaciones» en
 *    Ajustes del sistema (requisito de Android para leer `MediaSessionManager.getActiveSessions`).
 * 2. Al conectarse, escucha `OnActiveSessionsChangedListener` y se engancha a las sesiones
 *    activas de paquetes permitidos (nunca la propia app ni los bloqueados).
 * 3. Acumula tiempo escuchado con reloj monotónico ([OtherAppTrackState]) y encola la pista en
 *    la cola persistente de scrobbling ([ScrobbleQueueRepository]) cuando aplica la regla de
 *    duración; el envío real a ListenBrainz/Last.fm lo hace [ScrobbleDispatcher].
 *
 * Privacidad: solo se lee título, artista, álbum y duración de la sesión; nunca se persiste
 * el paquete como identificador del usuario. Todo es opt-in (pref `scrobble_other_apps_enabled`)
 * y requiere al menos un destino configurado. El baúl no existe en otras apps.
 *
 * Nunca revisa contenido de notificaciones: `onNotificationPosted`/`onNotificationRemoved`
 * quedan sin sobrescribir.
 */
class OtherAppScrobbleService : NotificationListenerService(), KoinComponent {

    private val keys by inject<ScrobbleKeyProvider>()
    private val queue by inject<ScrobbleQueueRepository>()
    private val dispatcher by inject<ScrobbleDispatcher>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bindings = mutableMapOf<String, SessionBinding>()
    private var listening = false

    private val sessionListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            handleActiveSessions(controllers)
        }

    override fun onListenerConnected() {
        super.onListenerConnected()
        startListening()
    }

    override fun onListenerDisconnected() {
        stopListening()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        stopListening()
        scope.cancel()
        super.onDestroy()
    }

    private fun startListening() {
        if (listening) return
        val manager = getSystemService(MediaSessionManager::class.java) ?: return
        val component = ComponentName(this, OtherAppScrobbleService::class.java)
        try {
            manager.addOnActiveSessionsChangedListener(sessionListener, component)
            listening = true
            handleActiveSessions(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            listening = false
        } catch (_: Exception) {
            listening = false
        }
    }

    private fun stopListening() {
        val manager = getSystemService(MediaSessionManager::class.java)
        if (listening && manager != null) {
            runCatching { manager.removeOnActiveSessionsChangedListener(sessionListener) }
        }
        listening = false
        val now = SystemClock.elapsedRealtime()
        bindings.values.toList().forEach { finishBinding(it, now) }
        bindings.clear()
    }

    private fun handleActiveSessions(controllers: List<MediaController>?) {
        if (!listening) return
        val now = SystemClock.elapsedRealtime()
        val allowed = controllers.orEmpty().filter { controller ->
            OtherAppScrobblePolicy.isPackageAllowed(
                controller.packageName,
                packageName,
                keys.blockedOtherAppsPackages
            )
        }
        val tokens = allowed.map { it.sessionToken.toString() }.toSet()
        bindings.keys.filter { it !in tokens }.forEach { token ->
            bindings.remove(token)?.let { finishBinding(it, now) }
        }
        allowed.forEach { controller ->
            val token = controller.sessionToken.toString()
            if (!bindings.containsKey(token)) bindController(token, controller, now)
        }
    }

    private fun bindController(token: String, controller: MediaController, now: Long) {
        val tracker = OtherAppTrackState(controller.packageName)
        val callback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                if (!listening) return
                val playbackState = state?.state ?: return
                val time = SystemClock.elapsedRealtime()
                val playing = playbackState == PlaybackState.STATE_PLAYING
                val completed = playbackState == PlaybackState.STATE_STOPPED ||
                    playbackState == PlaybackState.STATE_ERROR ||
                    playbackState == PlaybackState.STATE_NONE
                tracker.updatePlaybackState(time, playing, completed)?.let(::consider)
                if (!completed) considerCurrent(tracker, time)
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                if (!listening) return
                val time = SystemClock.elapsedRealtime()
                val previous = tracker.updateMetadata(
                    now = time,
                    newTitle = metadata?.text(MediaMetadata.METADATA_KEY_TITLE)
                        ?: metadata?.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
                    newArtist = metadata?.text(MediaMetadata.METADATA_KEY_ARTIST)
                        ?: metadata?.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                    newAlbum = metadata?.text(MediaMetadata.METADATA_KEY_ALBUM),
                    newDurationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                )
                previous?.let(::consider)
            }

            override fun onSessionDestroyed() {
                bindings.remove(token)?.let { finishBinding(it, SystemClock.elapsedRealtime()) }
            }
        }
        controller.registerCallback(callback)
        bindings[token] = SessionBinding(controller, callback, tracker)

        // La sesión pudo haber empezado antes de que nos engancháramos: leer estado inicial.
        val metadata = runCatching { controller.metadata }.getOrNull()
        tracker.updateMetadata(
            now = now,
            newTitle = metadata?.text(MediaMetadata.METADATA_KEY_TITLE)
                ?: metadata?.text(MediaMetadata.METADATA_KEY_DISPLAY_TITLE),
            newArtist = metadata?.text(MediaMetadata.METADATA_KEY_ARTIST)
                ?: metadata?.text(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            newAlbum = metadata?.text(MediaMetadata.METADATA_KEY_ALBUM),
            newDurationMs = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        )
        val state = runCatching { controller.playbackState }.getOrNull()
        tracker.updatePlayback(now, state?.state == PlaybackState.STATE_PLAYING)
    }

    private fun finishBinding(binding: SessionBinding, now: Long) {
        runCatching { binding.controller.unregisterCallback(binding.callback) }
        binding.tracker.finish(now)?.let(::consider)
    }

    private fun considerCurrent(tracker: OtherAppTrackState, now: Long) {
        val item = tracker.current(now) ?: return
        if (item.enqueued) return
        if (!OtherAppScrobblePolicy.qualifies(item.playedMs, item.durationMs, skipped = false)) return
        tracker.markEnqueued()
        consider(item)
    }

    /** Encola la pista si el opt-in está activo, hay destino y el paquete está permitido. */
    private fun consider(item: OtherAppPlayback) {
        if (item.enqueued) return
        if (!keys.otherAppsScrobbleEnabled) return
        if (!keys.hasAnyDestination()) return
        if (!OtherAppScrobblePolicy.isPackageAllowed(
                item.packageName,
                packageName,
                keys.blockedOtherAppsPackages
            )
        ) return
        if (!OtherAppScrobblePolicy.qualifies(item.playedMs, item.durationMs, skipped = false)) return

        val songId = OtherAppScrobblePolicy.syntheticSongId(
            item.packageName,
            item.title,
            item.artist
        )
        val wallStartedAt = System.currentTimeMillis() - item.playedMs
        val id = ScrobbleQueueItem.idOf(songId, wallStartedAt)
        val queueItem = ScrobbleQueueItem(
            id = id,
            songId = songId,
            title = item.title,
            artist = item.artist,
            album = item.album,
            startedAt = wallStartedAt,
            msPlayed = item.playedMs,
            durationMs = item.durationMs,
            inVault = false,
            queuedAt = System.currentTimeMillis()
        )
        scope.launch {
            val enqueued = runCatching { queue.enqueue(queueItem) }.getOrDefault(false)
            if (enqueued) dispatcher.requestFlush()
        }
    }

    private fun MediaMetadata.text(key: String): String? =
        getString(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    private class SessionBinding(
        val controller: MediaController,
        val callback: MediaController.Callback,
        val tracker: OtherAppTrackState
    )
}
