/*
 * Copyright (c) 2027 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.playerlook.themes

import android.graphics.Bitmap
import android.os.Bundle
import android.view.View
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.FragmentVinylPlayerBinding
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.helper.MusicProgressViewUpdateHelper
import code.name.monkey.retromusic.playerlook.PlayerLookPrefs
import code.name.monkey.retromusic.playerlook.VisualizerColorSource
import code.name.monkey.retromusic.playerlook.views.VinylDeckView
import code.name.monkey.retromusic.playerlook.visualizer.PlayerVisualizerEngine
import code.name.monkey.retromusic.playerlook.visualizer.VisualizerFrame

/** Tema «Vinilo»: tocadiscos con brazo, giro con inercia, scratch para buscar y anillo de espectro. */
class VinylPlayerFragment : AbsLookPlayerFragment(R.layout.fragment_vinyl_player),
    PlayerVisualizerEngine.Listener, MusicProgressViewUpdateHelper.Callback, VinylDeckView.Callbacks {

    private var _binding: FragmentVinylPlayerBinding? = null
    private val binding get() = _binding!!
    private var progressHelper: MusicProgressViewUpdateHelper? = null

    override val loadsOwnCover: Boolean = true

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        _binding = FragmentVinylPlayerBinding.bind(view)
        binding.lookStage.callbacks = this
        binding.lookStage.accent = requireContext().uiPalette().accent
        binding.lookStage.secondsPerTurn = PlayerLookPrefs.vinylSpeed(requireContext()).secondsPerTurn
        binding.lookStage.scratchEnabled = PlayerLookPrefs.vinylScratch(requireContext())
        binding.lookStage.visualizerIntensity = PlayerLookPrefs.visualizerIntensity(requireContext()) / 100f
        controlsFragment.setVisualizerStripVisible(false)
        progressHelper = MusicProgressViewUpdateHelper(this, 250, 1000)
        updateDeckState()
    }

    override fun onResume() {
        super.onResume()
        // Ajustes del Estudio de apariencia que pudieron cambiar mientras tanto.
        binding.lookStage.secondsPerTurn = PlayerLookPrefs.vinylSpeed(requireContext()).secondsPerTurn
        binding.lookStage.scratchEnabled = PlayerLookPrefs.vinylScratch(requireContext())
        binding.lookStage.visualizerIntensity = PlayerLookPrefs.visualizerIntensity(requireContext()) / 100f
    }

    override fun onStart() {
        super.onStart()
        PlayerVisualizerEngine.register(requireContext(), this)
        progressHelper?.start()
    }

    override fun onStop() {
        PlayerVisualizerEngine.unregister(this)
        progressHelper?.stop()
        super.onStop()
    }

    override fun onFrame(frame: VisualizerFrame) {
        _binding?.lookStage?.submit(frame)
    }

    override fun onUpdateProgressViews(progress: Int, total: Int) {
        if (total > 0) _binding?.lookStage?.progress = progress.toFloat() / total
    }

    override fun onCoverBitmap(bitmap: Bitmap?) {
        _binding?.lookStage?.setCover(bitmap)
    }

    override fun onCoverColor(color: Int) {
        val p = requireContext().uiPalette()
        val useCover = PlayerLookPrefs.visualizerColor(requireContext()) == VisualizerColorSource.COVER
        _binding?.lookStage?.accent = if (useCover) color else p.accent
    }

    private fun updateDeckState() {
        _binding?.lookStage?.setPlaying(MusicPlayerRemote.isPlaying)
    }

    override fun onPlayStateChanged() {
        super.onPlayStateChanged()
        updateDeckState()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        updateDeckState()
    }

    // Gestos del deck.
    override fun onTogglePlay() {
        if (MusicPlayerRemote.isPlaying) MusicPlayerRemote.pauseSong() else MusicPlayerRemote.resumePlaying()
    }

    override fun onSeekBy(deltaMs: Long) {
        val duration = MusicPlayerRemote.songDurationMillis
        if (duration <= 0) return
        val target = (MusicPlayerRemote.songProgressMillis + deltaMs).coerceIn(0L, duration.toLong().coerceAtLeast(0L))
        MusicPlayerRemote.seekTo(target.toInt())
    }

    override fun onSkip(next: Boolean) {
        if (next) MusicPlayerRemote.playNextSong() else MusicPlayerRemote.back()
    }

    override fun onDestroyView() {
        progressHelper?.stop()
        progressHelper = null
        super.onDestroyView()
        _binding = null
    }
}
