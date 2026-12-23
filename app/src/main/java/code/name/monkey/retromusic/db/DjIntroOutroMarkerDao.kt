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

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** DJ-A4: acceso a marcadores de silencios e intro/outro por canción (solo metadata). */
@Dao
interface DjIntroOutroMarkerDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(marker: DjIntroOutroMarkerEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(markers: List<DjIntroOutroMarkerEntity>)

    @Query("SELECT * FROM dj_intro_outro_markers WHERE song_id = :songId LIMIT 1")
    suspend fun getForSong(songId: Long): DjIntroOutroMarkerEntity?

    @Query("SELECT * FROM dj_intro_outro_markers WHERE song_id IN (:songIds)")
    suspend fun getForSongs(songIds: List<Long>): List<DjIntroOutroMarkerEntity>

    @Query("SELECT * FROM dj_intro_outro_markers")
    suspend fun getAll(): List<DjIntroOutroMarkerEntity>

    @Query("SELECT * FROM dj_intro_outro_markers ORDER BY analyzed_at DESC")
    fun observeAll(): Flow<List<DjIntroOutroMarkerEntity>>

    /** Edición manual de intro/outro: marca la fila como `manual` y conserva los silencios internos. */
    @Query(
        "UPDATE dj_intro_outro_markers SET intro_ms = :introMs, outro_ms = :outroMs, " +
            "source = 'manual', analyzed_at = :editedAt WHERE song_id = :songId"
    )
    suspend fun updateManual(songId: Long, introMs: Long, outroMs: Long, editedAt: Long): Int

    @Query("DELETE FROM dj_intro_outro_markers WHERE song_id = :songId")
    suspend fun deleteForSong(songId: Long)

    @Query("DELETE FROM dj_intro_outro_markers")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM dj_intro_outro_markers")
    suspend fun count(): Int
}
