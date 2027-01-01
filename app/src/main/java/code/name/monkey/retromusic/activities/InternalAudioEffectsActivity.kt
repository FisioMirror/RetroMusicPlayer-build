package code.name.monkey.retromusic.activities

import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.activities.base.AbsMusicServiceActivity
import code.name.monkey.retromusic.databinding.ActivityInternalAudioBinding
import code.name.monkey.retromusic.extensions.DjPalette
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.service.audio.DynamicsSettings
import code.name.monkey.retromusic.service.audio.EqPresets
import code.name.monkey.retromusic.service.audio.InternalAudioEffectsController
import code.name.monkey.retromusic.service.audio.VisualizerColor
import code.name.monkey.retromusic.service.audio.VisualizerStyle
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
    private var dynamicsUnavailable = false
    private var vaultActive = false
    private var bandLevels = listOf<Float>()
    private var dynamicsValues = DynamicsSettings()
    private var visualizerStyle = VisualizerStyle()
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
        controller.onDynamicsUnavailable = {
            runOnUiThread {
                dynamicsUnavailable = true
                updateStatus()
            }
        }
        setupPresets()
        setupVisualizerColors()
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

    private fun setupVisualizerColors() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            VisualizerColor.entries.map { color -> getString(colorName(color)) }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        binding.spinnerVisualizerColor.adapter = adapter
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
        binding.switchDynamics.setOnCheckedChangeListener { _, checked ->
            if (updatingUi) return@setOnCheckedChangeListener
            dynamicsValues = dynamicsValues.copy(enabled = checked)
            controller.setDynamicsSettings(dynamicsValues)
        }
        binding.btnResetDynamics.setOnClickListener {
            controller.resetDynamics()
            refreshDynamics()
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
        binding.spinnerVisualizerColor.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (updatingUi) return
                updateVisualizerStyle(visualizerStyle.copy(color = VisualizerColor.entries[position]))
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.visualizerIntensity.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (!fromUser) return
                updateVisualizerStyle(visualizerStyle.copy(intensity = (progress + 10) / 100f))
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
        })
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
        dynamicsUnavailable = false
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
        refreshDynamics()
        refreshVisualizerStyle()
        updatingUi = true
        binding.switchEq.isChecked = controller.eqEnabled
        binding.switchDynamics.isChecked = dynamicsValues.enabled && controller.dynamicsSupported
        binding.switchDynamics.isEnabled = controller.dynamicsSupported
        binding.dynamicsContainer.visibility = if (controller.dynamicsSupported) View.VISIBLE else View.GONE
        binding.btnResetDynamics.isEnabled = controller.dynamicsSupported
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
                contentDescription = label.text
                minimumHeight = (48 * resources.displayMetrics.density).toInt()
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

    private fun refreshDynamics() {
        dynamicsValues = controller.dynamicsSettings
        updatingUi = true
        binding.switchDynamics.isChecked = dynamicsValues.enabled
        updatingUi = false
        binding.dynamicsContainer.removeAllViews()
        addDynamicsSlider(
            label = getString(R.string.internal_audio_dynamics_threshold),
            value = dynamicsValues.thresholdDb,
            minimum = -60f,
            maximum = 0f,
            step = 1f,
            format = { getString(R.string.internal_audio_value_db, it) }
        ) { value ->
            dynamicsValues = dynamicsValues.copy(thresholdDb = value)
            controller.setDynamicsSettings(dynamicsValues)
        }
        addDynamicsSlider(
            label = getString(R.string.internal_audio_dynamics_ratio),
            value = dynamicsValues.ratio,
            minimum = 1f,
            maximum = 20f,
            step = 0.5f,
            format = { getString(R.string.internal_audio_value_ratio, it) }
        ) { value ->
            dynamicsValues = dynamicsValues.copy(ratio = value)
            controller.setDynamicsSettings(dynamicsValues)
        }
        addDynamicsSlider(
            label = getString(R.string.internal_audio_dynamics_attack),
            value = dynamicsValues.attackMs,
            minimum = 0.1f,
            maximum = 100f,
            step = 1f,
            format = { getString(R.string.internal_audio_value_ms, it) }
        ) { value ->
            dynamicsValues = dynamicsValues.copy(attackMs = value)
            controller.setDynamicsSettings(dynamicsValues)
        }
        addDynamicsSlider(
            label = getString(R.string.internal_audio_dynamics_release),
            value = dynamicsValues.releaseMs,
            minimum = 10f,
            maximum = 1000f,
            step = 10f,
            format = { getString(R.string.internal_audio_value_ms, it) }
        ) { value ->
            dynamicsValues = dynamicsValues.copy(releaseMs = value)
            controller.setDynamicsSettings(dynamicsValues)
        }
        addDynamicsSlider(
            label = getString(R.string.internal_audio_dynamics_makeup),
            value = dynamicsValues.makeupGainDb,
            minimum = -12f,
            maximum = 12f,
            step = 1f,
            format = { getString(R.string.internal_audio_value_db, it) }
        ) { value ->
            dynamicsValues = dynamicsValues.copy(makeupGainDb = value)
            controller.setDynamicsSettings(dynamicsValues)
        }
    }

    private fun addDynamicsSlider(
        label: String,
        value: Float,
        minimum: Float,
        maximum: Float,
        step: Float,
        format: (Float) -> String,
        onChange: (Float) -> Unit
    ) {
        val steps = ((maximum - minimum) / step).roundToInt().coerceAtLeast(1)
        val labelView = TextView(this).apply { text = label }
        val valueView = TextView(this).apply { text = format(value) }
        val seekBar = SeekBar(this).apply {
            max = steps
            contentDescription = label
            minimumHeight = (48 * resources.displayMetrics.density).toInt()
            progress = ((value - minimum) / step).roundToInt().coerceIn(0, steps)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val next = minimum + progress * step
                    valueView.text = format(next)
                    onChange(next)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        binding.dynamicsContainer.addView(
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(labelView)
                addView(valueView)
                addView(seekBar)
            }
        )
    }

    private fun refreshVisualizerStyle() {
        visualizerStyle = controller.visualizerStyle
        updatingUi = true
        val colorIndex = VisualizerColor.entries.indexOf(visualizerStyle.color).coerceAtLeast(0)
        binding.spinnerVisualizerColor.setSelection(colorIndex, false)
        binding.visualizerIntensity.progress = (visualizerStyle.intensity * 100f - 10f).roundToInt().coerceIn(0, 90)
        updatingUi = false
        updateVisualizerStyle(visualizerStyle, persist = false)
    }

    private fun updateVisualizerStyle(style: VisualizerStyle, persist: Boolean = true) {
        visualizerStyle = style.coerced()
        if (persist) controller.setVisualizerStyle(visualizerStyle)
        binding.tvVisualizerIntensity.text = getString(
            R.string.internal_audio_value_percent,
            (visualizerStyle.intensity * 100f).roundToInt()
        )
        binding.visualizerView.accentColor = colorFor(visualizerStyle.color)
        binding.visualizerView.intensity = visualizerStyle.intensity
    }

    private fun colorFor(color: VisualizerColor): Int = when (color) {
        VisualizerColor.ACCENT -> DjPalette.accent(this)
        VisualizerColor.CYAN -> Color.CYAN
        VisualizerColor.MAGENTA -> Color.MAGENTA
        VisualizerColor.AMBER -> Color.rgb(255, 193, 7)
    }

    private fun colorName(color: VisualizerColor): Int = when (color) {
        VisualizerColor.ACCENT -> R.string.visualizer_color_accent
        VisualizerColor.CYAN -> R.string.visualizer_color_cyan
        VisualizerColor.MAGENTA -> R.string.visualizer_color_magenta
        VisualizerColor.AMBER -> R.string.visualizer_color_amber
    }

    private fun updateStatus() {
        val message = when {
            vaultActive -> R.string.internal_audio_status_vault
            effectsError || !audioSessionReady -> R.string.internal_audio_status_unavailable
            !controller.dynamicsSupported -> R.string.internal_audio_dynamics_unsupported
            dynamicsUnavailable -> R.string.internal_audio_dynamics_unavailable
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
