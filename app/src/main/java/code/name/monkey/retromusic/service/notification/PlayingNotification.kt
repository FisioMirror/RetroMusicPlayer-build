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
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.Drawable
import android.support.v4.media.session.MediaSessionCompat
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.graphics.ColorUtils
import androidx.media.app.NotificationCompat.MediaStyle
import androidx.palette.graphics.Palette
import code.name.monkey.appthemehelper.ThemeStore
import code.name.monkey.appthemehelper.util.VersionUtils
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.MainActivity
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.playerlook.NotificationLookStyle
import code.name.monkey.retromusic.playerlook.NotificationTone
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.playerlook.notification.LookSessionActions
import code.name.monkey.retromusic.service.MusicService
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_QUIT
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_REWIND
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_SKIP
import code.name.monkey.retromusic.service.MusicService.Companion.ACTION_TOGGLE_PAUSE
import code.name.monkey.retromusic.service.MusicService.Companion.TOGGLE_FAVORITE
import code.name.monkey.retromusic.service.vault.VaultSessionPreferences
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.ScrobbleKeyProvider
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
    private val vaultPreferences = VaultSessionPreferences(context)
    private var isVaultTrack = false
    private var isFavorite = false

    /** Estudio de apariencia: estilo y tono elegidos (se leen al crear; el servicio reconstruye al cambiar). */
    private val look = PlayerLookPrefs.notificationStyle(context)
    private val tone = PlayerLookPrefs.notificationTone(context)

    /** G2: vistas propias de la notificación (colapsada y expandida). */
    private val collapsedViews = RemoteViews(
        context.packageName,
        when (look) {
            NotificationLookStyle.COVER -> R.layout.layout_notification_look_cover_collapsed
            NotificationLookStyle.MINIMAL -> R.layout.layout_notification_look_minimal
            else -> R.layout.layout_notification_collapsed
        }
    )
    private val expandedViews = RemoteViews(
        context.packageName,
        when (look) {
            NotificationLookStyle.COVER -> R.layout.layout_notification_look_cover_expanded
            NotificationLookStyle.MINIMAL -> R.layout.layout_notification_look_minimal
            else -> R.layout.layout_notification_expanded
        }
    )

    /** Estado de favorito conocido (lo usa el botón extra «Favorito» de la sesión). */
    val favoriteState: Boolean get() = isFavorite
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
        if (look.usesCustomViews) setupCustomViews(clickIntent)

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
        if (look.usesLookLayouts) setupLookViews()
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
        isVaultTrack = song.isVaultContent(context)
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
     * Aplica los metadatos de una pista del baúl según las opciones de la sesión.
     * El texto y la carátula reales sólo se escriben cuando el usuario los habilitó.
     */
    private fun applyVaultMetadata(song: Song, onUpdate: () -> Unit) {
        val options = vaultPreferences.options
        val genericTitle = context.getString(R.string.vault_notification_title)
        val genericText = context.getString(R.string.vault_notification_text)
        val title = if (options.showInNotifications && options.showTitle) song.title else genericTitle
        val artist = when {
            !options.showInNotifications -> genericText
            options.showArtist -> song.artistName
            else -> genericText
        }
        val album = if (options.showInNotifications && options.showAlbum) song.albumName else null
        setNotificationText(title, artist, album)
        setVisibility(
            if (options.publicNotification) NotificationCompat.VISIBILITY_PUBLIC
            else NotificationCompat.VISIBILITY_PRIVATE
        )
        if (options.publicNotification && options.showInNotifications &&
            (options.showTitle || options.showArtist || options.showAlbum)
        ) {
            setPublicVersion(null)
        } else {
            setPublicVersion(createVaultPublicVersion())
        }
        currentTarget?.let { Glide.with(context).clear(it) }
        currentTarget = null
        if (options.showInNotifications && options.showArtwork) {
            loadAlbumArt(song, onUpdate)
        } else {
            setAlbumArtImage(if (PreferenceUtil.notificationCompactStyle) null else defaultAlbumArt())
            onUpdate()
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
                .load(RetroGlideExtension.getSongModel(song, context))
                //.checkIgnoreMediaStore()
                .centerCrop()
                .into(object : CustomTarget<Bitmap>(
                    bigNotificationImageSize,
                    bigNotificationImageSize
                ) {
                    override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                        setAlbumArtImage(resource)
                        applyAlbumAccent(resource)
                        applyLookTone(resource)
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
            views.setViewVisibility(
                R.id.image,
                if (look == NotificationLookStyle.MINIMAL) View.GONE else View.VISIBLE
            )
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

    /** Extras de los layouts propios: favorito, cierre en la colapsada mínima, cabecera y tono inicial. */
    private fun setupLookViews() {
        val favoriteIntent = retrievePlaybackAction(TOGGLE_FAVORITE)
        val quitIntent = retrievePlaybackAction(ACTION_QUIT)
        for (views in listOf(collapsedViews, expandedViews)) {
            if (VersionUtils.hasS()) views.setViewVisibility(R.id.app, View.GONE)
            if (look == NotificationLookStyle.MINIMAL) {
                views.setOnClickPendingIntent(R.id.action_quit, quitIntent)
                views.setImageViewResource(R.id.action_quit, R.drawable.ic_close)
            }
        }
        if (look == NotificationLookStyle.COVER) {
            expandedViews.setOnClickPendingIntent(R.id.look_favorite, favoriteIntent)
            expandedViews.setImageViewResource(R.id.look_favorite, R.drawable.ic_favorite_border)
        }
        applyLookTone(null)
    }

    /**
     * Tono de las notificaciones propias. Colores planos: «Tema» = superficie del sistema
     * teñida con el acento de Retro; «Portada» = color dominante ajustado para contraste;
     * «Neutro» = fondo del sistema. Texto e iconos eligen blanco o casi negro por contraste.
     */
    private fun applyLookTone(cover: Bitmap?) {
        if (!look.usesLookLayouts) return
        val night = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val base = if (night) 0xFF1C1D20.toInt() else 0xFFF4F4F6.toInt()
        val accent = ThemeStore.accentColor(context)
        val bg: Int? = when (tone) {
            NotificationTone.NEUTRAL -> null
            NotificationTone.THEME -> ColorUtils.blendARGB(base, accent, if (night) 0.16f else 0.10f)
            NotificationTone.COVER -> {
                val swatch = cover?.let {
                    runCatching {
                        val p = Palette.from(it).generate()
                        (if (night) p.darkMutedSwatch ?: p.dominantSwatch else p.lightMutedSwatch ?: p.dominantSwatch)?.rgb
                    }.getOrNull()
                }
                swatch?.let { ColorUtils.blendARGB(it, base, 0.18f) }
                    ?: ColorUtils.blendARGB(base, accent, if (night) 0.16f else 0.10f)
            }
        }
        val reference = bg ?: base
        val fg = if (ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), reference or 0xFF000000.toInt()) >= 4.5) {
            0xFFFFFFFF.toInt()
        } else 0xFF16171A.toInt()
        val fgSecondary = ColorUtils.setAlphaComponent(fg, 0xB3)
        for (views in listOf(collapsedViews, expandedViews)) {
            if (bg != null) views.setInt(R.id.look_root, "setBackgroundColor", bg)
            if (bg != null || !night) {
                views.setTextColor(R.id.title, fg)
                views.setTextColor(R.id.subtitle, fgSecondary)
                views.setTextColor(R.id.appName, fgSecondary)
                for (id in LOOK_ICON_IDS) views.setInt(id, "setColorFilter", fg)
            }
        }
        if (look == NotificationLookStyle.COVER && bg != null) {
            expandedViews.setInt(R.id.look_favorite, "setColorFilter", fg)
        }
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
        val changed = this.isFavorite != isFavorite
        this.isFavorite = isFavorite
        mActions[0] = buildFavoriteAction(isFavorite)
        if (look == NotificationLookStyle.COVER) {
            expandedViews.setImageViewResource(
                R.id.look_favorite,
                if (isFavorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
            )
        }
        // El botón extra «Favorito» de la sesión (Android 13+) refleja el estado nuevo.
        if (changed && LookSessionActions.usesFavorite(context)) context.updateMediaSessionPlaybackState()
        val options = vaultPreferences.options
        if (isVaultTrack && (!options.publicNotification || !options.showInNotifications)) {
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

        private val LOOK_ICON_IDS = intArrayOf(
            R.id.action_prev, R.id.action_play_pause, R.id.action_next, R.id.action_quit, R.id.smallIcon
        )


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