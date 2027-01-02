package code.name.monkey.retromusic.activities

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import code.name.monkey.retromusic.R
import code.name.monkey.retromusic.databinding.ActivityAudioOutputBinding
import code.name.monkey.retromusic.databinding.ItemAudioOutputDeviceBinding
import code.name.monkey.retromusic.repository.AudioOutputRepository
import code.name.monkey.retromusic.service.audio.AudioOutputDevice
import code.name.monkey.retromusic.service.audio.AudioOutputDeviceKind
import code.name.monkey.retromusic.service.audio.AudioOutputSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject

class AudioOutputActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAudioOutputBinding
    private val repository by inject<AudioOutputRepository>()
    private val audioManager by lazy { getSystemService(AudioManager::class.java) }
    private var refreshJob: Job? = null
    private var callbackRegistered = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAudioOutputBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setSupportActionBar(binding.toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.toolbar.setNavigationOnClickListener { finish() }
        binding.btnAudioOutputRefresh.setOnClickListener { refresh() }
    }

    override fun onStart() {
        super.onStart()
        registerCallback()
        refresh()
    }

    override fun onStop() {
        unregisterCallback()
        refreshJob?.cancel()
        super.onStop()
    }

    override fun onDestroy() {
        refreshJob?.cancel()
        super.onDestroy()
    }

    private fun registerCallback() {
        if (callbackRegistered) return
        val manager = audioManager ?: return
        runCatching {
            manager.registerAudioDeviceCallback(deviceCallback, Handler(Looper.getMainLooper()))
        }.onSuccess {
            callbackRegistered = true
        }
    }

    private fun unregisterCallback() {
        if (!callbackRegistered) return
        runCatching { audioManager?.unregisterAudioDeviceCallback(deviceCallback) }
        callbackRegistered = false
    }

    private fun refresh() {
        refreshJob?.cancel()
        binding.tvAudioOutputStatus.setText(R.string.audio_output_loading)
        refreshJob = lifecycleScope.launch {
            val snapshot = withContext(Dispatchers.IO) { repository.snapshot() }
            render(snapshot)
        }
    }

    private fun render(snapshot: AudioOutputSnapshot) {
        if (isDestroyed) return
        binding.audioOutputContainer.removeAllViews()
        when {
            !snapshot.available -> binding.tvAudioOutputStatus.setText(R.string.audio_output_error)
            snapshot.devices.isEmpty() -> binding.tvAudioOutputStatus.setText(R.string.audio_output_empty)
            else -> {
                binding.tvAudioOutputStatus.text = resources.getQuantityString(
                    R.plurals.audio_output_devices_count,
                    snapshot.devices.size,
                    snapshot.devices.size
                )
                snapshot.devices.forEach { device ->
                    binding.audioOutputContainer.addView(deviceCard(device))
                }
            }
        }
    }

    private fun deviceCard(device: AudioOutputDevice) =
        ItemAudioOutputDeviceBinding.inflate(layoutInflater, binding.audioOutputContainer, false).let { item ->
            item.tvAudioOutputName.text = device.name.ifBlank { getString(R.string.audio_output_device_unknown) }
            item.tvAudioOutputType.setText(kindLabel(device.kind))
            item.tvAudioOutputRates.text = getString(
                R.string.audio_output_rates,
                formatRates(device.sampleRates)
            )
            item.tvAudioOutputChannels.text = getString(
                R.string.audio_output_channels,
                formatChannels(device.channelCounts)
            )
            item.tvAudioOutputEncodings.text = getString(
                R.string.audio_output_encodings,
                formatEncodings(device.encodings)
            )
            item.root
        }

    private fun kindLabel(kind: AudioOutputDeviceKind): Int = when (kind) {
        AudioOutputDeviceKind.BLUETOOTH_A2DP -> R.string.audio_output_type_bluetooth_a2dp
        AudioOutputDeviceKind.BLUETOOTH_SCO -> R.string.audio_output_type_bluetooth_sco
        AudioOutputDeviceKind.WIRED_HEADSET -> R.string.audio_output_type_wired_headset
        AudioOutputDeviceKind.WIRED_HEADPHONES -> R.string.audio_output_type_wired_headphones
        AudioOutputDeviceKind.USB -> R.string.audio_output_type_usb
        AudioOutputDeviceKind.BUILTIN_SPEAKER -> R.string.audio_output_type_builtin_speaker
        AudioOutputDeviceKind.OTHER -> R.string.audio_output_type_other
    }

    private fun formatRates(values: List<Int>): String =
        if (values.isEmpty()) getString(R.string.audio_output_not_reported)
        else values.joinToString(", ") { getString(R.string.audio_output_rate_value, it) }

    private fun formatChannels(values: List<Int>): String =
        if (values.isEmpty()) getString(R.string.audio_output_not_reported)
        else values.joinToString(", ") { value ->
            when (value) {
                1 -> getString(R.string.audio_output_channel_mono)
                2 -> getString(R.string.audio_output_channel_stereo)
                else -> resources.getQuantityString(
                    R.plurals.audio_output_channel_count,
                    value,
                    value
                )
            }
        }

    private fun formatEncodings(values: List<Int>): String =
        if (values.isEmpty()) getString(R.string.audio_output_not_reported)
        else values.joinToString(", ") { value ->
            when (value) {
                AudioFormat.ENCODING_PCM_16BIT -> getString(R.string.audio_output_pcm_16bit)
                AudioFormat.ENCODING_PCM_8BIT -> getString(R.string.audio_output_pcm_8bit)
                AudioFormat.ENCODING_PCM_FLOAT -> getString(R.string.audio_output_pcm_float)
                else -> getString(R.string.audio_output_encoding_unknown, value)
            }
        }
}
