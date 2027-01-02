package code.name.monkey.retromusic.repository

import android.content.Context
import android.media.AudioManager
import code.name.monkey.retromusic.service.audio.AudioOutputCapabilities
import code.name.monkey.retromusic.service.audio.AudioOutputDevice
import code.name.monkey.retromusic.service.audio.AudioOutputSnapshot
import java.util.Locale

class AudioOutputRepository(private val context: Context) {
    fun snapshot(): AudioOutputSnapshot = try {
        val audioManager = context.getSystemService(AudioManager::class.java)
        if (audioManager == null) {
            AudioOutputSnapshot(emptyList(), available = false)
        } else {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .orEmpty()
                .filter { it.isSink }
                .map { AudioOutputCapabilities.fromDeviceInfo(it) }
                .sortedWith(
                    compareBy<AudioOutputDevice> {
                        it.name.lowercase(Locale.ROOT)
                    }.thenBy { it.id }
                )
            AudioOutputSnapshot(devices)
        }
    } catch (_: Exception) {
        AudioOutputSnapshot(emptyList(), available = false)
    }
}
