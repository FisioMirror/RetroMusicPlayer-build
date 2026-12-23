/*
 * Copyright (c) 2020 Hemanth Savarla.
 *
 * Licensed under the GNU General Public License v3
 *
 * This is free software: you can redistribute it and/or modify it
 * under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This software is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY;
 * without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 */
package code.name.monkey.retromusic.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * DJ-A4: marcadores de silencios e intro/outro por canción.
 *
 * **Regla 9**: los marcadores son solo metadata; nunca implican recortar ni modificar el audio.
 *
 * - [introMs]: fin del silencio inicial (0 si la pista empieza con sonido).
 * - [outroMs]: inicio del silencio final (duración total si la pista termina con sonido).
 * - [internalSilences]: formato compacto `inicioMs-finMs;inicioMs-finMs`
 *   (ver `SilenceDetector.encodeRanges` / `decodeRanges`).
 * - [source]: `"dsp"` (detección automática determinista) o `"manual"` (editado a mano).
 */
@Entity(
    tableName = "dj_intro_outro_markers",
    indices = [
        Index(value = ["song_id"], unique = true),
        Index(value = ["analyzed_at"])
    ]
)
data class DjIntroOutroMarkerEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    @ColumnInfo(name = "song_id")
    val songId: Long,
    @ColumnInfo(name = "intro_ms")
    val introMs: Long = 0L,
    @ColumnInfo(name = "outro_ms")
    val outroMs: Long = 0L,
    @ColumnInfo(name = "duration_ms")
    val durationMs: Long = 0L,
    @ColumnInfo(name = "internal_silences")
    val internalSilences: String = "",
    @ColumnInfo(name = "threshold_db")
    val thresholdDb: Float = -40f,
    @ColumnInfo(name = "min_silence_ms")
    val minSilenceMs: Int = 500,
    val confidence: Float = 0f,
    /** "dsp" (automático) | "manual" (editado por el usuario). */
    val source: String = "dsp",
    @ColumnInfo(name = "analyzed_at")
    val analyzedAt: Long = System.currentTimeMillis()
)
