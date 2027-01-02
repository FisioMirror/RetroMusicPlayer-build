package code.name.monkey.retromusic.service.audio

import android.media.AudioDeviceInfo

enum class AudioOutputDeviceKind {
    BLUETOOTH_A2DP,
    BLUETOOTH_SCO,
    WIRED_HEADSET,
    WIRED_HEADPHONES,
    USB,
    BUILTIN_SPEAKER,
    OTHER
}

data class AudioOutputDevice(
    val id: Int,
    val kind: AudioOutputDeviceKind,
    val name: String,
    val sampleRates: List<Int>,
    val channelCounts: List<Int>,
    val encodings: List<Int>
)

data class AudioOutputSnapshot(
    val devices: List<AudioOutputDevice>,
    val available: Boolean = true
)

object AudioOutputCapabilities {
    fun fromDeviceInfo(device: AudioDeviceInfo): AudioOutputDevice = fromValues(
        id = device.id,
        type = device.type,
        name = device.productName?.toString(),
        sampleRates = device.sampleRates,
        channelCounts = device.channelCounts,
        encodings = device.encodings
    )

    fun fromValues(
        id: Int,
        type: Int,
        name: String?,
        sampleRates: IntArray,
        channelCounts: IntArray,
        encodings: IntArray
    ): AudioOutputDevice = AudioOutputDevice(
        id = id,
        kind = kindForType(type),
        name = name?.trim().orEmpty(),
        sampleRates = sampleRates.distinct().sorted(),
        channelCounts = channelCounts.distinct().sorted(),
        encodings = encodings.distinct().sorted()
    )

    fun kindForType(type: Int): AudioOutputDeviceKind = when (type) {
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioOutputDeviceKind.BLUETOOTH_A2DP
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> AudioOutputDeviceKind.BLUETOOTH_SCO
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioOutputDeviceKind.WIRED_HEADSET
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> AudioOutputDeviceKind.WIRED_HEADPHONES
        AudioDeviceInfo.TYPE_USB_DEVICE -> AudioOutputDeviceKind.USB
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioOutputDeviceKind.BUILTIN_SPEAKER
        else -> AudioOutputDeviceKind.OTHER
    }
}
