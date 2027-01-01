/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.themes

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.TextView
import androidx.core.view.isVisible
import code.name.monkey.appthemehelper.util.TintHelper
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.FragmentLookPlaybackControlsBinding
import code.name.monkey.retromusic.extensions.applyColor
import code.name.monkey.retromusic.extensions.getSongInfo
import code.name.monkey.retromusic.extensions.hide
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.extensions.show
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.fragments.base.AbsPlayerControlsFragment
import code.name.monkey.retromusic.fragments.base.goToAlbum
import code.name.monkey.retromusic.fragments.base.goToArtist
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.playerlook.visualizer.PlayerVisualizerView
import code.name.monkey.retromusic.util.ArtistSeparator
import code.name.monkey.retromusic.util.PreferenceUtil
import code.name.monkey.retromusic.util.color.MediaNotificationProcessor
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider

/**
 * Controles de los temas propios (Estudio, Vinilo, Casete). Jerarquía tipo Apple Music /
 * Tidal: título y artista alineados a la izquierda, progreso a todo el ancho con tiempos
 * tabulares debajo y un botón de reproducción circular con el acento de Retro.
 * Micro-interacciones: resorte al presionar, transición de icono play/pausa y pulso breve.
 */
class LookPlaybackControlsFragment :
    AbsPlayerControlsFragment(R.layout.fragment_look_playback_controls) {

    private var _binding: FragmentLookPlaybackControlsBinding? = null
    private val binding get() = _binding!!
    private var lastPlaying: Boolean? = null

    override val progressSlider: Slider get() = binding.progressSlider
    override val shuffleButton: ImageButton get() = binding.shuffleButton
    override val repeatButton: ImageButton get() = binding.repeatButton
    override val nextButton: ImageButton get() = binding.nextButton
    override val previousButton: ImageButton get() = binding.previousButton
    override val songTotalTime: TextView get() = binding.songTotalTime
    override val songCurrentProgress: TextView get() = binding.songCurrentProgress

    /** Franja del visualizador (sólo el tema Estudio la muestra). */
    val visualizer: PlayerVisualizerView? get() = _binding?.lookVisualizer

    fun setVisualizerStripVisible(visible: Boolean) {
        _binding?.lookVisualizer?.isVisible = visible
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentLookPlaybackControlsBinding.bind(view)
        binding.playPauseButton.setOnClickListener {
            if (MusicPlayerRemote.isPlaying) MusicPlayerRemote.pauseSong()
            else MusicPlayerRemote.resumePlaying()
        }
        pressSpring(binding.playPauseButton, binding.playPauseCard)
        pressSpring(binding.nextButton, binding.nextButton)
        pressSpring(binding.previousButton, binding.previousButton)
        binding.title.isSelected = true
        binding.text.isSelected = true
        binding.title.setOnClickListener { goToAlbum(requireActivity()) }
        binding.text.setOnClickListener { handleArtistClick() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun pressSpring(touchTarget: View, scaled: View) {
        touchTarget.setOnTouchListener { _, event ->
            if (!requireContext().motionEnabled()) return@setOnTouchListener false
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN ->
                    scaled.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    scaled.animate().scaleX(1f).scaleY(1f).setDuration(320)
                        .setInterpolator(OvershootInterpolator(2.4f)).start()
            }
            false
        }
    }

    private fun handleArtistClick() {
        val names = ArtistSeparator.split(MusicPlayerRemote.currentSong.artistName)
        if (names.size > 1) {
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.go_to_artist)
                .setItems(names.toTypedArray()) { _, which -> goToArtist(requireActivity(), names[which]) }
                .show()
        } else if (names.isNotEmpty()) {
            goToArtist(requireActivity(), names[0])
        }
    }

    override fun setColor(color: MediaNotificationProcessor) {
        val p = requireContext().uiPalette()
        lastPlaybackControlsColor = p.textPrimary
        lastDisabledPlaybackControlsColor = p.textSecondary.let {
            androidx.core.graphics.ColorUtils.setAlphaComponent(it, 0x66)
        }
        binding.playPauseCard.setCardBackgroundColor(p.accent)
        TintHelper.setTintAuto(binding.playPauseButton, p.onAccent, false)
        binding.progressSlider.applyColor(p.accent)
        volumeFragment?.setTintable(p.accent)
        updateRepeatState()
        updateShuffleState()
        updatePrevNextColor()
        updatePlayPauseDrawableState(animate = false)
    }

    private fun updateSong() {
        val song = MusicPlayerRemote.currentSong
        binding.title.text = song.title
        binding.text.text = ArtistSeparator.split(song.artistName).joinToString(", ")
        if (PreferenceUtil.isSongInfo) {
            binding.songInfo.text = getSongInfo(song)
            binding.songInfo.show()
        } else {
            binding.songInfo.hide()
        }
    }

    private fun updatePlayPauseDrawableState(animate: Boolean = true) {
        val playing = MusicPlayerRemote.isPlaying
        val changed = lastPlaying != null && lastPlaying != playing
        lastPlaying = playing
        val res = if (playing) R.drawable.ic_pause_outline_small else R.drawable.ic_play_arrow_outline_small
        val button = binding.playPauseButton
        if (animate && changed && requireContext().motionEnabled()) {
            button.animate().cancel()
            button.animate().scaleX(0.6f).scaleY(0.6f).alpha(0f).setDuration(90).withEndAction {
                button.setImageResource(res)
                button.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260)
                    .setInterpolator(OvershootInterpolator(2f)).start()
            }.start()
            // Pulso del botón al empezar a sonar.
            if (playing) {
                ValueAnimator.ofFloat(1f, 1.08f, 1f).apply {
                    duration = 420
                    addUpdateListener {
                        val v = it.animatedValue as Float
                        binding.playPauseCard.scaleX = v
                        binding.playPauseCard.scaleY = v
                    }
                }.start()
            }
        } else {
            button.setImageResource(res)
        }
        button.contentDescription = getString(if (playing) R.string.look_pause else R.string.action_play)
    }

    override fun onServiceConnected() {
        updatePlayPauseDrawableState(animate = false)
        updateRepeatState()
        updateShuffleState()
        updateSong()
    }

    override fun onPlayingMetaChanged() = updateSong()
    override fun onPlayStateChanged() = updatePlayPauseDrawableState()
    override fun onRepeatModeChanged() = updateRepeatState()
    override fun onShuffleModeChanged() = updateShuffleState()

    public override fun show() {}
    public override fun hide() {}

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}
