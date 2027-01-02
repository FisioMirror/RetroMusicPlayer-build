package code.name.monkey.retromusic.service.audio

import android.media.AudioDeviceInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioOutputCapabilitiesTest {

    @Test
    fun fromValuesNormalizesNamesAndCapabilities() {
        val device = AudioOutputCapabilities.fromValues(
            id = 7,
            type = AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            name = "  Auricular  ",
            sampleRates = intArrayOf(48000, 44100, 48000),
            channelCounts = intArrayOf(2, 1, 2),
            encodings = intArrayOf(2, 1, 2)
        )

        assertEquals("Auricular", device.name)
        assertEquals(AudioOutputDeviceKind.BLUETOOTH_A2DP, device.kind)
        assertEquals(listOf(44100, 48000), device.sampleRates)
        assertEquals(listOf(1, 2), device.channelCounts)
        assertEquals(listOf(1, 2), device.encodings)
    }

    @Test
    fun kindForTypeMapsPublicOutputTypes() {
        assertEquals(
            AudioOutputDeviceKind.BLUETOOTH_SCO,
            AudioOutputCapabilities.kindForType(AudioDeviceInfo.TYPE_BLUETOOTH_SCO)
        )
        assertEquals(
            AudioOutputDeviceKind.WIRED_HEADPHONES,
            AudioOutputCapabilities.kindForType(AudioDeviceInfo.TYPE_WIRED_HEADPHONES)
        )
        assertEquals(
            AudioOutputDeviceKind.USB,
            AudioOutputCapabilities.kindForType(AudioDeviceInfo.TYPE_USB_DEVICE)
        )
        assertEquals(
            AudioOutputDeviceKind.OTHER,
            AudioOutputCapabilities.kindForType(AudioDeviceInfo.TYPE_UNKNOWN)
        )
    }

    @Test
    fun fromValuesKeepsEmptyCapabilitiesExplicit() {
        val device = AudioOutputCapabilities.fromValues(
            id = 1,
            type = AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
            name = null,
            sampleRates = intArrayOf(),
            channelCounts = intArrayOf(),
            encodings = intArrayOf()
        )

        assertEquals("", device.name)
        assertEquals(AudioOutputDeviceKind.BUILTIN_SPEAKER, device.kind)
        assertEquals(emptyList<Int>(), device.sampleRates)
        assertEquals(emptyList<Int>(), device.channelCounts)
        assertEquals(emptyList<Int>(), device.encodings)
    }
}
