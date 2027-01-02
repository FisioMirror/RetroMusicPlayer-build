/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 */
package code.name.monkey.retromusic.service.djia

object LlmRuntimePolicy {
    const val MIN_BATTERY_PERCENT = 15
    const val MAX_TEMPERATURE_CELSIUS = 45f

    fun isAllowed(
        batteryPercent: Int?,
        temperatureCelsius: Float?,
        powerSaveMode: Boolean,
        charging: Boolean
    ): Boolean {
        if (powerSaveMode) return false
        if (batteryPercent != null && batteryPercent < MIN_BATTERY_PERCENT && !charging) return false
        if (temperatureCelsius != null && temperatureCelsius >= MAX_TEMPERATURE_CELSIUS) return false
        return true
    }
}
