package code.name.monkey.retromusic.activities

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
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
import code.name.monkey.retromusic.extensions.UiTones
import code.name.monkey.retromusic.extensions.applyAccentSwitch
import code.name.monkey.retromusic.extensions.applyAccentTint
import code.name.monkey.retromusic.extensions.applyDjOutlined
import code.name.monkey.retromusic.extensions.applyDjTonal
import code.name.monkey.retromusic.extensions.applyFieldStyle
import code.name.monkey.retromusic.extensions.applyHeroSurface
import code.name.monkey.retromusic.extensions.applyIconBadge
import code.name.monkey.retromusic.extensions.applyInsetPanel
import code.name.monkey.retromusic.extensions.applySectionCard
import code.name.monkey.retromusic.extensions.applyStatusChip
import code.name.monkey.retromusic.extensions.dpToPx
import code.name.monkey.retromusic.extensions.hapticTick
import code.name.monkey.retromusic.extensions.installPressSpring
import code.name.monkey.retromusic.extensions.staggerIn
import code.name.monkey.retromusic.extensions.uiPalette
import code.name.monkey.retromusic.helper.MusicPlayerRemote
import code.name.monkey.retromusic.service.audio.DynamicsSettings
import code.name.monkey.retromusic.service.audio.EqPresets
import code.name.monkey.retromusic.service.audio.InternalAudioEffectsController
import code.name.monkey.retromusic.service.audio.VisualizerColor
import code.name.monkey.retromusic.service.audio.VisualizerStyle
import code.name.monkey.retromusic.service.vault.isVaultContent
import code.name.monkey.retromusic.util.NavigationUtil
import code.name.monkey.retromusic.views.WaveformVisualizerView
import com.google.android.material.R as MaterialR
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
    private var bandsAnimated = false
    private var dynamicsAnimated = false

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
        setupUiPolish()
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

    /** Pase UI/UX 2: superficies tonales, insignias, campos y feedback táctil. */
    private fun setupUiPolish() {
        val p = uiPalette()
        binding.audioHero.applyHeroSurface(28, strong = false)
        binding.tvHeroOverline.setTextColor(p.accent)
        binding.icHero.imageTintList = ColorStateList.valueOf(p.accent)
        binding.visualizerFrame.applyInsetPanel(18)
        listOf(binding.eqCard, binding.dynamicsCard, binding.visualizerCard).forEach {
            it.applySectionCard(24)
        }
        listOf(binding.icEq, binding.icDynamics, binding.icVisualizer).forEach {
            it.applyIconBadge(0.16f, 12)
        }
        binding.spinnerPresets.applyFieldStyle()
        binding.spinnerVisualizerColor.applyFieldStyle()
        binding.visualizerIntensity.applyAccentTint()
        listOf(binding.switchEq, binding.switchDynamics, binding.switchVisualizer).forEach {
            it.applyAccentSwitch()
        }
        listOf(binding.radioWaveform, binding.radioFft).forEach {
            it.buttonTintList = ColorStateList.valueOf(p.accent)
        }
        binding.btnResetEq.applyDjOutlined()
        binding.btnResetDynamics.applyDjOutlined()
        binding.btnSystemEqualizer.applyDjTonal(0.14f)
        listOf(binding.btnResetEq, binding.btnResetDynamics, binding.btnSystemEqualizer).forEach {
            it.installPressSpring()
        }
        listOf(
            binding.audioHero,
            binding.eqCard,
            binding.dynamicsCard,
            binding.visualizerCard,
            binding.btnSystemEqualizer
        ).staggerIn(stepMs = 60L, fromDp = 16f, startDelay = 30L)
    }

    private fun setupPresets() {
        val adapter = ArrayAdapter(
            this,
            R.layout.item_ui2_spinner_selected,
            EqPresets.presets.map { preset -> getString(presetName(preset.id)) }
        )
        adapter.setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
        binding.spinnerPresets.adapter = adapter
    }

    private fun setupVisualizerColors() {
        val adapter = ArrayAdapter(
            this,
            R.layout.item_ui2_spinner_selected,
            VisualizerColor.entries.map { color -> getString(colorName(color)) }
        )
        adapter.setDropDownViewResource(R.layout.item_ui2_spinner_dropdown)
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
            it.hapticTick()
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
            it.hapticTick()
            controller.reset()
            refreshPresets()
            refreshBands()
        }
        binding.btnSystemEqualizer.setOnClickListener {
            it.hapticTick()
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
        val p = uiPalette()
        val rows = mutableListOf<View>()
        bandLevels.take(controller.bandCount).forEachIndexed { index, level ->
            val label = styledLabel(
                getString(R.string.internal_audio_band_label, index + 1),
                MaterialR.style.TextAppearance_Material3_BodyMedium,
                p.textPrimary
            )
            val value = styledLabel(
                getString(R.string.internal_audio_band_value, level),
                MaterialR.style.TextAppearance_Material3_LabelLarge,
                p.accent,
                bold = true
            )
            val seekBar = SeekBar(this).apply {
                max = steps
                contentDescription = label.text
                minimumHeight = dpToPx(48)
                progress = ((level - range.start) * 10f).roundToInt().coerceIn(0, steps)
                applyAccentTint(p.accent)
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
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dpToPx(6), 0, 0)
                addView(sliderHeader(label, value))
                addView(
                    seekBar,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                )
            }
            rows += row
            binding.bandsContainer.addView(
                row,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        if (!bandsAnimated) {
            bandsAnimated = true
            rows.staggerIn(stepMs = 35L, fromDp = 8f, startDelay = 120L)
        }
    }

    private fun refreshDynamics() {
        dynamicsValues = controller.dynamicsSettings
        updatingUi = true
        binding.switchDynamics.isChecked = dynamicsValues.enabled
        updatingUi = false
        binding.dynamicsContainer.removeAllViews()
        val rows = mutableListOf<View>()
        rows += addDynamicsSlider(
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
        rows += addDynamicsSlider(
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
        rows += addDynamicsSlider(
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
        rows += addDynamicsSlider(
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
        rows += addDynamicsSlider(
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
        if (!dynamicsAnimated) {
            dynamicsAnimated = true
            rows.staggerIn(stepMs = 35L, fromDp = 8f, startDelay = 160L)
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
    ): View {
        val steps = ((maximum - minimum) / step).roundToInt().coerceAtLeast(1)
        val p = uiPalette()
        val labelView = styledLabel(
            label,
            MaterialR.style.TextAppearance_Material3_BodyMedium,
            p.textPrimary
        )
        val valueView = styledLabel(
            format(value),
            MaterialR.style.TextAppearance_Material3_LabelLarge,
            p.accent,
            bold = true
        )
        val seekBar = SeekBar(this).apply {
            max = steps
            contentDescription = label
            minimumHeight = dpToPx(48)
            progress = ((value - minimum) / step).roundToInt().coerceIn(0, steps)
            applyAccentTint(p.accent)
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
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpToPx(6), 0, 0)
            addView(sliderHeader(labelView, valueView))
            addView(
                seekBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        binding.dynamicsContainer.addView(
            row,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        return row
    }

    private fun styledLabel(
        text: String,
        appearance: Int,
        color: Int,
        bold: Boolean = false
    ): TextView = TextView(this).apply {
        this.text = text
        setTextAppearance(appearance)
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        maxLines = 1
        ellipsize = android.text.TextUtils.TruncateAt.END
    }

    private fun sliderHeader(label: TextView, value: TextView): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(
                label,
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            )
            addView(
                value,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginStart = dpToPx(12) }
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
            R.string.internal_audio_visualizer_intensity
        ) + " · " + getString(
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
        val p = uiPalette()
        val (message, color) = when {
            vaultActive -> R.string.internal_audio_status_vault to UiTones.WARN
            effectsError || !audioSessionReady ->
                R.string.internal_audio_status_unavailable to UiTones.ERROR
            !controller.dynamicsSupported -> R.string.internal_audio_dynamics_unsupported to UiTones.INFO
            dynamicsUnavailable -> R.string.internal_audio_dynamics_unavailable to UiTones.INFO
            !controller.visualizerEnabled -> R.string.internal_audio_status_visualizer_off to p.textSecondary
            else -> R.string.internal_audio_status_visualizer_on to UiTones.OK
        }
        binding.tvAudioStatus.setText(message)
        binding.tvAudioStatus.applyStatusChip(color)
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
