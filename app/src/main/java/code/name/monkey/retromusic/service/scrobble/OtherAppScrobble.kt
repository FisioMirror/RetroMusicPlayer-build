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

import android.content.Context
import android.provider.Settings
import java.security.MessageDigest

/**
 * E1 — Reproducción capturada de otra app mediante `MediaSessionManager`.
 *
 * [startedAt] y el acumulado de [playedMs] usan reloj monotónico (`elapsedRealtime`), no
 * tiempo de pared: el timestamp de pared se calcula al encolar ([queuedAt] / hora actual).
 */
data class OtherAppPlayback(
    val packageName: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val startedAt: Long,
    val playedMs: Long,
    val enqueued: Boolean = false
)

/**
 * E1 — Reglas puras para el scrobble de otras apps (MediaSessionManager).
 *
 * - Opt-in explícito del usuario (`otherAppsScrobbleEnabled`) y al menos un destino
 *   (ListenBrainz / Last.fm) configurado.
 * - Se excluye la propia app y los paquetes bloqueados por el usuario.
 * - Se aplica la misma regla de duración que el scrobble local (`ScrobbleRepository`):
 *   mínimo 30 s salvo pista muy corta escuchada a medias; los saltos exigen mitad o 4 min.
 * - El baúl es propio de esta app: nunca se toca desde acá.
 */
object OtherAppScrobblePolicy {
    const val SKIP_MIN_MS = 30_000L
    const val MAX_CREDIT_MS = 4L * 60 * 1000

    fun isPackageAllowed(
        packageName: String,
        ownPackage: String,
        blockedPackages: Set<String>
    ): Boolean {
        if (packageName.isBlank()) return false
        if (packageName == ownPackage) return false
        if (packageName in blockedPackages) return false
        return true
    }

    /**
     * true si [playedMs] califica con la misma regla laxa que [code.name.monkey.retromusic.repository.ScrobbleRepository]:
     * con duración conocida se exige ≥30 s o al menos la mitad; si se saltó, mitad o 4 min.
     */
    fun qualifies(playedMs: Long, durationMs: Long, skipped: Boolean): Boolean {
        if (playedMs <= 0L) return false
        val belowHalf = if (durationMs > 0L) playedMs < durationMs / 2 else true
        if (playedMs < SKIP_MIN_MS && belowHalf) return false
        if (skipped) {
            val threshold = if (durationMs > 0L) minOf(durationMs / 2, MAX_CREDIT_MS) else MAX_CREDIT_MS
            if (playedMs < threshold) return false
        }
        return true
    }

    /**
     * songId sintético negativo y determinista para una pista de otra app: no colisiona con
     * los IDs de MediaStore (positivos) ni se mezcla con pistas locales del historial.
     */
    fun syntheticSongId(packageName: String, title: String, artist: String): Long {
        val raw = "other|$packageName|${title.trim().lowercase()}|${artist.trim().lowercase()}"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        var value = 0L
        for (i in 0 until 8) {
            value = (value shl 8) or (digest[i].toLong() and 0xFFL)
        }
        return if (value == Long.MIN_VALUE) -1L else -(kotlin.math.abs(value)) - 1L
    }

    /**
     * true si el usuario concedió «Acceso a notificaciones» a esta app. Es lo que habilita
     * a un `NotificationListenerService` a consultar `MediaSessionManager.getActiveSessions`.
     */
    fun isNotificationListenerEnabled(context: Context): Boolean {
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: return false
        val full = "${context.packageName}/${OtherAppScrobbleService::class.java.name}"
        val short = "${context.packageName}/.${OtherAppScrobbleService::class.java.name.substringAfterLast('.')}"
        return enabled.split(':').any { it == full || it == short }
    }
}

/**
 * E1 — Estado de una pista de otra app: acumula tiempo real escuchado con reloj monotónico.
 * Clase pura (sin APIs Android): se testea en JVM.
 */
class OtherAppTrackState(val packageName: String) {

    private var title: String = ""
    private var artist: String = ""
    private var album: String = ""
    private var durationMs: Long = 0L
    private var startedAt: Long = 0L
    private var playedMs: Long = 0L
    private var playingSince: Long? = null
    private var enqueued: Boolean = false

    val hasTrack: Boolean
        get() = title.isNotEmpty() && artist.isNotEmpty()

    fun updatePlayback(now: Long, isPlaying: Boolean) {
        if (isPlaying) {
            if (playingSince == null) playingSince = now
        } else {
            playingSince?.let { started ->
                playedMs += (now - started).coerceAtLeast(0L)
            }
            playingSince = null
        }
    }

    /**
     * Actualiza la metadata recibida. Si cambia la identidad título+artista, finaliza la pista
     * anterior (la devuelve para evaluar) y arranca la nueva con el reloj en [now].
     */
    fun updateMetadata(
        now: Long,
        newTitle: String?,
        newArtist: String?,
        newAlbum: String?,
        newDurationMs: Long
    ): OtherAppPlayback? {
        val t = newTitle?.trim().orEmpty()
        val a = newArtist?.trim().orEmpty()
        val wasPlaying = playingSince != null
        val completeMetadata = t.isNotEmpty() && a.isNotEmpty()
        val previous = if (completeMetadata && hasTrack && (t != title || a != artist)) {
            finish(now)
        } else {
            null
        }
        if (!completeMetadata) return previous
        if (t != title || a != artist) {
            title = t
            artist = a
            album = newAlbum?.trim().orEmpty()
            durationMs = newDurationMs.coerceAtLeast(0L)
            startedAt = now
            playedMs = 0L
            playingSince = if (wasPlaying) now else null
            enqueued = false
        } else {
            if (durationMs <= 0L && newDurationMs > 0L) durationMs = newDurationMs
            if (album.isEmpty() && !newAlbum.isNullOrBlank()) album = newAlbum.trim()
        }
        return previous
    }

    /**
     * Aplica un cambio de estado: acumula/para el reloj y, si [completed] es true
     * (STOPPED/ERROR/NONE), finaliza la pista y la devuelve.
     */
    fun updatePlaybackState(
        now: Long,
        isPlaying: Boolean,
        completed: Boolean
    ): OtherAppPlayback? {
        updatePlayback(now, isPlaying)
        return if (completed) finish(now) else null
    }

    fun current(now: Long): OtherAppPlayback? {
        if (!hasTrack) return null
        val total = playedMs + (playingSince?.let { (now - it).coerceAtLeast(0L) } ?: 0L)
        return OtherAppPlayback(
            packageName = packageName,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            startedAt = startedAt,
            playedMs = total,
            enqueued = enqueued
        )
    }

    fun markEnqueued() {
        enqueued = true
    }

    /** Finaliza la pista actual (si hay), limpia el estado y devuelve la foto final. */
    fun finish(now: Long): OtherAppPlayback? {
        if (!hasTrack) {
            reset()
            return null
        }
        val item = current(now)
        reset()
        return item
    }

    fun reset() {
        title = ""
        artist = ""
        album = ""
        durationMs = 0L
        startedAt = 0L
        playedMs = 0L
        playingSince = null
        enqueued = false
    }
}
