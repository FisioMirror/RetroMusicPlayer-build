/*
 * Copyright (c) 2026 RetroMusicPlayer contributors.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.repository

object DuplicateQualityPolicy {
    /** Índice del mayor bitrate conocido; null si ninguno está disponible. */
    fun bestBitrateIndex(bitratesKbps: List<Int>): Int? {
        var bestIndex: Int? = null
        var bestBitrate = -1
        bitratesKbps.forEachIndexed { index, bitrate ->
            if (bitrate > 0 && bitrate > bestBitrate) {
                bestBitrate = bitrate
                bestIndex = index
            }
        }
        return bestIndex
    }
}
