/*
 * Copyright (c) 2019 Hemanth Savarala.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it under
 * the terms of the GNU General Public License as published by
 *  the Free Software Foundation either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 */

package code.name.monkey.retromusic.service.notification

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.support.v4.media.session.MediaSessionCompat
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.palette.graphics.Palette
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.MainActivity
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_QUIT
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_REWIND
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_SKIP
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_TOGGLE_PAUSE
import code.name.monkey.retromusic.service.MusicService.Companion.TOGGLE_FAVORITE
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
import code.name.monkey.retromusic.util.VaultNotificationMode
import code.name.monkey.retromusic.util.PreferenceUtil
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

class PlayingNotification(
    val context: MusicService,
    private val mediaSessionToken: MediaSessionCompat.Token,
    private val scrobbleKeys: ScrobbleKeyProvider,
) : NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID) {

    private var currentTarget: CustomTarget<Bitmap>? = null
    private var isVaultTrack = false
    private var isFavorite = false

    /** G2: vistas propias de la notificación (colapsada y expandida). */
    private val collapsedViews = RemoteViews(context.packageName, R.layout.layout_notification_collapsed)
    private val expandedViews = RemoteViews(context.packageName, R.layout.layout_notification_expanded)
    private var defaultArtBitmap: Bitmap? = null

    init {
        val action = Intent(context, MainActivity::class.java)
        action.putExtra(MainActivity.EXPAND_PANEL, PreferenceUtil.isExpandPanel)
        action.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        val clickIntent =
            PendingIntent.getActivity(
                context,
                0,
                action,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        val serviceName = ComponentName(context, MusicService::class.java)
        val intent = Intent(ACTION_QUIT)
        intent.component = serviceName
        val deleteIntent = PendingIntent.getService(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or (PendingIntent.FLAG_IMMUTABLE)
        )
        val toggleFavorite = buildFavoriteAction(false)
        val playPauseAction = buildPlayAction(true)
        val previousAction = NotificationCompat.Action(
            R.drawable.ic_skip_previous,
            context.getString(R.string.action_previous),
            retrievePlaybackAction(ACTION_REWIND)
        )
        val nextAction = NotificationCompat.Action(
            R.drawable.ic_skip_next,
            context.getString(R.string.action_next),
            retrievePlaybackAction(ACTION_SKIP)
        )
        val dismissAction = NotificationCompat.Action(
            R.drawable.ic_close,
            context.getString(R.string.action_cancel),
            retrievePlaybackAction(ACTION_QUIT)
        )
        setSmallIcon(R.drawable.ic_notification)
        setContentIntent(clickIntent)
        setDeleteIntent(deleteIntent)
        setShowWhen(false)
        addAction(toggleFavorite)
        addAction(previousAction)
        addAction(playPauseAction)
        addAction(nextAction)
        if (VersionUtils.hasS()) {
            addAction(dismissAction)
        }
        setupCustomViews(clickIntent)

        setStyle(
            MediaStyle()
                .setMediaSession(mediaSessionToken)
                .setShowActionsInCompactView(1, 2, 3)
        )
        setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
    }

    /**
     * G2 — cablea las vistas custom (`layout_notification_collapsed/expanded.xml`) con las
     * mismas acciones que la notificación estándar. Los layouts v31 (Android 12+) son más
     * chicos y no tienen icono/appName; los base sí se completan en versiones previas.
     */
    private fun setupCustomViews(clickIntent: PendingIntent) {
        val previousIntent = retrievePlaybackAction(ACTION_REWIND)
        val playPauseIntent = retrievePlaybackAction(ACTION_TOGGLE_PAUSE)
        val nextIntent = retrievePlaybackAction(ACTION_SKIP)
        for (views in listOf(collapsedViews, expandedViews)) {
            views.setOnClickPendingIntent(R.id.content, clickIntent)
            views.setOnClickPendingIntent(R.id.image, clickIntent)
            views.setOnClickPendingIntent(R.id.action_prev, previousIntent)
            views.setOnClickPendingIntent(R.id.action_play_pause, playPauseIntent)
            views.setOnClickPendingIntent(R.id.action_next, nextIntent)
            views.setImageViewResource(R.id.action_prev, R.drawable.ic_skip_previous)
            views.setImageViewResource(R.id.action_play_pause, R.drawable.ic_pause)
            views.setImageViewResource(R.id.action_next, R.drawable.ic_skip_next)
            if (!VersionUtils.hasS()) {
                views.setImageViewResource(R.id.smallIcon, R.drawable.ic_notification)
                views.setTextViewText(R.id.appName, context.getString(R.string.app_name))
            }
        }
        expandedViews.setOnClickPendingIntent(
            R.id.action_quit,
            retrievePlaybackAction(ACTION_QUIT)
        )
        expandedViews.setImageViewResource(R.id.action_quit, R.drawable.ic_close)
        setCustomContentView(collapsedViews)
        setCustomBigContentView(expandedViews)
    }

    /** Escribe título/artista en la notificación del sistema y en las vistas custom. */
    private fun setNotificationText(
        title: CharSequence?,
        text: CharSequence?,
        album: CharSequence? = null
    ) {
        setContentTitle(title)
        setContentText(text)
        setSubText(album)
        val safeTitle = title ?: ""
        val safeText = text ?: ""
        for (views in listOf(collapsedViews, expandedViews)) {
            views.setTextViewText(R.id.title, safeTitle)
            views.setTextViewText(R.id.subtitle, safeText)
        }
    }

    fun updateMetadata(song: Song, onUpdate: () -> Unit) {
        if (song == Song.emptySong) return
        isVaultTrack = song.isVaultContent()
        clearAlbumAccent()

        if (isVaultTrack) {
            applyVaultMetadata(song, onUpdate)
            return
        }

        // Canción de la biblioteca pública: metadatos reales y carátula completa.
        setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        setPublicVersion(null)
        setNotificationText(song.title, song.artistName, song.albumName)
        loadAlbumArt(song, onUpdate)
    }

    /**
     * Aplica la metadatos de una pista del baúl según [VaultNotificationMode]:
     * - DISCREET: texto genérico, visibilidad privada, sin carátula (no se filtra nada del baúl).
     * - BALANCED: metadatos reales en el panel, carátula por defecto (no la del contenido del baúl).
     * - COMPLETE: metadatos reales + carátula cargada con Glide, como cualquier canción pública.
     */
    private fun applyVaultMetadata(song: Song, onUpdate: () -> Unit) {
        when (scrobbleKeys.vaultNotificationMode) {
            VaultNotificationMode.DISCREET -> {
                // J7 — Baúl privado: nunca se expone título, artista, álbum ni carátula del baúl.
                setNotificationText(
                    context.getString(R.string.vault_notification_title),
                    context.getString(R.string.vault_notification_text)
                )
                setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                setPublicVersion(createVaultPublicVersion())
                currentTarget?.let { Glide.with(context).clear(it) }
                currentTarget = null
                setAlbumArtImage(null)
                onUpdate()
            }
            VaultNotificationMode.BALANCED -> {
                // Metadatos reales en el panel, pero sin revelar la carátula del contenido del baúl.
                setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                setPublicVersion(null)
                setStyle(
                    MediaStyle()
                        .setMediaSession(mediaSessionToken)
                        .setShowActionsInCompactView(1, 2, 3)
                )
                setNotificationText(song.title, song.artistName, song.albumName)
                currentTarget?.let { Glide.with(context).clear(it) }
                currentTarget = null
                setAlbumArtImage(null)
                onUpdate()
            }
            VaultNotificationMode.COMPLETE -> {
                // Completo: metadatos reales y carátula completa, como cualquier canción pública.
                setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                setPublicVersion(null)
                setNotificationText(song.title, song.artistName, song.albumName)
                loadAlbumArt(song, onUpdate)
            }
        }
    }

    /**
     * Carga y muestra la carátula del álbum. En estilo compacto no se carga Glide.
     * Compartido por canciones públicas y por tracks del baúl en modo COMPLETE.
     */
    private fun loadAlbumArt(song: Song, onUpdate: () -> Unit) {
        if (PreferenceUtil.notificationCompactStyle) {
            // Estilo compacto (opt-in): sin carátula grande y sin carga Glide.
            setAlbumArtImage(null)
            onUpdate()
        } else {
            setAlbumArtImage(null)
            onUpdate()

            val bigNotificationImageSize = context.resources
                .getDimensionPixelSize(R.dimen.notification_big_image_size)
            currentTarget?.let { Glide.with(context).clear(it) }
            currentTarget = Glide.with(context)
                .asBitmap()
                .songCoverOptions(song)
                .load(RetroGlideExtension.getSongModel(song))
                //.checkIgnoreMediaStore()
                .centerCrop()
                .into(object : CustomTarget<Bitmap>(
                    bigNotificationImageSize,
                    bigNotificationImageSize
                ) {
                    override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                        setAlbumArtImage(resource)
                        applyAlbumAccent(resource)
                        onUpdate()
                    }

                    override fun onLoadFailed(errorDrawable: Drawable?) {
                        super.onLoadFailed(errorDrawable)
                        setAlbumArtImage(null)
                        onUpdate()
                    }

                    override fun onLoadCleared(placeholder: Drawable?) {
                        setAlbumArtImage(null)
                        onUpdate()
                    }
                })
        }
    }

    private fun clearAlbumAccent() {
        setColor(NotificationCompat.COLOR_DEFAULT)
        setColorized(false)
    }

    /**
     * Opt-in (Ajustes > Personalización > Notificaciones): tiñe la notificación con el color
     * dominante de la portada. Si la paleta falla o está apagado, quedan los colores del tema.
     */
    private fun applyAlbumAccent(bitmap: Bitmap) {
        if (!PreferenceUtil.notificationAccentFromAlbum) return
        try {
            val palette = Palette.from(bitmap).generate()
            val color = palette.vibrantSwatch?.rgb ?: palette.dominantSwatch?.rgb ?: return
            setColor(color)
            setColorized(true)
        } catch (_: Exception) {
            clearAlbumAccent()
        }
    }

    private fun setAlbumArtImage(image: Bitmap?) {
        if (PreferenceUtil.notificationCompactStyle) {
            // Estilo compacto: sin carátula ni en la notificación del sistema ni en la custom.
            // Cast explícito: setLargeIcon(null) es ambiguo entre Bitmap? e Icon?.
            setLargeIcon(null as Bitmap?)
            for (views in listOf(collapsedViews, expandedViews)) {
                views.setViewVisibility(R.id.image, View.GONE)
            }
            return
        }
        val bitmap = image ?: defaultAlbumArt()
        setLargeIcon(bitmap)
        for (views in listOf(collapsedViews, expandedViews)) {
            views.setViewVisibility(R.id.image, View.VISIBLE)
            if (bitmap != null) {
                views.setImageViewBitmap(R.id.largeIcon, bitmap)
            }
        }
    }

    private fun defaultAlbumArt(): Bitmap? {
        defaultArtBitmap?.let { return it }
        val decoded = BitmapFactory.decodeResource(
            context.resources,
            R.drawable.default_audio_art
        )
        defaultArtBitmap = decoded
        return decoded
    }

    private fun buildPlayAction(isPlaying: Boolean): NotificationCompat.Action {
        val playButtonResId =
            if (isPlaying) R.drawable.ic_pause_white_48dp else R.drawable.ic_play_arrow_white_48dp
        return NotificationCompat.Action.Builder(
            playButtonResId,
            context.getString(R.string.action_play_pause),
            retrievePlaybackAction(ACTION_TOGGLE_PAUSE)
        ).build()
    }

    private fun buildFavoriteAction(isFavorite: Boolean): NotificationCompat.Action {
        val favoriteResId =
            if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
        return NotificationCompat.Action.Builder(
            favoriteResId,
            context.getString(R.string.action_toggle_favorite),
            retrievePlaybackAction(TOGGLE_FAVORITE)
        ).build()
    }

    @SuppressLint("RestrictedApi")
    fun setPlaying(isPlaying: Boolean) {
        mActions[2] = buildPlayAction(isPlaying)
        val iconRes = if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow
        collapsedViews.setImageViewResource(R.id.action_play_pause, iconRes)
        expandedViews.setImageViewResource(R.id.action_play_pause, iconRes)
    }

    @SuppressLint("RestrictedApi")
    fun updateFavorite(isFavorite: Boolean) {
        this.isFavorite = isFavorite
        mActions[0] = buildFavoriteAction(isFavorite)
        // Solo el modo DISCREET reconstruye una versión pública genérica; BALANCED/COMPLETE
        // mantienen metadatos reales y no necesitan versión pública alternativa.
        if (isVaultTrack && scrobbleKeys.vaultNotificationMode == VaultNotificationMode.DISCREET) {
            setPublicVersion(createVaultPublicVersion())
        }
    }

    private fun createVaultPublicVersion() =
        NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.vault_notification_title))
            .setContentText(context.getString(R.string.vault_notification_text))
            .setContentIntent(
                PendingIntent.getActivity(
                    context,
                    0,
                    Intent(context, MainActivity::class.java).apply {
                        putExtra(MainActivity.EXPAND_PANEL, PreferenceUtil.isExpandPanel)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            )
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setLargeIcon(
                if (PreferenceUtil.notificationCompactStyle) null else BitmapFactory.decodeResource(
                    context.resources,
                    R.drawable.default_audio_art
                )
            )
            .addAction(buildFavoriteAction(isFavorite))
            .build()

    fun clear(context: Context) {
        Glide.with(context).clear(currentTarget)
    }

    private fun retrievePlaybackAction(action: String): PendingIntent {
        val serviceName = ComponentName(context, MusicService::class.java)
        val intent = Intent(action)
        intent.component = serviceName
        return PendingIntent.getService(
            context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        internal const val NOTIFICATION_CHANNEL_ID = "playing_notification"
        const val NOTIFICATION_ID = 2


        @RequiresApi(26)
        fun createNotificationChannel(
            context: Context,
            notificationManager: NotificationManager
        ) {
            var notificationChannel: NotificationChannel? = notificationManager
                .getNotificationChannel(NOTIFICATION_CHANNEL_ID)
            if (notificationChannel == null) {
                notificationChannel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    context.getString(R.string.playing_notification_name),
                    NotificationManager.IMPORTANCE_LOW
                )
                notificationChannel.description =
                    context.getString(R.string.playing_notification_description)
                notificationChannel.enableLights(false)
                notificationChannel.enableVibration(false)
                notificationChannel.setShowBadge(false)

                notificationManager.createNotificationChannel(notificationChannel)
            }
        }

        fun from(
            context: MusicService,
            notificationManager: NotificationManager,
            mediaSession: MediaSessionCompat,
            scrobbleKeys: ScrobbleKeyProvider,
        ): PlayingNotification {
            if (VersionUtils.hasOreo()) {
                createNotificationChannel(context, notificationManager)
            }
            return PlayingNotification(context, mediaSession.sessionToken, scrobbleKeys)
        }
    }
}