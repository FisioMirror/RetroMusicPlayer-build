package code.name.monkey.retromusic.activities

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsMusicServiceActivity
import code.name.monkey.retromusic.databinding.ActivityInternalAudioBinding
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.service.audio.EqPresets
import code.name.monkey.retromusic.service.audio.InternalAudioEffectsController
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.NavigationUtil
import code.name.monkey.retromusic.views.WaveformVisualizerView
import kotlin.math.roundToInt

class InternalAudioEffectsActivity : AbsMusicServiceActivity() {
    private lateinit var binding: ActivityInternalAudioBinding
    private lateinit var controller: InternalAudioEffectsController
    private var updatingUi = false
    private var audioSessionReady = false
    private var effectsError = false
    private var vaultActive = false
    private var bandLevels = listOf<Float>()
    private var visualizerMode = WaveformVisualizerView.Mode.WAVEFORM

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityInternalAudioBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        controller = InternalAudioEffectsController(this)
        controller.onWaveform = { frames ->
            runOnUiThread {
                if (!isDestroyed && visualizerMode == WaveformVisualizerView.Mode.WAVEFORM) {
                    binding.visualizerView.showWaveform(frames)
                }
            }
        }
        controller.onFft = { frames ->
            runOnUiThread {
                if (!isDestroyed && visualizerMode == WaveformVisualizerView.Mode.FFT) {
                    binding.visualizerView.showFft(frames)
                }
            }
        }
        controller.onUnavailable = {
            runOnUiThread {
                effectsError = true
                updateStatus()
            }
        }
        setupPresets()
        setupListeners()
        refreshUi()
        if (MusicPlayerRemote.isServiceConnected) startEffects()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        startEffects()
    }

    override fun onServiceDisconnected() {
        super.onServiceDisconnected()
        audioSessionReady = false
        controller.release()
        refreshUi()
    }

    override fun onPlayingMetaChanged() {
        super.onPlayingMetaChanged()
        val active = MusicPlayerRemote.currentSong.isVaultContent(this)
        if (active != vaultActive) {
            vaultActive = active
            controller.updateVaultActive(active)
            refreshUi()
        }
    }

    override fun onDestroy() {
        controller.release()
        super.onDestroy()
    }

    private fun setupPresets() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            EqPresets.presets.map { preset -> getString(presetName(preset.id)) }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerPresets.adapter = adapter
    }

    private fun setupListeners() {
        binding.switchEq.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            controller.setEqEnabled(checked)
        }
        binding.spinnerPresets.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (updatingUi) return
                controller.setPreset(EqPresets.presets[position].id)
                refreshBands()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.switchVisualizer.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            controller.setVisualizerEnabled(checked)
            if (!checked) binding.visualizerView.clearFrames()
            updateStatus()
        }
        binding.visualizerModeGroup.setOnCheckedChangeListener { _, checkedId ->
            visualizerMode = if (checkedId == R.id.radioFft) {
                WaveformVisualizerView.Mode.FFT
            } else {
                WaveformVisualizerView.Mode.WAVEFORM
            }
            binding.visualizerView.setMode(visualizerMode)
            binding.visualizerView.clearFrames()
        }
        binding.btnResetEq.setOnClickListener {
            controller.reset()
            refreshPresets()
            refreshBands()
        }
        binding.btnSystemEqualizer.setOnClickListener {
            NavigationUtil.openSystemEqualizer(this)
        }
    }

    private fun startEffects() {
        val sessionId = MusicPlayerRemote.audioSessionId
        vaultActive = MusicPlayerRemote.currentSong.isVaultContent(this)
        audioSessionReady = sessionId > 0
        effectsError = false
        if (!audioSessionReady) {
            refreshUi()
            return
        }
        controller.start(sessionId, vaultActive)
        refreshUi()
    }

    private fun refreshUi() {
        refreshPresets()
        refreshBands()
        updatingUi = true
        binding.switchEq.isChecked = controller.eqEnabled
        binding.switchVisualizer.isChecked = controller.visualizerEnabled
        binding.switchVisualizer.isEnabled = !vaultActive
        updatingUi = false
        updateStatus()
    }

    private fun refreshPresets() {
        updatingUi = true
        val index = EqPresets.presets.indexOfFirst { it.id == controller.presetId }.coerceAtLeast(0)
        binding.spinnerPresets.setSelection(index, false)
        updatingUi = false
    }

    private fun refreshBands() {
        bandLevels = controller.bandLevelsDb
        binding.bandsContainer.removeAllViews()
        val range = controller.bandRangeDb
        val steps = ((range.endInclusive - range.start) * 10f).roundToInt().coerceAtLeast(1)
        bandLevels.take(controller.bandCount).forEachIndexed { index, level ->
            val label = TextView(this).apply {
                text = getString(R.string.internal_audio_band_label, index + 1)
            }
            val value = TextView(this).apply {
                text = getString(R.string.internal_audio_band_value, level)
            }
            val seekBar = SeekBar(this).apply {
                max = steps
                progress = ((level - range.start) * 10f).roundToInt().coerceIn(0, steps)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val nextLevel = range.start + progress / 10f
                        val updated = bandLevels.toMutableList()
                        while (updated.size <= index) updated += 0f
                        updated[index] = nextLevel
                        bandLevels = updated
                        value.text = getString(R.string.internal_audio_band_value, nextLevel)
                        controller.setBandLevels(bandLevels)
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
                })
            }
            binding.bandsContainer.addView(
                LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label)
                    addView(value)
                    addView(seekBar)
                }
            )
        }
    }

    private fun updateStatus() {
        val message = when {
            vaultActive -> R.string.internal_audio_status_vault
            effectsError || !audioSessionReady -> R.string.internal_audio_status_unavailable
            !controller.visualizerEnabled -> R.string.internal_audio_status_visualizer_off
            else -> R.string.internal_audio_status_visualizer_on
        }
        binding.tvAudioStatus.setText(message)
    }

    private fun presetName(id: String): Int = when (id) {
        "rock" -> R.string.eq_preset_rock
        "pop" -> R.string.eq_preset_pop
        "jazz" -> R.string.eq_preset_jazz
        "hip_hop" -> R.string.eq_preset_hip_hop
        "heavy_metal" -> R.string.eq_preset_heavy_metal
        "dance" -> R.string.eq_preset_dance
        "folk" -> R.string.eq_preset_folk
        else -> R.string.eq_preset_flat
    }
}
