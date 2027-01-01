/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.themes

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.view.View
import androidx.annotation.LayoutRes
import androidx.appcompat.widget.Toolbar
import code.name.monkey.appthemehelper.util.ATHUtil
import code.name.monkey.appthemehelper.util.ToolbarContentTintHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.extensions.blendToward
import code.name.monkey.retromusic.extensions.drawAboveSystemBars
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.fragments.base.AbsPlayerFragment
import code.name.monkey.retromusic.glide.RetroGlideExtension
import code.name.monkey.retromusic.glide.RetroGlideExtension.songCoverOptions
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.model.Song
import code.name.monkey.retromusic.playerlook.visualizer.PlayerLookIntegratedVisualizer
import code.name.monkey.retromusic.util.color.MediaNotificationProcessor
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition

/**
 * Base de los temas propios del «Estudio de apariencia». Comparte barra superior, controles,
 * color tonal del fondo (superficie de Retro teñida levemente con la portada, plano) y, para
 * los temas sin `PlayerAlbumCoverFragment` (Vinilo, Casete), la carga de portada y paleta.
 * Todo parte de `uiPalette()`, así responde a tema claro/oscuro/negro y al acento de Retro.
 */
abstract class AbsLookPlayerFragment(@LayoutRes layout: Int) :
    AbsPlayerFragment(layout), PlayerLookIntegratedVisualizer {

    protected lateinit var controlsFragment: LookPlaybackControlsFragment
    private var lastColor = 0
    private var bgAnimator: ValueAnimator? = null
    private var coverTarget: CustomTarget<Bitmap>? = null
    private var loadedSongId = Long.MIN_VALUE
    private var toolbarView: Toolbar? = null

    override val paletteColor: Int get() = lastColor

    /** `true` si el tema carga la portada por su cuenta (no usa PlayerAlbumCoverFragment). */
    protected open val loadsOwnCover: Boolean = false

    protected open fun onCoverBitmap(bitmap: Bitmap?) {}

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        toolbarView = view.findViewById(R.id.playerToolbar)
        super.onViewCreated(view, savedInstanceState)
        controlsFragment = childFragmentManager
            .findFragmentById(R.id.playbackControlsFragment) as LookPlaybackControlsFragment
        setUpToolbar()
        toolbarView?.drawAboveSystemBars()
    }

    private fun setUpToolbar() {
        val toolbar = toolbarView ?: return
        toolbar.inflateMenu(R.menu.menu_player)
        toolbar.setNavigationOnClickListener { requireActivity().onBackPressedDispatcher.onBackPressed() }
        toolbar.setOnMenuItemClickListener(this)
        ToolbarContentTintHelper.colorizeToolbar(toolbar, toolbarIconColor(), requireActivity())
    }

    override fun playerToolbar(): Toolbar? = toolbarView

    override fun toolbarIconColor(): Int =
        ATHUtil.resolveColor(requireContext(), androidx.appcompat.R.attr.colorControlNormal)

    override fun onShow() = controlsFragment.show()
    override fun onHide() = controlsFragment.hide()

    override fun onColorChanged(color: MediaNotificationProcessor) {
        if (!isAdded || view == null) return
        controlsFragment.setColor(color)
        lastColor = color.backgroundColor
        libraryViewModel.updateColor(color.backgroundColor)
        toolbarView?.let { ToolbarContentTintHelper.colorizeToolbar(it, toolbarIconColor(), requireActivity()) }
        tintBackground(color.backgroundColor)
        onCoverColor(color.backgroundColor)
    }

    protected open fun onCoverColor(color: Int) {}

    /** Superficie con un tinte plano de la portada (sin degradado), transición suave. */
    private fun tintBackground(cover: Int) {
        val root = view ?: return
        val p = requireContext().uiPalette()
        val target = p.surface.blendToward(cover, if (p.isBlack) 0.06f else if (p.isDark) 0.14f else 0.09f)
        val from = (root.background as? ColorDrawable)?.color ?: p.surface
        bgAnimator?.cancel()
        if (!requireContext().motionEnabled()) {
            root.setBackgroundColor(target)
            return
        }
        bgAnimator = ValueAnimator.ofArgb(from, target).apply {
            duration = 600
            addUpdateListener { root.setBackgroundColor(it.animatedValue as Int) }
            start()
        }
    }

    override fun toggleFavorite(song: Song) {
        super.toggleFavorite(song)
        if (song.id == MusicPlayerRemote.currentSong.id) updateIsFavorite()
    }

    override fun onFavoriteToggled() = toggleFavorite(MusicPlayerRemote.currentSong)

    override fun onServiceConnected() {
        updateIsFavorite()
        if (loadsOwnCover) loadCover(force = true)
    }

    override fun onPlayingMetaChanged() {
        updateIsFavorite()
        if (loadsOwnCover) loadCover(force = false)
    }

    private fun loadCover(force: Boolean) {
        val song = MusicPlayerRemote.currentSong
        if (!force && song.id == loadedSongId) return
        loadedSongId = song.id
        val ctx = context ?: return
        coverTarget?.let { Glide.with(this).clear(it) }
        val target = object : CustomTarget<Bitmap>(COVER_SIZE, COVER_SIZE) {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (!isAdded) return
                onCoverBitmap(resource)
                MediaNotificationProcessor(requireContext()).getPaletteAsync({ proc ->
                    if (isAdded) onColorChanged(proc)
                }, resource)
            }

            override fun onLoadFailed(errorDrawable: Drawable?) {
                if (!isAdded) return
                onCoverBitmap(null)
                onColorChanged(MediaNotificationProcessor.errorColor(requireContext()))
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        }
        coverTarget = target
        Glide.with(this)
            .asBitmap()
            .songCoverOptions(song)
            .load(RetroGlideExtension.getSongModel(song, ctx))
            .into(target)
    }

    override fun onDestroyView() {
        bgAnimator?.cancel()
        coverTarget?.let { runCatching { Glide.with(this).clear(it) } }
        coverTarget = null
        toolbarView = null
        super.onDestroyView()
    }

    private companion object {
        const val COVER_SIZE = 720
    }
}
