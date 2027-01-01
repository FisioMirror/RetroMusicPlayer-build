/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.themes

import android.os.Bundle
import android.view.View
import android.animation.ValueAnimator
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.FragmentStudioPlayerBinding
import code.name.monkey.retromusic.extensions.Ui2Spring
import code.name.monkey.retromusic.extensions.motionEnabled
import code.name.monkey.retromusic.fragments.player.PlayerAlbumCoverFragment
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.playerlook.visualizer.PlayerVisualizerEngine
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerFrame
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerSignal

/**
 * Tema «Estudio»: portada amplia al estilo Apple Music, que se encoge con resorte al pausar
 * y respira levemente con los graves; franja de espectro entre la portada y los controles.
 */
class StudioPlayerFragment : AbsLookPlayerFragment(R.layout.fragment_studio_player),
    PlayerVisualizerEngine.Listener {

    private var _binding: FragmentStudioPlayerBinding? = null
    private val binding get() = _binding!!
    private var baseScale = 1f
    private var pulse = 0f
    private var scaleSpring: ValueAnimator? = null
    private var listening = false

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentStudioPlayerBinding.bind(view)
        (childFragmentManager.findFragmentById(R.id.playerAlbumCoverFragment) as PlayerAlbumCoverFragment)
            .setCallbacks(this)
        controlsFragment.setVisualizerStripVisible(true)
        controlsFragment.visualizer?.forceEnabled = true
        baseScale = if (MusicPlayerRemote.isPlaying) 1f else PAUSED_SCALE
        applyScale()
    }

    override fun onStart() {
        super.onStart()
        if (PlayerLookPrefs.studioBreathe(requireContext()) && requireContext().motionEnabled()) {
            PlayerVisualizerEngine.register(requireContext(), this)
            listening = true
        }
    }

    override fun onStop() {
        if (listening) PlayerVisualizerEngine.unregister(this)
        listening = false
        super.onStop()
    }

    override fun onFrame(frame: VisualizerFrame) {
        pulse = VisualizerSignal.follow(pulse, frame.bass, 0.5f, 0.12f)
        applyScale()
    }

    private fun applyScale() {
        val stage = _binding?.lookStage ?: return
        val s = baseScale * (1f + 0.022f * pulse)
        stage.scaleX = s
        stage.scaleY = s
    }

    override fun onPlayStateChanged() {
        super.onPlayStateChanged()
        val target = if (MusicPlayerRemote.isPlaying) 1f else PAUSED_SCALE
        if (!requireContext().motionEnabled()) {
            baseScale = target
            pulse = 0f
            applyScale()
            return
        }
        scaleSpring?.cancel()
        val spring = Ui2Spring.DEFAULT_SPATIAL
        scaleSpring = ValueAnimator.ofFloat(baseScale, target).apply {
            duration = spring.durationMs
            interpolator = spring.interpolator
            addUpdateListener {
                baseScale = it.animatedValue as Float
                applyScale()
            }
            start()
        }
    }

    override fun onDestroyView() {
        scaleSpring?.cancel()
        super.onDestroyView()
        _binding = null
    }

    private companion object {
        const val PAUSED_SCALE = 0.86f
    }
}
