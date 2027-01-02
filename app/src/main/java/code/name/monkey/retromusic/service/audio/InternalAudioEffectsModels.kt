package code.name.monkey.retromusic.service.audio

data class EqPreset(val id: String, val name: String, val gainsDb: List<Float>) {
    init {
        require(gainsDb.isNotEmpty())
    }
}

object EqPresets {
    val presets = listOf(
        EqPreset("flat", "Flat", List(5) { 0f }),
        EqPreset("rock", "Rock", listOf(4f, 3f, 1f, -1f, -2f)),
        EqPreset("pop", "Pop", listOf(3f, 2f, 0f, -1f, 1f)),
        EqPreset("jazz", "Jazz", listOf(2f, 1f, 0f, 2f, 3f)),
        EqPreset("hip_hop", "Hip-hop", listOf(4f, 2f, -1f, 0f, 3f)),
        EqPreset("heavy_metal", "Heavy metal", listOf(5f, 3f, -2f, 1f, 4f)),
        EqPreset("dance", "Dance", listOf(3f, 4f, 1f, 3f, 4f)),
        EqPreset("folk", "Folk", listOf(1f, 2f, 3f, 2f, 1f))
    )

    fun byId(id: String): EqPreset = presets.firstOrNull { it.id == id } ?: presets.first()

    fun levelsForBands(preset: EqPreset, bandCount: Int): List<Float> {
        if (bandCount <= 0) return emptyList()
        if (bandCount == 1) return listOf(preset.gainsDb.first())
        return List(bandCount) { index ->
            val position = index.toFloat() * (preset.gainsDb.size - 1) / (bandCount - 1)
            val lower = position.toInt().coerceIn(0, preset.gainsDb.lastIndex)
            val upper = (lower + 1).coerceAtMost(preset.gainsDb.lastIndex)
            val fraction = position - lower
            preset.gainsDb[lower] + (preset.gainsDb[upper] - preset.gainsDb[lower]) * fraction
        }
    }
}

data class DynamicsSettings(
    val enabled: Boolean = false,
    val thresholdDb: Float = -6f,
    val ratio: Float = 4f,
    val attackMs: Float = 10f,
    val releaseMs: Float = 100f,
    val makeupGainDb: Float = 0f
) {
    fun coerced(): DynamicsSettings = copy(
        thresholdDb = thresholdDb.coerceIn(-60f, 0f),
        ratio = ratio.coerceIn(1f, 20f),
        attackMs = attackMs.coerceIn(0.1f, 100f),
        releaseMs = releaseMs.coerceIn(10f, 1000f),
        makeupGainDb = makeupGainDb.coerceIn(-12f, 12f)
    )
}

enum class VisualizerColor {
    ACCENT,
    CYAN,
    MAGENTA,
    AMBER
}

data class VisualizerStyle(
    val color: VisualizerColor = VisualizerColor.ACCENT,
    val intensity: Float = 0.8f
) {
    fun coerced(): VisualizerStyle = copy(intensity = intensity.coerceIn(0.1f, 1f))
}

object VisualizerFrames {
    fun waveform(samples: ByteArray?): FloatArray {
        if (samples == null) return FloatArray(0)
        return FloatArray(samples.size) { index ->
            (samples[index].toInt() / 128f).coerceIn(-1f, 1f)
        }
    }

    fun fft(values: ByteArray?): FloatArray {
        if (values == null) return FloatArray(0)
        return FloatArray(values.size) { index ->
            (values[index].toInt() and 0xff) / 255f
        }
    }

    private fun FloatArray.coerceIn(minimum: Float, maximum: Float): FloatArray =
        map { it.coerceIn(minimum, maximum) }.toFloatArray()
}
