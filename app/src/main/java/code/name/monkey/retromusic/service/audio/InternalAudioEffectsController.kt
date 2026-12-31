package code.name.monkey.retromusic.service.audio

import android.content.Context
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.media.audiofx.Visualizer

class InternalAudioEffectsPrefs(context: Context) {
    private val preferences = context.getSharedPreferences("internal_audio_effects", Context.MODE_PRIVATE)

    var eqEnabled: Boolean
        get() = preferences.getBoolean("eq_enabled", false)
        set(value) = preferences.edit().putBoolean("eq_enabled", value).apply()

    var presetId: String
        get() = preferences.getString("eq_preset", EqPresets.presets.first().id) ?: EqPresets.presets.first().id
        set(value) = preferences.edit().putString("eq_preset", value).apply()

    val hasStoredBandLevels: Boolean get() = preferences.contains("eq_bands")

    var bandLevelsDb: List<Float>
        get() = preferences.getString("eq_bands", "")?.split(',')
            ?.mapNotNull { it.toFloatOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: EqPresets.levelsForBands(EqPresets.byId(presetId), 5)
        set(value) = preferences.edit().putString("eq_bands", value.joinToString(",")).apply()

    var visualizerEnabled: Boolean
        get() = preferences.getBoolean("visualizer_enabled", false)
        set(value) = preferences.edit().putBoolean("visualizer_enabled", value).apply()
}

class InternalAudioEffectsController(context: Context) {
    private val prefs = InternalAudioEffectsPrefs(context)
    private var equalizer: Equalizer? = null
    private var visualizer: Visualizer? = null
    private var sessionId = AudioEffect.ERROR_BAD_VALUE
    private var vaultActive = false

    var onWaveform: ((FloatArray) -> Unit)? = null
    var onFft: ((FloatArray) -> Unit)? = null
    var onUnavailable: (() -> Unit)? = null

    val eqEnabled: Boolean get() = prefs.eqEnabled
    val visualizerEnabled: Boolean get() = prefs.visualizerEnabled
    val presetId: String get() = prefs.presetId
    val bandCount: Int get() = equalizer?.numberOfBands?.toInt() ?: 5
    val bandRangeDb: ClosedFloatingPointRange<Float>
        get() {
            val range = equalizer?.bandLevelRange
            val minimum = range?.get(0)?.toFloat()?.div(10f) ?: -15f
            val maximum = range?.get(1)?.toFloat()?.div(10f) ?: 15f
            return minimum..maximum
        }
    val bandLevelsDb: List<Float>
        get() = if (equalizer == null) prefs.bandLevelsDb else List(bandCount) { index ->
            equalizer!!.getBandLevel(index.toShort()).toFloat() / 10f
        }

    fun start(sessionId: Int, vaultActive: Boolean) {
        release()
        this.sessionId = sessionId
        this.vaultActive = vaultActive
        if (sessionId <= 0) {
            onUnavailable?.invoke()
            return
        }
        try {
            equalizer = Equalizer(0, sessionId).also { effect ->
                effect.setEnabled(prefs.eqEnabled)
            }
            if (!prefs.hasStoredBandLevels) {
                prefs.bandLevelsDb = EqPresets.levelsForBands(EqPresets.byId(presetId), bandCount)
            }
            applyEqLevels()
        } catch (_: Exception) {
            equalizer = null
            onUnavailable?.invoke()
        }
        if (prefs.visualizerEnabled) startVisualizer()
    }

    fun updateVaultActive(active: Boolean) {
        if (vaultActive == active) return
        vaultActive = active
        if (active) releaseVisualizer() else if (prefs.visualizerEnabled) startVisualizer()
    }

    fun setEqEnabled(enabled: Boolean) {
        prefs.eqEnabled = enabled
        try {
            equalizer?.setEnabled(enabled)
        } catch (_: Exception) {
            onUnavailable?.invoke()
        }
    }

    fun setPreset(presetId: String) {
        prefs.presetId = presetId
        prefs.bandLevelsDb = EqPresets.levelsForBands(EqPresets.byId(presetId), bandCount)
        applyEqLevels()
    }

    fun setBandLevels(levelsDb: List<Float>) {
        prefs.bandLevelsDb = levelsDb
        applyEqLevels()
    }

    fun setVisualizerEnabled(enabled: Boolean) {
        prefs.visualizerEnabled = enabled
        if (enabled && !vaultActive) startVisualizer() else releaseVisualizer()
    }

    fun reset() {
        val flat = EqPresets.presets.first()
        prefs.presetId = flat.id
        prefs.bandLevelsDb = EqPresets.levelsForBands(flat, bandCount)
        applyEqLevels()
    }

    fun release() {
        releaseVisualizer()
        try {
            equalizer?.release()
        } catch (_: Exception) {
        }
        equalizer = null
        sessionId = AudioEffect.ERROR_BAD_VALUE
    }

    private fun applyEqLevels() {
        val effect = equalizer ?: return
        try {
            val range = effect.bandLevelRange
            val minimum = range[0].toFloat() / 10f
            val maximum = range[1].toFloat() / 10f
            val levels = prefs.bandLevelsDb
            for (index in 0 until bandCount) {
                val db = levels.getOrElse(index) { 0f }.coerceIn(minimum, maximum)
                effect.setBandLevel(index.toShort(), (db * 10f).toInt().toShort())
            }
        } catch (_: Exception) {
            onUnavailable?.invoke()
        }
    }

    private fun startVisualizer() {
        releaseVisualizer()
        if (sessionId <= 0 || vaultActive) return
        try {
            visualizer = Visualizer(sessionId).also { effect ->
                val captureSize = effect.captureSize
                if (captureSize > 0) effect.captureSize = minOf(captureSize, 256)
                effect.setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            onWaveform?.invoke(VisualizerFrames.waveform(waveform))
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            onFft?.invoke(VisualizerFrames.fft(fft))
                        }
                    },
                    (Visualizer.getMaxCaptureRate() / 2).coerceAtLeast(10),
                    true,
                    true
                )
                effect.setEnabled(true)
            }
        } catch (_: Exception) {
            visualizer = null
            onUnavailable?.invoke()
        }
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
    }
}
